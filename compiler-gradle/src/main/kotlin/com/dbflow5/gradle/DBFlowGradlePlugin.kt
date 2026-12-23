package com.dbflow5.gradle

import com.dbflow5.compiler.PluginInfo
import org.gradle.api.Project
import org.gradle.api.attributes.Category
import org.gradle.api.attributes.LibraryElements
import org.gradle.api.attributes.Usage
import org.gradle.api.file.Directory
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.JavaExec
import org.gradle.process.CommandLineArgumentProvider
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.jetbrains.kotlin.gradle.dsl.KotlinProjectExtension
import org.jetbrains.kotlin.compiler.plugin.devkit.DevKitSupportPlugin
import org.jetbrains.kotlin.gradle.plugin.KotlinPlatformType
import org.jetbrains.kotlin.gradle.plugin.KotlinSourceSet
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget
import java.io.File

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
    ): org.gradle.api.tasks.TaskProvider<JavaExec> {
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
        val discard = layout.buildDirectory.dir("dbflow/generator-classes")

        val generateTask = tasks.register(GENERATE_TASK_NAME, JavaExec::class.java) {
            group = "dbflow"
            description = "Generates DBFlow adapters and database classes from model sources."
            classpath(runnerClasspath)
            mainClass.set("org.jetbrains.kotlin.cli.jvm.K2JVMCompiler")

            // Snapshot configuration-time state into serializable values so the
            // argument provider stays configuration-cache compatible.
            val sourceSet = project.kotlinSourceSet(modelSourceSetName)
            val generatedRoot = generated.get().asFile
            val discardRoot = discard.get().asFile
            val modelSourceDirs = sourceSet?.kotlin?.srcDirs
                ?.filterNot { it.toPath().startsWith(generatedRoot.toPath()) }
                .orEmpty()
            val optIns = sourceSet?.languageSettings?.optInAnnotationsInUse?.toList().orEmpty()
            val modelClasspathFiles = project.objects.fileCollection().from(modelClasspath)
            val compilerPluginFiles = project.objects.fileCollection().from(compilerPlugin)

            inputs.files(modelSourceDirs).withPropertyName("dbflowModelSources")
            inputs.files(modelClasspathFiles).withPropertyName("dbflowModelClasspath")
            inputs.files(compilerPluginFiles).withPropertyName("dbflowCompilerPlugin")
            outputs.dir(generated).withPropertyName("dbflowGeneratedSources")
            outputs.dir(discard).withPropertyName("dbflowGeneratorClasses")
            argumentProviders.add(
                CommandLineArgumentProvider {
                    buildList {
                        add("-no-stdlib")
                        add("-no-reflect")
                        add("-nowarn")
                        add("-Xallow-no-source-files")
                        add("-jvm-target")
                        add(org.gradle.api.JavaVersion.current().majorVersion)
                        add("-classpath")
                        add(modelClasspathFiles.files.joinToString(File.pathSeparator))
                        add("-d")
                        add(discardRoot.absolutePath)
                        add("-Xplugin=${compilerPluginFiles.files.joinToString(",")}")
                        optIns.forEach { optIn ->
                            add("-opt-in=$optIn")
                        }
                        add("-P")
                        add("plugin:$PLUGIN_ID:generatedDir=${generatedRoot.absolutePath}")
                        add("-P")
                        add("plugin:$PLUGIN_ID:mode=generate")
                        modelSourceDirs.filter(File::exists).forEach { dir ->
                            add(dir.absolutePath)
                        }
                    }
                }
            )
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
