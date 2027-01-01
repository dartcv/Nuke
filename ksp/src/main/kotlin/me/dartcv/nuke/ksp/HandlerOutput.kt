package me.dartcv.nuke.ksp

import me.dartcv.nuke.ksp.ModuleOutput.list
import me.dartcv.nuke.ksp.ModuleOutput.literal
import me.dartcv.nuke.ksp.ModuleOutput.path
import me.dartcv.nuke.ksp.model.HandlerModel
import me.dartcv.nuke.ksp.model.Names

/** Text of a module's handler factories. */
object HandlerOutput {
    const val REGISTRY = "GeneratedHandlers"

    /** [handlers] arrive sorted by id. */
    fun registry(module: String, handlers: List<HandlerModel>): String = buildString {
        append(ModuleOutput.HEADER)
        append("package ${Names.modulePackage(module)}\n\n")
        append("import ${Names.CAPABILITY_PACKAGE}.HandlerThread\n")
        listOf("EventSourceDescriptor", "HandlerDescriptor", "Needs").forEach { append("import ${Names.CAPABILITY_PACKAGE}.impl.$it\n") }
        append("import ${Names.ANNOTATION_PACKAGE}.Stage\n")
        val (sources, others) = handlers.partition { it.isSource }
        append("\nobject $REGISTRY {\n    val handlers: List<HandlerDescriptor> = listOf(\n")
        others.forEach { append("        HandlerDescriptor(${literal(it.id)}, HandlerThread.${it.thread}, ${rest(it)},\n") }
        append("    )\n\n    val sources: List<EventSourceDescriptor> = listOf(\n")
        sources.forEach { append("        EventSourceDescriptor(${literal(it.id)}, ${rest(it)},\n") }
        append("    )\n}\n")
    }

    private fun rest(h: HandlerModel): String {
        val needs = listOf(h.needs.requires, h.needs.optional, h.needs.requiredContracts, h.needs.optionalContracts).joinToString(", ", transform = ::list)
        return "Stage.${h.stage}, Needs($needs)) { ${path(h.className)}(${h.arguments.joinToString(", ")}) }"
    }
}
