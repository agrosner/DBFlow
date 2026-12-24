package com.dbflow5.gradle

import org.gradle.api.DefaultTask
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.*
import org.gradle.process.ExecOperations
import java.io.File
import javax.inject.Inject

@CacheableTask
abstract class GenerateDbflow : DefaultTask() {
    @get:InputFiles
    @get:IgnoreEmptyDirectories
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val sources: ConfigurableFileCollection

    @get:Classpath abstract val compiler: ConfigurableFileCollection
    @get:Classpath abstract val compilerPlugins: ConfigurableFileCollection
    @get:Classpath abstract val modelDependencies: ConfigurableFileCollection
    @get:Input abstract val optIns: ListProperty<String>
    @get:Input abstract val target: Property<String>
    @get:OutputDirectory abstract val output: DirectoryProperty
    @get:Inject abstract val processes: ExecOperations

    @TaskAction
    fun generate() {
        val staging = temporaryDir.resolve("sources")
        val classes = temporaryDir.resolve("classes")
        for (dir in listOf(staging, classes)) {
            check(dir.deleteRecursively() && dir.mkdirs())
        }
        val files = sources.files
        if (files.isNotEmpty()) {
            val arguments = buildList {
                addAll(listOf("-no-stdlib", "-no-reflect", "-nowarn", "-jvm-target", target.get()))
                addAll(listOf("-classpath", modelDependencies.asPath, "-d", classes.absolutePath))
                add("-Xplugin=${compilerPlugins.files.joinToString(",") { it.absolutePath }}")
                optIns.get().forEach { add("-opt-in=$it") }
                addAll(listOf("-P", "plugin:com.dbflow5.compiler:generatedDir=${staging.absolutePath}"))
                addAll(listOf("-P", "plugin:com.dbflow5.compiler:mode=generate"))
                files.forEach { add(it.absolutePath) }
            }
            processes.javaexec {
                classpath(compiler)
                mainClass.set("org.jetbrains.kotlin.cli.jvm.K2JVMCompiler")
                args(arguments)
            }.assertNormalExitValue()
        }
        syncGenerated(staging, output.get().asFile)
    }
}

// Commit the staged tree only after successful generation. Keep timestamps on unchanged files.
private fun syncGenerated(staged: File, output: File) {
    output.mkdirs()
    staged.walkTopDown().filter { it.isFile }.forEach { file ->
        val dest = output.resolve(file.relativeTo(staged))
        if (!dest.exists() || !dest.readBytes().contentEquals(file.readBytes())) {
            file.copyTo(dest, overwrite = true)
        }
    }
    output.walkBottomUp().filter { it != output }.forEach { file ->
        if (!staged.resolve(file.relativeTo(output)).exists()) check(file.delete())
    }
}

@CacheableTask
abstract class IndexDbflowMigrations : DefaultTask() {
    @get:InputFiles
    @get:IgnoreEmptyDirectories
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val scripts: ConfigurableFileCollection
    @get:OutputDirectory abstract val output: DirectoryProperty

    @TaskAction
    fun index() {
        val staging = temporaryDir.resolve("index")
        check(staging.deleteRecursively() && staging.mkdirs())
        scripts.files.groupBy { it.parentFile.name }.forEach { (database, files) ->
            val names = files.map { it.name }.sorted()
            require(names.distinct().size == names.size) { "Duplicate migration in $database" }
            val file = staging.resolve("migrations/$database/index-v1.txt")
            file.parentFile.mkdirs()
            file.writeText(names.joinToString("\n", postfix = "\n"))
        }
        syncGenerated(staging, output.get().asFile)
    }
}
