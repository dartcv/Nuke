package me.dartcv.nuke.ksp

import com.google.devtools.ksp.processing.SymbolProcessor
import com.google.devtools.ksp.processing.SymbolProcessorEnvironment
import com.google.devtools.ksp.processing.SymbolProcessorProvider

/** Options: nuke.module (required), the Gradle path in dotted form; nuke.mode, "module" (default) or "aggregate". */
class NukeProcessorProvider : SymbolProcessorProvider {
    override fun create(environment: SymbolProcessorEnvironment): SymbolProcessor =
        NukeProcessor(environment.codeGenerator, environment.logger, environment.options)
}
