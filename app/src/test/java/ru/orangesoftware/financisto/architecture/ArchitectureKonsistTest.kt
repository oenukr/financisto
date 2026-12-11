// SPDX-License-Identifier: GPL-2.0-only
package ru.orangesoftware.financisto.architecture

import com.lemonappdev.konsist.api.Konsist
import com.lemonappdev.konsist.api.declaration.KoClassDeclaration
import org.junit.Assert.assertTrue
import org.junit.Test

class ArchitectureKonsistTest {

    private val productionScope = Konsist.scopeFromProduction()
    private val testScope = Konsist.scopeFromTest()

    private fun concreteViewModels(): List<KoClassDeclaration> {
        val viewModels = productionScope
            .classes()
            .filter { cls ->
                !cls.hasAbstractModifier && cls.parents().any { it.name == "ViewModel" }
            }
        assertTrue(
            "Expected at least one concrete ViewModel in production scope",
            viewModels.isNotEmpty(),
        )
        return viewModels
    }

    @Test
    fun everyConcreteViewModelIsRegisteredInKoin() {
        val viewModels = concreteViewModels()
        val koinModuleFiles = productionScope.files.filter { file ->
            file.imports.any { it.name == "org.koin.dsl.module" } &&
                MODULE_DECL_REGEX.containsMatchIn(file.text)
        }
        assertTrue("Expected Koin module files in production scope", koinModuleFiles.isNotEmpty())

        val combinedKoinText = koinModuleFiles.joinToString("\n") { it.text }
        val unregistered = viewModels.filterNot { vm ->
            Regex("\\b${Regex.escape(vm.name)}\\b").containsMatchIn(combinedKoinText)
        }

        assertTrue(
            "Concrete ViewModels missing Koin registration: ${unregistered.map { it.name }}",
            unregistered.isEmpty(),
        )
    }

    @Test
    fun everyFeatureKoinModuleIsIncludedInAppModules() {
        val koinModuleProps = productionScope
            .properties()
            .filter { prop ->
                prop.isTopLevel && MODULE_DECL_REGEX.containsMatchIn(prop.text)
            }
        assertTrue("Expected top-level Koin module properties", koinModuleProps.isNotEmpty())

        val javaAppKoinFile = productionScope.files.firstOrNull { file ->
            file.name == "JavaAppKoin"
        } ?: error("JavaAppKoin.kt not found in production scope")

        val modulesProp = javaAppKoinFile.properties().firstOrNull { it.name == "modules" }
            ?: error("Top-level `modules` list not found in JavaAppKoin.kt")

        val includedModuleRefs = buildSet {
            addAll(Regex("\\b([A-Za-z0-9_]+)\\b").findAll(modulesProp.text).map { it.groupValues[1] })
            koinModuleProps.forEach { prop ->
                INCLUDES_REGEX.findAll(prop.text).forEach { match ->
                    match.groupValues[1].split(',').forEach { arg ->
                        val trimmed = arg.trim()
                        if (trimmed.isNotEmpty()) add(trimmed)
                    }
                }
            }
        }

        val unlinked = koinModuleProps.filterNot { prop -> prop.name in includedModuleRefs }
        assertTrue(
            "Koin module definitions not included in JavaAppKoin.modules: ${unlinked.map { it.name }}",
            unlinked.isEmpty(),
        )
    }

    @Test
    fun modernViewModelsUseAppStateAndNotStateFlow() {
        val viewModels = concreteViewModels()
        val vmNames = viewModels.map { it.name }.toSet()
        val staleAllowlist = LEGACY_STATEFLOW_VM_ALLOWLIST - vmNames
        assertTrue(
            "Stale entries in LEGACY_STATEFLOW_VM_ALLOWLIST: $staleAllowlist",
            staleAllowlist.isEmpty(),
        )

        val modernViewModels = viewModels.filterNot { it.name in LEGACY_STATEFLOW_VM_ALLOWLIST }
        assertTrue("Expected modern AppState ViewModels", modernViewModels.isNotEmpty())

        val violations = mutableListOf<String>()
        modernViewModels.forEach { vm ->
            val imports = vm.containingFile.imports.map { it.name }.toSet()
            if ("androidx.appstate.transform.transform" !in imports) {
                violations.add("${vm.name}: missing androidx.appstate.transform.transform import")
            }
            val stateFlowImport = "kotlinx.coroutines.flow.StateFlow" in imports ||
                "kotlinx.coroutines.flow.MutableStateFlow" in imports
            if (stateFlowImport) {
                violations.add("${vm.name}: imports StateFlow/MutableStateFlow (use Jetpack AppState)")
            }
            val stateFlowProps = vm.properties(includeNested = true).filter { prop ->
                val typeText = prop.type?.text.orEmpty()
                typeText.contains("StateFlow")
            }
            if (stateFlowProps.isNotEmpty()) {
                violations.add("${vm.name}: declares StateFlow property ${stateFlowProps.map { it.name }}")
            }
        }

        assertTrue(
            "Modern ViewModel AppState violations:\n${violations.joinToString("\n")}",
            violations.isEmpty(),
        )
    }

    @Test
    fun viewModelsAndRepositoriesDoNotHoldUiTypes() {
        val targets = productionScope
            .classes()
            .filter { cls ->
                cls.parents().any { it.name == "ViewModel" } || cls.name.endsWith("Repository")
            }
        assertTrue("Expected ViewModel or Repository classes in production scope", targets.isNotEmpty())

        val violations = mutableListOf<String>()
        targets.forEach { cls ->
            val constructorTypes = cls.constructors.flatMap { it.parameters }.map { p ->
                "${p.name}: ${p.type.text}"
            }
            val propertyTypes = cls.properties(includeNested = true).mapNotNull { prop ->
                prop.type?.let { "${prop.name}: ${it.text}" }
            }
            val functionParamTypes = cls.functions(includeNested = true)
                .flatMap { fn -> fn.parameters.map { p -> "${fn.name}(${p.name}: ${p.type.text})" } }

            (constructorTypes + propertyTypes + functionParamTypes).forEach { signature ->
                val matchedUiType = FORBIDDEN_UI_TYPES.firstOrNull { uiType ->
                    Regex("\\b${Regex.escape(uiType)}\\b").containsMatchIn(signature)
                }
                if (matchedUiType != null) {
                    violations.add("${cls.name} holds UI type '$matchedUiType' in `$signature`")
                }
            }
        }

        assertTrue(
            "ViewModels and Repositories must not hold Activity/View/Dialog types:\n${violations.joinToString("\n")}",
            violations.isEmpty(),
        )
    }

    @Test
    fun everyConcreteViewModelHasMatchingUnitTest() {
        val viewModels = concreteViewModels()
        val testClassNames = testScope.classes().map { it.name }.toSet()
        assertTrue("Expected test classes in test scope", testClassNames.isNotEmpty())

        val untested = viewModels.filterNot { vm ->
            testClassNames.any { testName -> testName.startsWith(vm.name) && testName.endsWith("Test") }
        }

        assertTrue(
            "Concrete ViewModels missing a matching *Test class: ${untested.map { it.name }}",
            untested.isEmpty(),
        )
    }

    private companion object {
        val MODULE_DECL_REGEX = Regex("""=\s*module\s*\{""")
        val INCLUDES_REGEX = Regex("""\bincludes\s*\(([^)]*)\)""")
        val LEGACY_STATEFLOW_VM_ALLOWLIST = setOf(
            "MonthlyViewViewModel",
            "PlannerViewModel",
        )
        val FORBIDDEN_UI_TYPES = setOf(
            "Activity",
            "FragmentActivity",
            "ComponentActivity",
            "AppCompatActivity",
            "View",
            "TextView",
            "ListView",
            "Dialog",
            "AlertDialog",
            "ProgressDialog",
        )
    }
}
