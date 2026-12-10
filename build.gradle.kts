plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.compose.compiler) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.kover) apply false
    alias(libs.plugins.ksp) apply false
}

tasks.register("clean", Delete::class) {
    delete(rootProject.layout.buildDirectory)
}

tasks.register("detektFormat") {
    group = "verification"
    description = "Runs detekt with autoCorrect enabled across all modules."
    dependsOn(
        ":app:detektFormat",
        ":transaction:detektFormat",
        ":appfunctions:detektFormat",
        ":core:designsystem:detektFormat",
    )
}

tasks.register("verifyAll") {
    group = "verification"
    description = "Runs unit tests, screenshot tests, detekt, and Kover verification across all modules."
    dependsOn(
        ":app:testDebugUnitTest",
        ":transaction:testDebugUnitTest",
        ":appfunctions:testDebugUnitTest",
        ":core:designsystem:testDebugUnitTest",
        ":transaction:testDebugScreenshotTestDefaultTestSuite",
        ":app:detekt",
        ":transaction:detekt",
        ":appfunctions:detekt",
        ":core:designsystem:detekt",
        ":app:koverVerify",
        ":transaction:koverVerify",
    )
}
