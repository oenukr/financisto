plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.financisto.detekt)
}

android {
    namespace = "ru.orangesoftware.financisto.core.designsystem"
    compileSdk {
        version = preview("38.0-beta1")
    }

    defaultConfig {
        minSdk = 29
    }

    buildFeatures {
        compose = true
    }
}

dependencies {
    val composeBom = platform(compose.bom)
    implementation(composeBom)

    implementation(compose.material3)
    implementation(compose.ui.tooling.preview)
    debugImplementation(compose.ui.tooling)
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
