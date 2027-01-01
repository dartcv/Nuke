package me.dartcv.nuke.ksp

import com.google.devtools.ksp.processing.KSPLogger
import com.google.devtools.ksp.symbol.ClassKind
import com.google.devtools.ksp.symbol.KSClassDeclaration
import com.google.devtools.ksp.symbol.KSFile
import com.google.devtools.ksp.symbol.KSType
import me.dartcv.nuke.ksp.model.ContractModel
import me.dartcv.nuke.ksp.model.ContractRules
import me.dartcv.nuke.ksp.model.Names
import me.dartcv.nuke.ksp.model.Payload
import me.dartcv.nuke.ksp.model.SchemaWriter

data class CollectedContract(val model: ContractModel, val file: KSFile?)

/** Reads @CapabilitySpec and @EventSpec objects (docs/05 section 2). */
class ContractCollector(private val logger: KSPLogger, private val models: ModelCollector) {
    fun capability(type: KSClassDeclaration): CollectedContract? = collect(type, "CapabilitySpec", "Capability")

    fun event(type: KSClassDeclaration): CollectedContract? = collect(type, "EventSpec", "Event")

    private fun collect(type: KSClassDeclaration, annotation: String, contract: String): CollectedContract? {
        val name = type.fullName
        val arguments = type.arguments(annotation, Names.CAPABILITY_PACKAGE)!!
        val base = type.superTypes.map { it.resolve() }.firstOrNull { it.declaration.fullName == "${Names.CAPABILITY_PACKAGE}.$contract" }
        val problems = mutableListOf<String>()
        if (type.classKind != ClassKind.OBJECT || type.isHidden() || base == null) problems += "must be a public object that implements $contract"
        val id = arguments["id"] as String
        if (!ContractRules.isValidId(id)) problems += "id \"$id\" must be lower snake case words joined by dots"
        val summary = arguments["summary"] as String
        if (summary.isBlank()) problems += "summary must not be blank"
        val timeoutMs = arguments["timeoutMs"] as Long? ?: 0
        if (contract == "Capability" && timeoutMs <= 0) problems += "timeoutMs must be positive"
        problems.forEach { logger.error("$name: $it", type) }
        if (problems.isNotEmpty()) return null

        val payloads = base!!.arguments.map { payload(it.type!!.resolve(), type) }
        if (payloads.any { it == null }) return null
        val model = ContractModel(
            id, name, enumName(arguments["risk"]), arguments["audience"]?.let(::enumName).orEmpty(), summary, timeoutMs, payloads[0]!!, payloads.getOrNull(1),
        )
        return CollectedContract(model, type.containingFile)
    }

    private fun payload(type: KSType, owner: KSClassDeclaration): Payload? {
        val declaration = expandAliases(type).declaration as? KSClassDeclaration
        if (declaration?.fullName == "kotlin.Unit") return Payload("Codecs.UNIT", SchemaWriter.write(SchemaWriter.objectSchema(emptyList())))
        if (declaration?.arguments("Model", Names.CAPABILITY_PACKAGE) == null) {
            logger.error("${owner.fullName}: $type is not a @Model class or Unit", owner)
            return null
        }
        return models.model(declaration)?.let { Payload(it.codec, SchemaWriter.write(it.schema)) }
    }
}
