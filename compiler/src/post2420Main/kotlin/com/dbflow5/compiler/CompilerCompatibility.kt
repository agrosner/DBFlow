package com.dbflow5.compiler

import org.jetbrains.kotlin.cli.common.messages.MessageCollector
import org.jetbrains.kotlin.config.CompilerConfiguration
import org.jetbrains.kotlin.fir.expressions.FirResolvedQualifier
import org.jetbrains.kotlin.name.ClassId

import org.jetbrains.kotlin.config.MessageCollectorAccess
import org.jetbrains.kotlin.config.messageCollector

@OptIn(MessageCollectorAccess::class)
internal actual fun CompilerConfiguration.dbflowMessageCollector(): MessageCollector = messageCollector
internal actual fun FirResolvedQualifier.dbflowClassId(): ClassId? = qualifierSymbol?.classId
