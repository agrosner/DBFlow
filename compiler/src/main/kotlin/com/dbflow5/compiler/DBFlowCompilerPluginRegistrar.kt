package com.dbflow5.compiler

import com.dbflow5.compiler.fir.DBFlowFirExtensionRegistrar
import com.dbflow5.compiler.ir.DBFlowIrGenerationExtension
import org.jetbrains.kotlin.backend.common.extensions.IrGenerationExtension
import org.jetbrains.kotlin.compiler.plugin.CompilerPluginRegistrar
import org.jetbrains.kotlin.compiler.plugin.ExperimentalCompilerApi
import org.jetbrains.kotlin.compiler.plugin.devkit.DevKitComponentRegistrar
import org.jetbrains.kotlin.config.CompilerConfiguration
import org.jetbrains.kotlin.config.MessageCollectorAccess
import org.jetbrains.kotlin.config.messageCollector
import org.jetbrains.kotlin.fir.extensions.FirExtensionRegistrarAdapter

/**
 * Metro-style K2 plugin entry: FIR for analysis, IR for code generation.
 */
@OptIn(ExperimentalCompilerApi::class, MessageCollectorAccess::class)
class DBFlowCompilerPluginRegistrar : DevKitComponentRegistrar {

    override fun CompilerPluginRegistrar.ExtensionStorage.registerExtensions(configuration: CompilerConfiguration) {
        val generatedDir = configuration.get(GENERATED_DIR_KEY)
        val generateOnly =
            configuration.get(MODE_KEY) == DBFlowCommandLineProcessor.MODE_GENERATE
        FirExtensionRegistrarAdapter.registerExtension(DBFlowFirExtensionRegistrar())
        IrGenerationExtension.registerExtension(
            DBFlowIrGenerationExtension(
                generatedDir = generatedDir,
                messageCollector = configuration.messageCollector,
                generateOnly = generateOnly,
            )
        )
    }
}
