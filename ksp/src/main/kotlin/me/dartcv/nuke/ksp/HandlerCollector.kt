package me.dartcv.nuke.ksp

import com.google.devtools.ksp.getAllSuperTypes
import com.google.devtools.ksp.processing.KSPLogger
import com.google.devtools.ksp.symbol.ClassKind
import com.google.devtools.ksp.symbol.KSClassDeclaration
import com.google.devtools.ksp.symbol.KSDeclaration
import com.google.devtools.ksp.symbol.KSFile
import com.google.devtools.ksp.symbol.KSType
import com.google.devtools.ksp.symbol.KSTypeParameter
import com.google.devtools.ksp.symbol.Modifier
import me.dartcv.nuke.ksp.model.HandlerModel
import me.dartcv.nuke.ksp.model.Names

data class CollectedHandler(val model: HandlerModel, val file: KSFile?)

/** Reads @CapabilityHandler and @EventSource classes (docs/05 sections 8 and 9). */
class HandlerCollector(private val logger: KSPLogger) {
    fun handler(type: KSClassDeclaration): CollectedHandler? = collect(type, "CapabilityHandler", "capability", "Capability")

    fun source(type: KSClassDeclaration): CollectedHandler? = collect(type, "EventSource", "event", "Event")

    private fun collect(type: KSClassDeclaration, annotation: String, parameter: String, contractKind: String): CollectedHandler? {
        val name = type.fullName
        var valid = true
        fun fail(message: String) {
            valid = false
            logger.error(message, type)
        }
        val arguments = type.arguments(annotation, Names.CAPABILITY_PACKAGE)!!
        val contract = contractOf(arguments[parameter], contractKind)
        if (contract == null) {
            fail("$name: ${(arguments[parameter] as? KSType)?.declaration?.fullName} is not a @${contractKind}Spec object")
            return null
        }
        val constructor = type.primaryConstructor
        val hidden = generateSequence<KSDeclaration>(type) { it.parentDeclaration }.any { it.isHidden() }
        if (type.classKind != ClassKind.CLASS || hidden || constructor?.isHidden() == true || type.typeParameters.isNotEmpty() ||
            Modifier.ABSTRACT in type.modifiers || Modifier.SEALED in type.modifiers || Modifier.INNER in type.modifiers
        ) {
            fail("$name: must be a class with a visible constructor that is not private, abstract, inner or generic")
            return null
        }
        val isSource = contractKind == "Event"
        if (isSource) {
            if (type.getAllSuperTypes().none { it.declaration.fullName == "${Names.CAPABILITY_PACKAGE}.spi.Bootstrappable" }) fail("$name: must implement Bootstrappable")
        } else if (type.argumentsOf("${Names.CAPABILITY_PACKAGE}.spi.Handler") != contract.types) {
            fail("$name: must implement Handler with the types of ${contract.className}")
        }
        val injected = constructor?.parameters.orEmpty().mapNotNull { p ->
            val wanted = expandAliases(p.type.resolve())
            val service = SERVICES[wanted.declaration.fullName]
            when {
                service != null -> "it.$service"
                !isSource || wanted.declaration.fullName != "${Names.CAPABILITY_PACKAGE}.spi.EventSink" -> null.also { fail("$name: cannot inject ${wanted.declaration.simpleName.asString()}") }
                wanted.arguments.map { it.type?.resolve() } != contract.types -> null.also { fail("$name: cannot inject $wanted, its event carries ${contract.types.single()}") }
                else -> "it.sink(${ModuleOutput.path(contract.className)})"
            }
        }
        val needs = needsOf(type, ::fail)
        if (!valid) return null
        val thread = if (isSource) "" else enumName(arguments["thread"])
        return CollectedHandler(HandlerModel(contract.id, name, isSource, thread, enumName(arguments["stage"]), needs, injected), type.containingFile)
    }

    /** The type arguments that this class gives to its supertype [name], also through generic classes in between. */
    private fun KSClassDeclaration.argumentsOf(name: String, own: Map<String, KSType?> = emptyMap()): List<KSType?>? {
        for (reference in superTypes) {
            val type = expandAliases(reference.resolve())
            val declaration = type.declaration as? KSClassDeclaration ?: continue
            val arguments = type.arguments.map { a ->
                a.type?.resolve()?.let { if (it.declaration is KSTypeParameter) own[it.declaration.simpleName.asString()] else it }
            }
            if (declaration.fullName == name) return arguments
            val names = declaration.typeParameters.map { it.name.asString() }
            declaration.argumentsOf(name, names.zip(arguments).toMap())?.let { return it }
        }
        return null
    }

    private companion object {
        /** What a constructor may ask for, by the property of HandlerServices. */
        val SERVICES = mapOf(
            "me.dartcv.nuke.runtime.hook.HookService" to "hooks",
            "${Names.QUERY_PACKAGE}.QueryResults" to "queries",
            "me.dartcv.nuke.host.service.HostServices" to "host",
        )
    }
}
