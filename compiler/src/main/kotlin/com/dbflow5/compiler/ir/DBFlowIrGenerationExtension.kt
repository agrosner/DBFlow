package com.dbflow5.compiler.ir

import com.dbflow5.codegen.shared.ClassModel
import com.dbflow5.codegen.shared.validation.ValidationException
import com.dbflow5.compiler.CompilerModule
import com.grosner.dbflow5.codegen.kotlin.writer.ObjectWriter
import org.jetbrains.kotlin.backend.common.extensions.IrGenerationExtension
import org.jetbrains.kotlin.backend.common.extensions.IrPluginContext
import org.jetbrains.kotlin.cli.common.messages.CompilerMessageSeverity
import org.jetbrains.kotlin.cli.common.messages.MessageCollector
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrDeclaration
import org.jetbrains.kotlin.ir.util.isFileClass
import org.koin.core.Koin
import org.koin.dsl.koinApplication
import java.io.File

internal class DBFlowIrGenerationExtension(
    private val generatedDir: String?,
    private val messageCollector: MessageCollector,
    /**
     * Generation-only compilations discard their class output, so the createDB
     * rewrite (which needs the not-yet-compiled generated database class) is
     * skipped instead of failing resolution.
     */
    private val generateOnly: Boolean = false,
) : IrGenerationExtension {

    override fun generate(moduleFragment: IrModuleFragment, pluginContext: IrPluginContext) {
        if (!generateOnly) {
            CreateDbIrTransformer(pluginContext, messageCollector).transform(moduleFragment)
        }

        val classes = collectDbFlowClasses(moduleFragment)
        val output = File(
            generatedDir ?: System.getProperty(GENERATED_DIR_PROPERTY).orEmpty().ifEmpty { "" }
        )
        val skipWriter = output.path.isNotEmpty() && moduleFragment.compilesGeneratedSources(output)

        if (classes.isEmpty()) {
            CompanionPropertyIrTransformer(pluginContext).transform(moduleFragment)
            return
        }

        val known = classes.associateBy { irClass -> irClass.toPoetClassName() }
        val resolver = IrClassNameResolver(pluginContext, known)
        val koinApp = koinApplication {
            modules(CompilerModule.modules())
        }
        val koin: Koin = koinApp.koin
        try {
            val parser = koin.get<IrClassParser>()
            val fieldSanitizer = koin.get<com.dbflow5.codegen.shared.parser.FieldSanitizer>()
            fieldSanitizer.applyResolver(resolver)
            val models = classes.flatMap { parser.parse(it) }
            val classModels = models.filterIsInstance<ClassModel>()
            val writer = koin.get<ObjectWriter>()
            if (!skipWriter && models.isNotEmpty() && output.path.isNotEmpty()) {
                output.mkdirs()
                writer.write(resolver, models) { fileSpec ->
                    fileSpec.writeTo(output)
                }
            } else if (skipWriter && classModels.isNotEmpty()) {
                writer.prepareAllocation(classModels)
            }
            CompanionPropertyIrTransformer(pluginContext).transform(moduleFragment)
            if (classModels.isNotEmpty()) {
                val nameAllocator = koin.get<com.squareup.kotlinpoet.NameAllocator>()
                CompanionAdapterIrTransformer(pluginContext, moduleFragment, classModels, nameAllocator)
                    .transform(moduleFragment)
            }
            if (skipWriter || models.isEmpty()) return
        } catch (exception: ValidationException) {
            messageCollector.report(
                CompilerMessageSeverity.ERROR,
                exception.message ?: exception.toString(),
            )
        } finally {
            koinApp.close()
        }
    }

    private fun collectDbFlowClasses(moduleFragment: IrModuleFragment): List<IrClass> {
        val classes = mutableListOf<IrClass>()
        fun collect(declaration: IrDeclaration) {
            if (declaration is IrClass) {
                if (!declaration.isFileClass && declaration.hasDbFlowAnnotation()) {
                    classes += declaration
                }
                declaration.declarations.forEach(::collect)
            }
        }
        moduleFragment.files.forEach { file ->
            file.declarations.forEach(::collect)
        }
        return classes
    }
}

private fun IrClass.hasDbFlowAnnotation(): Boolean =
    hasAnnotation(IrTypeFqNames.Table) ||
        hasAnnotation(IrTypeFqNames.Query) ||
        hasAnnotation(IrTypeFqNames.ModelView) ||
        hasAnnotation(IrTypeFqNames.Database) ||
        hasAnnotation(IrTypeFqNames.TypeConverter) ||
        hasAnnotation(IrTypeFqNames.ManyToMany) ||
        hasAnnotation(IrTypeFqNames.MultipleManyToMany) ||
        hasAnnotation(IrTypeFqNames.OneToMany) ||
        hasAnnotation(IrTypeFqNames.Migration)

internal const val GENERATED_DIR_PROPERTY = "dbflow.generated.dir"

private fun IrModuleFragment.compilesGeneratedSources(output: File): Boolean {
    val root = output.canonicalFile.toPath()
    return files.any { file ->
        val path = runCatching { File(file.fileEntry.name).canonicalFile.toPath() }.getOrNull()
        path != null && path.startsWith(root)
    }
}
