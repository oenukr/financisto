plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.financisto.detekt)
    alias(libs.plugins.kover)
    id("kotlin-parcelize")
}

android {
    namespace = "ru.orangesoftware.financisto.transaction"
    compileSdk {
        version = preview("38.0-beta1")
    }

    defaultConfig {
        minSdk = 29
    }

    buildFeatures {
        compose = true
    }

    testOptions {
        unitTests {
            isReturnDefaultValues = true
            isIncludeAndroidResources = true
        }

        screenshotTests.create("screenshotTest") {
            engineVersion = libs.versions.screenshot.testing.get()
            imageDifferenceThreshold = 0.005f
            targetVariants.add("debug")

            dependencies {
                implementation(compose.ui.tooling)
                implementation(libs.screenshot.validation.api)
            }
        }
    }
}

dependencies {
    implementation(project(":core:designsystem"))

    val composeBom = platform(compose.bom)
    implementation(composeBom)
    androidTestImplementation(composeBom)

    implementation(compose.material3)
    implementation(compose.extended.icons)
    implementation(compose.ui.tooling.preview)
    debugImplementation(compose.ui.tooling)

    implementation(libs.activity.compose)
    implementation(libs.navigationevent.compose)
    implementation(libs.core.ktx)
    implementation(libs.lifecycle.runtime.ktx)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.lifecycle.viewmodel.ktx)
    implementation(libs.lifecycle.viewmodel.savedstate)
    implementation(libs.appstate.transform)

    val koinBom = platform(libs.koin.bom)
    implementation(koinBom)
    implementation(libs.koin.core)
    implementation(libs.koin.android)
    implementation(libs.koin.compose)

    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.datetime)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.glide.compose)
    implementation(libs.timber)

    testImplementation(libs.test.junit)
    testImplementation(libs.test.mockito.core)
    testImplementation(libs.test.mockito.kotlin)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.appstate.transform.testing)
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

tasks.withType<Test>().configureEach {
    jvmArgs("-XX:+EnableDynamicAgentLoading")
    if (name.contains("ScreenshotTest", ignoreCase = true)) {
        maxHeapSize = "2g"
        systemProperty("user.timezone", "UTC")
        systemProperty("user.language", "en")
        systemProperty("user.country", "US")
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
                minBound(28)
            }
            rule("branch-coverage") {
                minBound(23)
            }
            rule("instruction-coverage") {
                minBound(19)
            }
        }
    }
}
