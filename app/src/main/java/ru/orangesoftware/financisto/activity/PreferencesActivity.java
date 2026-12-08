// SPDX-License-Identifier: GPL-2.0-only
package ru.orangesoftware.financisto.activity;

import static android.Manifest.permission.GET_ACCOUNTS;
import static ru.orangesoftware.financisto.activity.RequestPermission.isRequestingPermission;
import static ru.orangesoftware.financisto.activity.RequestPermission.isRequestingPermissions;

import android.Manifest;
import android.accounts.Account;
import android.accounts.AccountManager;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.preference.CheckBoxPreference;
import android.preference.Preference;
import android.preference.Preference.OnPreferenceChangeListener;
import android.preference.PreferenceActivity;
import android.preference.PreferenceScreen;
import android.widget.Toast;

import androidx.core.content.pm.ShortcutInfoCompat;
import androidx.core.content.pm.ShortcutManagerCompat;
import androidx.core.graphics.drawable.IconCompat;

import com.google.android.gms.common.AccountPicker;

import ru.orangesoftware.financisto.R;
import ru.orangesoftware.financisto.app.DependenciesHolder;
import ru.orangesoftware.financisto.dialog.FolderBrowser;
import ru.orangesoftware.financisto.dialog.PinDialogPreference;
import ru.orangesoftware.financisto.export.Export;
import ru.orangesoftware.financisto.export.dropbox.Dropbox;
import ru.orangesoftware.financisto.rates.ExchangeRateProviderFactory;
import ru.orangesoftware.financisto.utils.BiometricPromptUtils;
import ru.orangesoftware.financisto.utils.Logger;
import ru.orangesoftware.financisto.utils.MyPreferences;
import ru.orangesoftware.financisto.utils.PinProtection;

public class PreferencesActivity extends PreferenceActivity {

    private final Logger logger = new DependenciesHolder().getLogger();

    private static final int SELECT_DATABASE_FOLDER = 100;
    private static final int CHOOSE_ACCOUNT = 101;

    Preference pOpenExchangeRatesAppId;
    private CheckBoxPreference pPinProtection;
    private PinDialogPreference pPin;
    private Preference pUseFingerprint;
    private boolean pendingEnablePinProtection;

    DependenciesHolder dependencies = new DependenciesHolder();

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(MyPreferences.switchLocale(base));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        addPreferencesFromResource(R.xml.preferences);

        PreferenceScreen preferenceScreen = getPreferenceScreen();
        Preference pLocale = preferenceScreen.findPreference("ui_language");
        pLocale.setOnPreferenceChangeListener((preference, newValue) -> {
            String locale = (String) newValue;
            MyPreferences.switchLocale(PreferencesActivity.this, locale);
            return true;
        });
        Preference pNewTransactionShortcut = preferenceScreen.findPreference("shortcut_new_transaction");
        pNewTransactionShortcut.setOnPreferenceClickListener(arg0 -> {
            addShortcut("new_transaction", TransactionActivity.class, R.string.transaction, R.drawable.icon_transaction);
            return true;
        });
        Preference pNewTransferShortcut = preferenceScreen.findPreference("shortcut_new_transfer");
        pNewTransferShortcut.setOnPreferenceClickListener(arg0 -> {
            addShortcut("new_transfer", TransferActivity.class, R.string.transfer, R.drawable.icon_transfer);
            return true;
        });
        Preference pDatabaseBackupFolder = preferenceScreen.findPreference("database_backup_folder");
        pDatabaseBackupFolder.setOnPreferenceClickListener(arg0 -> {
            if (isRequestingPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE)) {
                return false;
            }
            selectDatabaseBackupFolder();
            return true;
        });
        Preference pAuthDropbox = preferenceScreen.findPreference("dropbox_authorize");
        pAuthDropbox.setOnPreferenceClickListener(arg0 -> {
            authDropbox();
            return true;
        });
        Preference pDeauthDropbox = preferenceScreen.findPreference("dropbox_unlink");
        pDeauthDropbox.setOnPreferenceClickListener(arg0 -> {
            deAuthDropbox();
            return true;
        });
        Preference pExchangeProvider = preferenceScreen.findPreference("exchange_rate_provider");
        pOpenExchangeRatesAppId = preferenceScreen.findPreference("openexchangerates_app_id");
        pExchangeProvider.setOnPreferenceChangeListener(new OnPreferenceChangeListener() {
            @Override
            public boolean onPreferenceChange(Preference preference, Object newValue) {
                pOpenExchangeRatesAppId.setEnabled(isOpenExchangeRatesProvider((String) newValue));
                return true;
            }

            private boolean isOpenExchangeRatesProvider(String provider) {
                return ExchangeRateProviderFactory.openexchangerates.name().equals(provider);
            }
        });
//        Preference pDriveAccount = preferenceScreen.findPreference("google_drive_backup_account");
//        pDriveAccount.setOnPreferenceClickListener(arg0 -> {
//            chooseAccount();
//            return true;
//        });
        setupPinProtectionPreferences(preferenceScreen);
        linkToDropbox();
        setCurrentDatabaseBackupFolder();
        enableOpenExchangeApp();
        selectAccount();
    }

    private void setupPinProtectionPreferences(PreferenceScreen preferenceScreen) {
        pPinProtection = (CheckBoxPreference) preferenceScreen.findPreference("pin_protection");
        pPin = (PinDialogPreference) preferenceScreen.findPreference("pin");
        pUseFingerprint = preferenceScreen.findPreference("pin_protection_use_fingerprint");

        if (pPin != null) {
            pPin.setOnPinSavedListener(() -> {
                if (pendingEnablePinProtection && pPinProtection != null) {
                    pendingEnablePinProtection = false;
                    pPinProtection.setChecked(true);
                }
                updatePinProtectionPreferences(pPinProtection != null && pPinProtection.isChecked());
            });
            pPin.setOnPinDialogDismissedListener(() -> pendingEnablePinProtection = false);
        }

        if (pPinProtection != null) {
            pPinProtection.setOnPreferenceChangeListener((preference, newValue) -> {
                boolean enable = Boolean.TRUE.equals(newValue);
                if (enable && !hasStoredPin() && pPin != null) {
                    pendingEnablePinProtection = true;
                    pPin.showPinDialog();
                    return false;
                }
                updatePinProtectionPreferences(enable);
                return true;
            });
            updatePinProtectionPreferences(pPinProtection.isChecked());
        } else {
            updatePinProtectionPreferences(false);
        }
    }

    private boolean hasStoredPin() {
        String pin = MyPreferences.getPin(this);
        return pin != null && !pin.isEmpty();
    }

    private void updatePinProtectionPreferences(boolean pinProtectionEnabled) {
        boolean hasPin = hasStoredPin();
        if (pPinProtection != null) {
            pPinProtection.setSummary(
                    pinProtectionEnabled && !hasPin
                            ? R.string.pin_protection_not_set_summary
                            : R.string.pin_protection_summary
            );
        }
        if (pPin != null) {
            if (hasPin) {
                pPin.setTitle(R.string.change_pin);
                pPin.setSummary(R.string.pin_warning);
            } else {
                pPin.setTitle(R.string.set_pin);
                pPin.setSummary(R.string.pin_not_set_summary);
            }
        }
        updateFingerprintPreference();
    }

    private void updateFingerprintPreference() {
        if (pUseFingerprint == null) {
            return;
        }
        if (!BiometricPromptUtils.INSTANCE.canUseBiometrics(this)) {
            pUseFingerprint.setSummary(
                    getString(
                            R.string.fingerprint_unavailable,
                            BiometricPromptUtils.INSTANCE.reasonFingerprintUnavailable(this)
                    )
            );
            pUseFingerprint.setEnabled(false);
        } else {
            pUseFingerprint.setSummary(R.string.pin_protection_use_fingerprint_summary);
            pUseFingerprint.setEnabled(true);
        }
    }

    private void chooseAccount() {
        try {
            if (isRequestingPermissions(this, GET_ACCOUNTS, "android.permission.USE_CREDENTIALS")) {
                return;
            }
            Account selectedAccount = getSelectedAccount();
            Intent intent = AccountPicker.newChooseAccountIntent(selectedAccount, null,
                    new String[]{"com.google"}, true, null, null, null, null);
            startActivityForResult(intent, CHOOSE_ACCOUNT);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, R.string.google_drive_account_select_error, Toast.LENGTH_LONG).show();
        }
    }

    private Account getSelectedAccount() {
        String accountName = MyPreferences.getGoogleDriveAccount(this);
        if (accountName != null) {
            AccountManager accountManager = AccountManager.get(this);
            Account[] accounts = accountManager.getAccountsByType("com.google");
            for (Account account : accounts) {
                if (accountName.equals(account.name)) {
                    return account;
                }
            }
        }
        return null;
    }

    private void linkToDropbox() {
        boolean dropboxAuthorized = MyPreferences.isDropboxAuthorized(this);
        PreferenceScreen preferenceScreen = getPreferenceScreen();
        preferenceScreen.findPreference("dropbox_unlink").setEnabled(dropboxAuthorized);
        preferenceScreen.findPreference("dropbox_upload_backup").setEnabled(dropboxAuthorized);
        preferenceScreen.findPreference("dropbox_upload_autobackup").setEnabled(dropboxAuthorized);
    }

    private void selectDatabaseBackupFolder() {
        Intent intent = new Intent(this, FolderBrowser.class);
        intent.putExtra(FolderBrowser.PATH, getDatabaseBackupFolder());
        startActivityForResult(intent, SELECT_DATABASE_FOLDER);
    }

    private void enableOpenExchangeApp() {
        pOpenExchangeRatesAppId.setEnabled(MyPreferences.isOpenExchangeRatesProviderSelected(this));
    }

    private String getDatabaseBackupFolder() {
        return Export.getBackupFolder(this).getUri().toString();
    }

    private void setCurrentDatabaseBackupFolder() {
        Preference pDatabaseBackupFolder = getPreferenceScreen().findPreference("database_backup_folder");
        String summary = getString(R.string.database_backup_folder_summary, getDatabaseBackupFolder());
        pDatabaseBackupFolder.setSummary(summary);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode == RESULT_OK) {
            switch (requestCode) {
                case SELECT_DATABASE_FOLDER:
                    String databaseBackupFolder = data.getStringExtra(FolderBrowser.PATH);
                    dependencies.getPreferencesStore().updateBackupFolderUri(Uri.parse(databaseBackupFolder));
                    setCurrentDatabaseBackupFolder();
                    break;
                case CHOOSE_ACCOUNT:
                    if (data != null) {
                        Bundle b = data.getExtras();
                        String accountName = b.getString(AccountManager.KEY_ACCOUNT_NAME);
                        logger.d("Selected account: " + accountName);
                        if (accountName != null && !accountName.isEmpty()) {
                            MyPreferences.setGoogleDriveAccount(this, accountName);
                            selectAccount();
                        }
                    }
                    break;
            }
        }
    }

    private void selectAccount() {
        Preference pDriveAccount = getPreferenceScreen().findPreference("google_drive_backup_account");
        Account account = getSelectedAccount();
        if (account != null) {
            pDriveAccount.setSummary(account.name);
        }
    }

    private void addShortcut(String shortcutId, Class<?> activityClass, int nameId, int iconId) {
        if (!ShortcutManagerCompat.isRequestPinShortcutSupported(this)) {
            return;
        }
        Intent shortcutIntent = new Intent(this, activityClass);
        shortcutIntent.setAction(Intent.ACTION_VIEW);
        shortcutIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        ShortcutInfoCompat shortcutInfo = new ShortcutInfoCompat.Builder(this, shortcutId)
                .setShortLabel(getString(nameId))
                .setIcon(IconCompat.createWithResource(this, iconId))
                .setIntent(shortcutIntent)
                .build();
        ShortcutManagerCompat.requestPinShortcut(this, shortcutInfo, null);
    }

    Dropbox dropbox = new Dropbox(this);

    private void authDropbox() {
        dropbox.startAuth();
    }

    private void deAuthDropbox() {
        dropbox.deAuth();
        linkToDropbox();
    }

    @Override
    protected void onPause() {
        super.onPause();
        PinProtection.lock(this);
    }

    @Override
    protected void onResume() {
        super.onResume();
        PinProtection.unlock(this);
        dropbox.completeAuth();
        linkToDropbox();
        updatePinProtectionPreferences(pPinProtection != null && pPinProtection.isChecked());
    }

}
