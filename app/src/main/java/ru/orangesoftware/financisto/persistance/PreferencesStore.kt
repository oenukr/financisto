// SPDX-License-Identifier: GPL-2.0-only
package ru.orangesoftware.financisto.persistance

import android.content.Context
import android.net.Uri
import androidx.annotation.VisibleForTesting
import androidx.appstate.statestore.StateStore
import androidx.compose.runtime.State
import androidx.compose.runtime.snapshots.Snapshot
import androidx.core.net.toUri
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import ru.orangesoftware.financisto.appstate.BackupFolderUriKey
import ru.orangesoftware.financisto.export.Export
import ru.orangesoftware.financisto.persistance.PreferencesStore.PreferencesKeys.BACKUP_FOLDER_URI
import ru.orangesoftware.financisto.persistance.PreferencesStore.PreferencesKeys.defaultPath
import timber.log.Timber
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

@Suppress("InjectDispatcher")
class PreferencesStore(
    private val context: Context,
    private val stateStore: StateStore = StateStore(),
    private val applicationScope: CoroutineScope? = null,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val seededFromLegacy = AtomicBoolean(false)
    private val writeLock = Any()

    @VisibleForTesting
    internal var legacyFolderWriter: ((String) -> String)? = null

    private object PreferencesKeys {
        val BACKUP_FOLDER_URI = stringPreferencesKey("backup_folder_uri")
        val defaultPath = Export.DEFAULT_EXPORT_PATH.absolutePath
    }

    val backupFolderUriState: State<String> = stateStore.getState(BackupFolderUriKey)

    val backupPreferencesFlow: Flow<BackupPreferences> = context.settingsDataStore.data
        .map { preferences ->
            val folder = preferences[BACKUP_FOLDER_URI] ?: defaultPath
            BackupPreferences(folder.toUri())
        }

    fun getBackupPreferencesBlocking(): BackupPreferences = runBlocking(ioDispatcher) {
        backupPreferencesFlow.first()
    }

    fun seedFromLegacyIfNeeded() {
        if (!seededFromLegacy.compareAndSet(false, true)) return
        val launchScope = applicationScope ?: CoroutineScope(SupervisorJob() + ioDispatcher)
        launchScope.launch(ioDispatcher) {
            try {
                val preferences = context.settingsDataStore.data.first()
                val legacyFolder = preferences[BACKUP_FOLDER_URI]
                if (!legacyFolder.isNullOrBlank() && legacyFolder != defaultPath) {
                    Snapshot.withMutableSnapshot {
                        if (stateStore.getState(BackupFolderUriKey).value == defaultPath) {
                            stateStore.setState(BackupFolderUriKey, legacyFolder)
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                Timber.w(e, "Failed to seed backup folder URI from legacy DataStore")
            }
        }
    }

    fun updateBackupFolderUri(folder: Uri) {
        val uriString = folder.toString()
        synchronized(writeLock) {
            val committedUri = legacyFolderWriter?.invoke(uriString)
                ?: writeLegacyBackupFolderUri(uriString)
            Snapshot.withMutableSnapshot {
                stateStore.setState(BackupFolderUriKey, committedUri)
            }
        }
    }

    private fun writeLegacyBackupFolderUri(uriString: String): String = runBlocking(ioDispatcher) {
        val updated = context.settingsDataStore.edit { mutablePreferences ->
            mutablePreferences[BACKUP_FOLDER_URI] = uriString
        }
        updated[BACKUP_FOLDER_URI] ?: uriString
    }
}

data class BackupPreferences(val folder: Uri)
