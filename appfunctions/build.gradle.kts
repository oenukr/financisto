import dev.detekt.gradle.Detekt

plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.detekt)
    alias(libs.plugins.ksp)
}

android {
    namespace = "ru.orangesoftware.financisto.appfunctions"
    compileSdk {
        version = preview("38.0-beta1")
    }

    defaultConfig {
        minSdk = 29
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
    implementation(libs.appfunctions.core)
    ksp(libs.appfunctions.compiler)

    implementation(libs.kotlinx.coroutines.core)

    val koinBom = platform(libs.koin.bom)
    implementation(koinBom)
    implementation(libs.koin.core)

    detektPlugins(libs.detekt.ktlint)
}
