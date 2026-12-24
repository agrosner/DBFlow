package com.dbflow5.gradle

import com.dbflow5.compiler.PluginInfo
import org.gradle.api.Project
import org.gradle.api.attributes.Category
import org.gradle.api.attributes.LibraryElements
import org.gradle.api.attributes.Usage
import org.gradle.api.file.Directory
import org.gradle.api.provider.Provider
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.jetbrains.kotlin.gradle.dsl.KotlinProjectExtension
import org.jetbrains.kotlin.compiler.plugin.devkit.DevKitSupportPlugin
import org.jetbrains.kotlin.gradle.plugin.KotlinPlatformType
import org.jetbrains.kotlin.gradle.plugin.KotlinSourceSet
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget

/**
 * Applies the DBFlow compiler plugin and wires everything a consumer used to
 * declare by hand:
 *
 * - the compiler plugin classpath ([getPluginArtifact])
 * - the `io.github.agrosner.dbflow5:lib` runtime dependency on `commonMain`/`main`
 * - the generated-sources directory on `commonMain` (KMP) or `main` (single target)
 * - `-lsqlite3` linker opts for Kotlin/Native binaries
 * - a `dbflowGenerate` task plus ordering so generated sources exist before any
 *   Kotlin compilation consumes them
 *
 * Sources are generated at the end of a compilation (IR), so the compilation
 * that produces them can never compile them. [GENERATE_TASK_NAME] therefore
 * runs the Kotlin JVM compiler over the model sources with the DBFlow plugin in
 * generation-only mode, discarding the class output and keeping the generated
 * Kotlin. Every Kotlin compilation runs afterwards and compiles the generated
 * sources as part of `commonMain`/`main`, so main artifacts contain the
 * generated code and test source sets are not involved.
 */
class DBFlowGradlePlugin : DevKitSupportPlugin(PluginInfo.PLUGIN_INFO) {

    override fun apply(target: Project) {
        super.apply(target)
        target.plugins.withId("org.jetbrains.kotlin.multiplatform") {
            target.configureMultiplatform()
        }
        target.plugins.withId("org.jetbrains.kotlin.jvm") {
            target.configureSingleTarget()
        }
        target.plugins.withId("org.jetbrains.kotlin.android") {
            target.configureSingleTarget()
        }
    }

    // DBFlow wires its runtime into commonMain/main before the generation task resolves
    // the model classpath; don't add it a second time per target.
    override fun Project.shouldAddRuntimeDependency(): Boolean = false

    private fun Project.generatedDir(): Provider<Directory> =
        layout.buildDirectory.dir(GENERATED_DIR)

    private fun Project.configureMultiplatform() {
        val kotlinExtension = extensions.getByType(KotlinMultiplatformExtension::class.java)
        val generateTask = registerGenerateTask(
            modelSourceSetName = "commonMain",
            dependencyScopes = listOf(
                "commonMainImplementation",
                "commonMainApi",
                "commonMainCompileOnly",
            ),
        )
        val generated = generatedDir()
        kotlinExtension.sourceSets.named("commonMain") {
            // Mapping through the task provider carries the task dependency to
            // every compilation that consumes the generated sources.
            kotlin.srcDir(generateTask.map { generated.get() })
            dependencies {
                info.companionLibraryCoordinates.forEach(::implementation)
            }
        }
        kotlinExtension.targets.withType(KotlinNativeTarget::class.java).configureEach {
            binaries.all {
                linkerOpts(SQLITE_LINKER_OPT)
            }
        }
    }

    private fun Project.configureSingleTarget() {
        val kotlinExtension = extensions.getByType(KotlinProjectExtension::class.java)
        val generateTask = registerGenerateTask(
            modelSourceSetName = "main",
            dependencyScopes = listOf("implementation", "api", "compileOnly"),
        )
        val generated = generatedDir()
        kotlinExtension.sourceSets.named("main") {
            kotlin.srcDir(generateTask.map { generated.get() })
        }
        info.companionLibraryCoordinates.forEach { dependencies.add("implementation", it) }
    }

    /**
     * Runs `K2JVMCompiler` over the model source set with the DBFlow plugin in
     * generation-only mode. The JVM view of the model dependencies provides the
     * compile classpath, which also works for native-only projects as long as
     * their `commonMain` dependencies publish a JVM variant.
     */
    private fun Project.registerGenerateTask(
        modelSourceSetName: String,
        dependencyScopes: List<String>,
    ): org.gradle.api.tasks.TaskProvider<GenerateDbflow> {
        // Reuse the consumer KGP's compiler classpath, so code generation runs with
        // the same compiler version as regular compilation.
        val runnerClasspath = configurations.named("kotlinBuildToolsApiClasspath")
        val compilerPlugin = configurations.create("dbflowCompilerPlugin") {
            isCanBeConsumed = false
            // The DevKit packages dependencies and all supported compiler versions in
            // one JVM jar. Explicitly select that runtime artifact (not KMP metadata).
            isTransitive = false
            attributes {
                attribute(KotlinPlatformType.attribute, KotlinPlatformType.jvm)
                attribute(Usage.USAGE_ATTRIBUTE, project.objects.named(Usage::class.java, Usage.JAVA_RUNTIME))
                attribute(Category.CATEGORY_ATTRIBUTE, project.objects.named(Category::class.java, Category.LIBRARY))
                attribute(LibraryElements.LIBRARY_ELEMENTS_ATTRIBUTE, project.objects.named(LibraryElements::class.java, LibraryElements.JAR))
            }
            defaultDependencies {
                val artifact = info.artifact
                add(project.dependencies.create("${artifact.groupId}:${artifact.artifactId}:${artifact.version}"))
            }
        }
        val modelClasspath = configurations.create("dbflowModelClasspath") {
            isCanBeConsumed = false
            attributes {
                attribute(KotlinPlatformType.attribute, KotlinPlatformType.jvm)
                attribute(
                    Usage.USAGE_ATTRIBUTE,
                    project.objects.named(Usage::class.java, Usage.JAVA_API),
                )
                attribute(
                    Category.CATEGORY_ATTRIBUTE,
                    project.objects.named(Category::class.java, Category.LIBRARY),
                )
            }
        }
        dependencyScopes.forEach { scope ->
            configurations.matching { it.name == scope }.configureEach {
                modelClasspath.extendsFrom(this)
            }
        }

        val generated = generatedDir()
        val sourceSet = checkNotNull(kotlinSourceSet(modelSourceSetName))
        val indexDir = layout.buildDirectory.dir("generated/dbflow/migrationResources")
        val indexTask = tasks.register("dbflowMigrationIndex", IndexDbflowMigrations::class.java) {
            val roots = sourceSet.resources.srcDirs.filterNot { it == indexDir.get().asFile }
            scripts.from(roots.map { root ->
                project.fileTree(root) { include("migrations/*/*.sql") }
            })
            output.set(indexDir)
        }
        sourceSet.resources.srcDir(indexTask.map { indexDir.get() })
        val generateTask = tasks.register(GENERATE_TASK_NAME, GenerateDbflow::class.java) {
            group = "dbflow"
            description = "Generates DBFlow adapters and database classes from model sources."
            val roots = sourceSet.kotlin.srcDirs.filterNot {
                it.toPath().startsWith(generated.get().asFile.toPath())
            }
            sources.from(roots.map { root ->
                project.fileTree(root) { include("**/*.kt", "**/*.java") }
            })
            compiler.from(runnerClasspath)
            compilerPlugins.from(compilerPlugin)
            modelDependencies.from(modelClasspath)
            optIns.set(sourceSet.languageSettings.optInAnnotationsInUse.sorted())
            target.set(org.gradle.api.JavaVersion.current().majorVersion)
            output.set(generated)
        }
        return generateTask
    }

    private fun Project.kotlinSourceSet(name: String): KotlinSourceSet? =
        extensions.findByType(KotlinProjectExtension::class.java)
            ?.sourceSets?.findByName(name)

    internal companion object {
        const val PLUGIN_ID = "com.dbflow5.compiler"
        const val GENERATED_DIR = "generated/dbflow/commonMain/kotlin"
        const val SQLITE_LINKER_OPT = "-lsqlite3"
        const val GENERATE_TASK_NAME = "dbflowGenerate"
    }
}
