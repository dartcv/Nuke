package me.dartcv.nuke.ksp

import me.dartcv.nuke.ksp.model.ContractModel
import me.dartcv.nuke.ksp.model.ContractRules
import me.dartcv.nuke.ksp.model.FeatureModel
import me.dartcv.nuke.ksp.model.FeatureRules
import me.dartcv.nuke.ksp.model.HandlerModel
import me.dartcv.nuke.ksp.model.Names
import me.dartcv.nuke.ksp.model.QueryModel
import me.dartcv.nuke.ksp.model.QueryRules

/** A module's contribution to the catalog; [catalog] holds one JSON object per entry of [features], in the same order. */
data class IndexModel(
    val module: String,
    val registry: String,
    val features: List<String>,
    val strings: List<String>,
    val catalog: List<String>,
    val queryRegistry: String = "",
    val queries: List<String> = emptyList(),
    val uses: List<String> = emptyList(),
    val contractRegistry: String = "",
    val capabilities: List<String> = emptyList(),
    val events: List<String> = emptyList(),
    val handlerRegistry: String = "",
    val handlers: List<String> = emptyList(),
    val sources: List<String> = emptyList(),
) {
    val isEmpty: Boolean get() = features.isEmpty() && queries.isEmpty() && contractRegistry.isEmpty() && handlerRegistry.isEmpty()

    /** Pairs of user and query id, from "user>query" and "user?query" (see GeneratedIndex). */
    fun uses(kind: Char): List<Pair<String, String>> =
        uses.filter { kind in it }.map { it.substringBefore(kind) to it.substringAfter(kind) }
}

/** Text of the application module's outputs, and the checks that need every module (docs/02 section 4). */
object AggregateOutput {
    const val CATALOG = "ModuleCatalog"

    /** [queries] must list upstream queries first. */
    fun local(
        module: String,
        features: List<FeatureModel>,
        queries: List<QueryModel> = emptyList(),
        contracts: List<ContractModel> = emptyList(),
        handlers: List<HandlerModel> = emptyList(),
    ): IndexModel = IndexModel(
        module,
        if (features.isEmpty()) "" else ModuleOutput.registryName(module),
        features.map { it.id },
        (features.flatMap(FeatureRules::strings) + contracts.flatMap(ContractRules::strings)).distinct().sorted(),
        features.map { ModuleOutput.catalogEntry(module, it) },
        if (queries.isEmpty()) "" else "${Names.modulePackage(module)}.${ModuleOutput.QUERY_REGISTRY}",
        queries.map { it.id },
        queries.flatMap { q -> q.dependsOn.map { "${q.id}>$it" } } +
            features.flatMap { it.needs.uses(it.id) } + handlers.flatMap { it.needs.uses("@${it.id}") },
        if (contracts.isEmpty()) "" else "${Names.modulePackage(module)}.${ContractOutput.REGISTRY}",
        contracts.filterNot { it.isEvent }.map { it.id },
        contracts.filter { it.isEvent }.map { it.id },
        if (handlers.isEmpty()) "" else "${Names.modulePackage(module)}.${HandlerOutput.REGISTRY}",
        handlers.filterNot { it.isSource }.map { it.id },
        handlers.filter { it.isSource }.map { it.id },
    )

    fun duplicateIds(indexes: List<IndexModel>): List<String> =
        duplicateIds("feature", indexes) { it.features } + duplicateIds("query", indexes) { it.queries } +
            duplicateIds("contract", indexes) { it.capabilities + it.events } +
            duplicateIds("handler", indexes) { it.handlers + it.sources }

    private fun duplicateIds(kind: String, indexes: List<IndexModel>, ids: (IndexModel) -> List<String>): List<String> =
        indexes.flatMap { index -> ids(index).map { it to index.module } }
            .groupBy({ it.first }, { it.second }).toSortedMap().filterValues { it.size > 1 }
            .map { (id, modules) -> "Duplicate $kind id \"$id\" in modules ${modules.sorted().joinToString(", ")}" }

    /** A query or contract that no module's index lists, because its module does not run the processor. */
    fun unknownQueries(indexes: List<IndexModel>): List<String> {
        val known = indexes.flatMapTo(HashSet()) { index -> index.queries + (index.capabilities + index.events).map { "@$it" } }
        return indexes.flatMap { it.uses('>') + it.uses('?') }.filter { it.second !in known }
            .map { (user, used) -> "${user.removePrefix("@")} uses the unknown ${if (used.startsWith("@")) "contract" else "query"} ${used.removePrefix("@")}" }.sorted()
    }

    /** Contracts that nothing in the module carries out; they are never available. */
    fun unhandledContracts(indexes: List<IndexModel>): List<String> {
        val handled = indexes.flatMapTo(HashSet()) { it.handlers + it.sources }
        return indexes.flatMap { it.capabilities + it.events }.filter { it !in handled }.sorted()
    }

    /** A cycle of handlers that call each other, or null; an optional dependency counts, since it may call as well. */
    fun contractCycle(indexes: List<IndexModel>): List<String>? {
        val uses = indexes.flatMap { it.uses('>') + it.uses('?') }.filter { it.first.startsWith("@") && it.second.startsWith("@") }
            .groupBy({ it.first.drop(1) }, { it.second.drop(1) })
        val ids = indexes.flatMap { it.capabilities + it.events }.sorted()
        return QueryRules.order(ids.map { QueryModel(it, "", uses[it].orEmpty()) }).cycle
    }

    /** Queries that are still scanned although nothing needs them. */
    fun unusedQueries(indexes: List<IndexModel>): List<String> {
        val used = indexes.flatMap { it.uses('>') + it.uses('?') }.mapTo(HashSet()) { it.second }
        return indexes.flatMap { it.queries }.filter { it !in used }.sorted()
    }

    /** Keys derived in more than one module; the processor has already checked each module on its own. */
    fun sharedStrings(indexes: List<IndexModel>): List<String> =
        indexes.flatMap { index -> index.strings.distinct().map { it to index.module } }
            .groupBy({ it.first }, { it.second }).toSortedMap().filterValues { it.size > 1 }
            .map { (key, modules) -> "String key \"$key\" is derived in modules ${modules.sorted().joinToString(", ")}" }

    fun catalog(module: String, indexes: List<IndexModel>): String = buildString {
        append(ModuleOutput.HEADER)
        append("package ${Names.modulePackage(module)}\n\n")
        append("import ${Names.API_PACKAGE}.FeatureDescriptor\n")
        append("import ${Names.CAPABILITY_PACKAGE}.Contract\n")
        append("import ${Names.CAPABILITY_PACKAGE}.EventContract\n")
        append("import ${Names.CAPABILITY_PACKAGE}.impl.EventSourceDescriptor\n")
        append("import ${Names.CAPABILITY_PACKAGE}.impl.HandlerDescriptor\n")
        append("import ${Names.QUERY_PACKAGE}.QueryNode\n\n")
        append("/** Everything the module declares: features and contracts sorted by id, queries with upstream queries first. */\nobject $CATALOG {\n")
        val registries = indexes.filter { it.registry.isNotEmpty() }.sortedBy { it.module }
        if (registries.isEmpty()) {
            append("    val features: List<FeatureDescriptor> = emptyList()\n")
        } else {
            append("    val features: List<FeatureDescriptor> = listOf(\n")
            registries.forEach { append("        ${it.registry}.descriptors,\n") }
            append("    ).flatten().sortedBy { it.id }\n")
        }
        val queries = indexes.filter { it.queryRegistry.isNotEmpty() }.sortedBy { it.module }
        if (queries.isEmpty()) {
            append("\n    val queries: List<QueryNode> = emptyList()\n")
        } else {
            append("\n    val queries: List<QueryNode> = listOf(\n")
            queries.forEach { append("        ${it.queryRegistry}.nodes,\n") }
            append("    ).flatten()\n")
        }
        val parts = listOf(
            Triple("capabilities", "Contract<*, *>", IndexModel::contractRegistry),
            Triple("events", "EventContract<*>", IndexModel::contractRegistry),
            Triple("handlers", "HandlerDescriptor", IndexModel::handlerRegistry),
            Triple("sources", "EventSourceDescriptor", IndexModel::handlerRegistry),
        )
        for ((name, type, registry) in parts) {
            append("\n    val $name: List<$type> = listOf<List<$type>>(\n")
            indexes.sortedBy { it.module }.map(registry).filter { it.isNotEmpty() }.forEach { append("        $it.$name,\n") }
            append("    ).flatten().sortedBy { it.id }\n")
        }
        append("}\n")
    }

    fun requiredStrings(indexes: List<IndexModel>, categories: List<String>): String =
        "# Generated by :ksp aggregate mode. Derived string keys required by checkStrings.\n" +
            (indexes.flatMap { it.strings } + categories.map(Names::categoryKey)).distinct().sorted().joinToString("") { "$it\n" }

    fun catalogJson(indexes: List<IndexModel>): String {
        val entries = indexes.flatMap { it.features.zip(it.catalog) }.sortedBy { it.first }.joinToString(",") { it.second }
        val features = indexes.flatMapTo(HashSet()) { it.features }
        val needs = indexes.flatMap { it.uses('>') }.groupBy({ it.first }, { it.second })
        val locks = sortedMapOf<String, MutableSet<String>>()
        for (feature in features) for (query in upstream(feature, needs)) locks.getOrPut(query) { sortedSetOf() } += feature
        val queries = indexes.flatMap { index -> index.queries.map { it to index.module } }.sortedBy { it.first }.joinToString(",") { (id, module) ->
            "{\"id\":${ModuleOutput.json(id)},\"module\":${ModuleOutput.json(module)}," +
                "\"dependsOn\":${ModuleOutput.jsonArray(needs[id].orEmpty())},\"locks\":${ModuleOutput.jsonArray(locks[id].orEmpty().toList())}}"
        }
        return "{\"version\":1,\"features\":[$entries],\"queries\":[$queries]," +
            "\"capabilities\":${ModuleOutput.jsonArray(indexes.flatMap { it.capabilities }.sorted())}," +
            "\"events\":${ModuleOutput.jsonArray(indexes.flatMap { it.events }.sorted())}}\n"
    }

    /** Every query [user] needs, directly or through another query. */
    private fun upstream(user: String, needs: Map<String, List<String>>): Set<String> {
        val found = LinkedHashSet<String>()
        val open = ArrayDeque(needs[user].orEmpty())
        while (open.isNotEmpty()) open.removeFirst().let { if (found.add(it)) open += needs[it].orEmpty() }
        return found
    }
}
