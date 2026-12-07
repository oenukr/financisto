import dev.detekt.gradle.Detekt

plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.detekt)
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

detekt {
    buildUponDefaultConfig.set(true)
    allRules.set(false)
    config.setFrom(rootProject.file("config/detekt.yml"))
}

tasks.withType<Detekt>().configureEach {
    reports {
        html.required.set(true)
        checkstyle.required.set(true)
        sarif.required.set(true)
        markdown.required.set(true)
    }
}

dependencies {
    val composeBom = platform(compose.bom)
    implementation(composeBom)

    implementation(compose.material3)
    implementation(compose.ui.tooling.preview)
    debugImplementation(compose.ui.tooling)

    detektPlugins(libs.detekt.ktlint)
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
