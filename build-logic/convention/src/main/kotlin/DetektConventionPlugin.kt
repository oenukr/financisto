import dev.detekt.gradle.Detekt
import dev.detekt.gradle.extensions.DetektExtension
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.artifacts.VersionCatalogsExtension
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.getByType
import org.gradle.kotlin.dsl.register
import org.gradle.kotlin.dsl.withType

/**
 * Shared Detekt + ktlint convention plugin configuring read-only checks and `detektFormat`.
 */
class DetektConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        with(target) {
            pluginManager.apply("dev.detekt")

            val libs = extensions.getByType<VersionCatalogsExtension>().named("libs")
            dependencies.add("detektPlugins", libs.findLibrary("detekt-ktlint").get())
            dependencies.add("detektPlugins", libs.findLibrary("detekt-compose").get())

            val configFile = rootProject.layout.projectDirectory.file("config/detekt.yml")
            val baselineFile = file("detekt-baseline.xml")
            val screenshotTestDir = file("src/screenshotTest/kotlin")

            extensions.configure<DetektExtension> {
                buildUponDefaultConfig.set(true)
                allRules.set(false)
                autoCorrect.set(false)
                config.setFrom(configFile)
                if (baselineFile.exists()) {
                    baseline.set(baselineFile)
                }
                if (screenshotTestDir.exists()) {
                    source.setFrom(
                        "src/main/java",
                        "src/main/kotlin",
                        "src/test/java",
                        "src/test/kotlin",
                        "src/screenshotTest/kotlin",
                    )
                }
            }

            tasks.withType<Detekt>().configureEach {
                if (name != "detektFormat") {
                    autoCorrect.set(false)
                }
                reports {
                    html.required.set(true)
                    checkstyle.required.set(true)
                    sarif.required.set(true)
                    markdown.required.set(true)
                }
            }

            val detektExtension = extensions.getByType<DetektExtension>()
            val detektFormatFiles = providers.gradleProperty("detektFormatFiles").orNull
                ?.split(',')
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() }
                .orEmpty()

            tasks.register<Detekt>("detektFormat") {
                description = "Runs detekt with autoCorrect enabled (supports -PdetektFormatFiles)."
                group = "verification"
                if (detektFormatFiles.isNotEmpty()) {
                    setSource(files(detektFormatFiles))
                } else {
                    setSource(detektExtension.source)
                }
                config.setFrom(configFile)
                if (baselineFile.exists()) {
                    baseline.set(baselineFile)
                }
                buildUponDefaultConfig.set(true)
                allRules.set(false)
                pluginClasspath.setFrom(configurations.named("detektPlugins"))
                autoCorrect.set(true)
            }
        }
    }
}
