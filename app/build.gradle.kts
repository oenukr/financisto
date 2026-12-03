import io.gitlab.arturbosch.detekt.Detekt
import java.io.StringReader
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.detekt)
    alias(libs.plugins.kover)
    alias(libs.plugins.ksp)
}

android {
    namespace = "ru.orangesoftware.financisto"

    compileSdk {
        version = release(37) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "ru.orangesoftware.financisto"
        minSdk = 29
        targetSdk = 30 // must be 35+ for publishing to Google Play
        versionCode = 122
        versionName = "1.8.3"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        val localDropboxAppKey = providers.fileContents(
            rootProject.layout.projectDirectory.file("local.properties")
        ).asText.orNull?.let { content ->
            Properties().apply { load(StringReader(content)) }.getProperty("dropboxAppKey")
        }
        val rawDropboxAppKey = (
            providers.gradleProperty("dropboxAppKey").orNull
                ?: providers.environmentVariable("DROPBOX_APP_KEY").orNull
                ?: localDropboxAppKey
            )
            ?.trim()
            .orEmpty()
        val dropboxAppKey = if (rawDropboxAppKey.matches(Regex("^[A-Za-z0-9_-]+$"))) rawDropboxAppKey else ""
        val dropboxConfigured = dropboxAppKey.isNotEmpty()
        buildConfigField("String", "DROPBOX_APP_KEY", "\"$dropboxAppKey\"")
        manifestPlaceholders["dropboxAuthEnabled"] = dropboxConfigured.toString()
        manifestPlaceholders["dropboxAuthExported"] = dropboxConfigured.toString()
        manifestPlaceholders["dropboxAuthScheme"] = if (dropboxConfigured) "db-$dropboxAppKey" else "db-disabled"
    }

    buildTypes {
        getByName("release") {
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    buildFeatures {
        buildConfig = true
        compose = true
    }

    testOptions {
        animationsDisabled = true
        unitTests {
            isReturnDefaultValues = true
            isIncludeAndroidResources = true
        }
    }

    sourceSets["test"].resources.directories.add("src/test/resources")

    packaging {
        resources.excludes.add("META-INF/DEPENDENCIES.txt")
        resources.excludes.add("META-INF/LICENSE")
        resources.excludes.add("META-INF/LICENSE.txt")
        resources.excludes.add("META-INF/NOTICE.txt")
        resources.excludes.add("META-INF/NOTICE")
        resources.excludes.add("META-INF/LICENSE")
        resources.excludes.add("META-INF/DEPENDENCIES")
        resources.excludes.add("META-INF/notice.txt")
        resources.excludes.add("META-INF/license.txt")
        resources.excludes.add("META-INF/dependencies.txt")
        resources.excludes.add("META-INF/LGPL2.1")
    }

    lint {
        // If set to true, turns off analysis progress reporting by lint.
        quiet = true
        // If set to true (default), stops the build if errors are found.
        abortOnError = false
        // If set to true, lint only reports errors.
        ignoreWarnings = false
        // If set to true, lint also checks all dependencies as part of its analysis.
        // Recommended for projects consisting of an app with library dependencies.
        checkDependencies = true

        checkReleaseBuilds = false
    }
}

ksp {
    arg("appfunctions:aggregateAppFunctions", "true")
}

dependencies {
    // Compose
    val composeBom = platform(compose.bom)
    implementation(composeBom)
    androidTestImplementation(composeBom)

    // Material Design 3
    implementation(compose.material3)
    implementation(compose.extended.icons)

    // Android Studio Preview support
    implementation(compose.ui.tooling.preview)
    debugImplementation(compose.ui.tooling)

    // UI Tests
    androidTestImplementation(compose.ui.test.junit4)
    debugImplementation(compose.ui.test.manifest)

    // Compose integration with activities
    implementation(libs.activity.compose)

    // Permissions
    implementation(libs.accompanist.permissions)

    // Webview
    implementation(libs.androidx.webkit)

    // Preferences DataStore (SharedPreferences like APIs)
    implementation(libs.datastore.preferences)

    // Koin - dependency injection
    // Koin - BOM
    val koinBom = platform(libs.koin.bom)
    implementation(koinBom)
    androidTestImplementation(koinBom)
    // Koin - core
    implementation(libs.koin.core)
    implementation(libs.koin.android)
    // Koin - Java Compatibility
    implementation(libs.koin.android.compat)
    implementation(libs.koin.compose)
    // Koin - tests
    testImplementation(libs.koin.test)

    // Biometrics
    implementation(libs.biometric)

    // WorkManager
    implementation(libs.workmanager)

    // Chart
    implementation(libs.koala.chart)

    // Google Kotlin extensions
    implementation(libs.core.ktx)
    implementation(libs.collection)

    // Lifecycle extensions
    implementation(libs.lifecycle.runtime.ktx)
    implementation(libs.lifecycle.viewmodel.ktx)
    implementation(libs.lifecycle.viewmodel.savedstate)

    // AppState
    implementation(libs.appstate.transform)
    implementation(libs.appstate.statestore)
    implementation(libs.appstate.statestore.datastore)

    // Timber logging
    implementation(libs.timber)

    implementation(libs.kotlinx.datetime)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.serialization.json.okio)
    implementation(libs.lib.recur)

    implementation(libs.appcompat)

    implementation(libs.google.play.base)
    implementation(libs.google.play.drive)

    implementation(libs.androidannotations.api)

    implementation(libs.java.collections)

    implementation("com.dropbox.core:dropbox-core-sdk:5.4.5")
    implementation(libs.ktor.client.core)
    implementation(libs.ktor.client.cio)
    implementation(libs.ktor.client.content.negotiation)
    implementation(libs.ktor.serialization.kotlinx.json)
    implementation(libs.ktor.client.logging)
    implementation(libs.okio)
    implementation(libs.eventbus)
    implementation(libs.materialdatetimepicker)
    implementation(libs.commons.io)
    implementation(libs.glide)
    implementation(libs.glide.compose)

    // Rx libs
    implementation(libs.rxjava3.bridge)
    implementation(libs.rxjava3.rxjava)
    implementation(libs.rxjava3.rxandroid)
    implementation(libs.rxjava2.rxjava)
    implementation(libs.rxjava2.rxandroid)
    implementation(libs.reactive.streams)
    implementation(libs.rximagepicker)

    implementation(fileTree(mapOf("dir" to "libs", "include" to listOf("*.jar"))))

    testImplementation(libs.test.junit)
    testImplementation(libs.test.core)
    testImplementation(libs.test.robolectric)
    testImplementation(libs.test.hamcrest)
    testImplementation(libs.test.mockito.core)
    testImplementation(libs.test.mockito.kotlin)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.appstate.transform.testing)
    testImplementation(libs.appfunctions.testing)

    implementation(project(":appfunctions"))
    implementation(project(":core:designsystem"))
    implementation(project(":transaction"))
    implementation(libs.appfunctions.core)
    ksp(libs.appfunctions.compiler)

    detektPlugins(libs.detekt.formatting)
}

detekt {
    buildUponDefaultConfig = true
    allRules = false
    config.setFrom(rootProject.file("config/detekt.yml"))
    baseline = file("detekt-baseline.xml")
}

tasks.withType<Detekt>().configureEach {
    reports {
        html.required.set(true)
        xml.required.set(true)
        txt.required.set(true)
        sarif.required.set(true)
        md.required.set(true)
    }
}

kover {
    reports {
        filters {
            excludes {
                annotatedBy("androidx.compose.ui.tooling.preview.Preview")
            }
        }

        verify {
            rule("line-coverage") {
                minBound(20)
            }
            rule("branch-coverage") {
                minBound(20)
            }
            rule("instruction-coverage") {
                minBound(20)
            }
        }

        total {
        }
    }
}

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(21)
        vendor = JvmVendorSpec.ADOPTIUM
    }
}
kotlin {
    jvmToolchain(21)
}

tasks.withType<Test> {
    jvmArgs("-XX:+EnableDynamicAgentLoading")
    systemProperty("robolectric.installDefaultUncaughtExceptionHandler", "true")
    testLogging {
        events("failed", "passed", "skipped")
        setExceptionFormat("full")
        showStandardStreams = true
    }
    reports.junitXml.required.set(true)
    reports.html.required.set(true)
    outputs.upToDateWhen { false }
}
