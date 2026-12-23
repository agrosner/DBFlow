package com.dbflow5.compiler

import org.jetbrains.kotlin.cli.common.messages.MessageCollector
import org.jetbrains.kotlin.config.CompilerConfiguration
import org.jetbrains.kotlin.fir.expressions.FirResolvedQualifier
import org.jetbrains.kotlin.name.ClassId

// Compiler APIs changed in 2.4.20. Keep version-specific APIs out of shared logic.
internal expect fun CompilerConfiguration.dbflowMessageCollector(): MessageCollector
internal expect fun FirResolvedQualifier.dbflowClassId(): ClassId?
