package me.dartcv.nuke.ksp

import com.google.devtools.ksp.impl.KotlinSymbolProcessing
import com.google.devtools.ksp.processing.KSPJvmConfig
import com.google.devtools.ksp.processing.KSPLogger
import com.google.devtools.ksp.symbol.KSNode
import me.dartcv.nuke.capability.Capability
import me.dartcv.nuke.runtime.annotation.GeneratedIndex
import java.io.File
import org.json.JSONObject

/** Runs the real KSP2 analysis with [NukeProcessorProvider] over fixture sources. */
class KspHarness(private val tmp: File) {
    data class Result(val ok: Boolean, val errors: List<String>, val files: Map<String, String>, val warnings: List<String>)

    fun run(sources: Map<String, String>, options: Map<String, String>): Result {
        val src = File(tmp, "src").apply {
            deleteRecursively()
            mkdirs()
        }
        sources.forEach { (name, text) -> File(src, name).writeText(text) }
        val out = File(tmp, "out").apply { deleteRecursively() }
        val errors = mutableListOf<String>()
        val warnings = mutableListOf<String>()
        val logger = object : KSPLogger {
            override fun logging(message: String, symbol: KSNode?) = Unit
            override fun info(message: String, symbol: KSNode?) = Unit
            override fun warn(message: String, symbol: KSNode?) {
                warnings += message
            }
            override fun error(message: String, symbol: KSNode?) {
                errors += message
            }
            override fun exception(e: Throwable) {
                errors += e.stackTraceToString()
            }
        }
        val config = KSPJvmConfig.Builder().apply {
            moduleName = "fixture"
            sourceRoots = listOf(src)
            libraries = LIBRARIES
            jdkHome = File(System.getProperty("java.home"))
            projectBaseDir = tmp
            outputBaseDir = out
            cachesDir = File(out, "caches")
            classOutputDir = File(out, "classes")
            kotlinOutputDir = File(out, "kotlin")
            javaOutputDir = File(out, "java")
            resourceOutputDir = File(out, "resources")
            languageVersion = "2.2"
            apiVersion = "2.2"
            jvmTarget = "21"
            processorOptions = options
        }.build()
        val exit = KotlinSymbolProcessing(config, listOf(NukeProcessorProvider()), logger).execute()
        val files = listOf("kotlin", "resources").flatMap { dir ->
            val base = File(out, dir)
            base.walkTopDown().filter { it.isFile }.map { "$dir/${it.relativeTo(base).invariantSeparatorsPath}" to it.readText() }.toList()
        }.toMap()
        return Result(exit == KotlinSymbolProcessing.ExitCode.OK && errors.isEmpty(), errors, files, warnings)
    }

    private companion object {
        private fun location(type: Class<*>) = File(type.protectionDomain.codeSource.location.toURI())

        /** Kotlin's standard library, :core:runtime, :capability:api, org.json and the test classes (which hold a compiled library index). */
        val LIBRARIES: List<File> = listOf(location(Unit::class.java), location(GeneratedIndex::class.java), location(Capability::class.java), location(JSONObject::class.java), location(KspHarness::class.java))
    }
}
