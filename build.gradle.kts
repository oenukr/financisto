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

tasks.register("verifyDetektConvention") {
    group = "verification"
    description = "Verifies that every Gradle module declared in settings.gradle.kts applies financisto.detekt."
    val rootDirFile = layout.projectDirectory.asFile
    doLast {
        val commentOrString = Regex("\"(?:\\\\.|[^\"\\\\])*\"|/\\*[\\s\\S]*?\\*/|//[^\\n]*")
        fun stripComments(text: String): String =
            commentOrString.replace(text) { m -> if (m.value.startsWith("\"")) m.value else "" }

        val settingsFile = rootDirFile.resolve("settings.gradle.kts")
        if (!settingsFile.exists()) {
            throw GradleException("Missing settings.gradle.kts at ${settingsFile.absolutePath}")
        }

        val cleanedSettings = stripComments(settingsFile.readText())
        val includeRegex = Regex("\\binclude\\s*\\(([^)]*)\\)", RegexOption.DOT_MATCHES_ALL)
        val quotedModuleRegex = Regex("""["'](:[^"']+)["']""")
        val pluginRegex = Regex(
            """\balias\s*\(\s*libs\.plugins\.financisto\.detekt\s*\)|\bid\s*\(\s*["']financisto\.detekt["']\s*\)"""
        )

        val modules = linkedSetOf<String>()
        includeRegex.findAll(cleanedSettings).forEach { incMatch ->
            quotedModuleRegex.findAll(incMatch.groupValues[1]).forEach { modMatch ->
                modules.add(modMatch.groupValues[1])
            }
        }

        val violations = mutableListOf<String>()
        modules.forEach { mod ->
            val modDir = rootDirFile.resolve(mod.trimStart(':').replace(':', '/'))
            val ktsFile = modDir.resolve("build.gradle.kts")
            val groovyFile = modDir.resolve("build.gradle")
            val buildFile = when {
                ktsFile.exists() -> ktsFile
                groovyFile.exists() -> groovyFile
                else -> {
                    violations.add("$mod (missing ${modDir.relativeTo(rootDirFile).path}/build.gradle.kts)")
                    return@forEach
                }
            }
            val cleanedBuild = stripComments(buildFile.readText())
            if (!pluginRegex.containsMatchIn(cleanedBuild)) {
                violations.add(
                    "${buildFile.relativeTo(rootDirFile).path}: missing financisto.detekt " +
                        "(apply alias(libs.plugins.financisto.detekt))"
                )
            }
        }

        if (violations.isNotEmpty()) {
            throw GradleException(
                "Every Gradle module in settings.gradle.kts must apply financisto.detekt:\n" +
                    violations.joinToString("\n") { "  - $it" }
            )
        }
    }
}

tasks.register("verifyAll") {
    group = "verification"
    description = "Runs unit tests, screenshot tests, detekt, and Kover verification across all modules."
    dependsOn(
        "verifyDetektConvention",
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
