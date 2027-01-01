package me.dartcv.nuke.ksp

import com.google.devtools.ksp.KspExperimental
import com.google.devtools.ksp.buildApiFeatures
import com.google.devtools.ksp.getClassDeclarationByName
import com.google.devtools.ksp.processing.CodeGenerator
import com.google.devtools.ksp.processing.Dependencies
import com.google.devtools.ksp.processing.KSPLogger
import com.google.devtools.ksp.processing.Resolver
import com.google.devtools.ksp.processing.SymbolProcessor
import com.google.devtools.ksp.symbol.ClassKind
import com.google.devtools.ksp.symbol.KSAnnotated
import com.google.devtools.ksp.symbol.KSClassDeclaration
import com.google.devtools.ksp.validate
import me.dartcv.nuke.ksp.model.ContractRules
import me.dartcv.nuke.ksp.model.FeatureRules
import me.dartcv.nuke.ksp.model.Names
import me.dartcv.nuke.ksp.model.QueryRules

/** Collects @Feature classes over all rounds and writes the outputs once, in [finish] (docs/02 section 4). */
class NukeProcessor(
    private val codeGenerator: CodeGenerator,
    private val logger: KSPLogger,
    options: Map<String, String>,
) : SymbolProcessor {
    override val apiFeatures = buildApiFeatures {
        enableBackingFields = false
        enableContextParameters = false
    }

    private val module: String? = options["nuke.module"]
    private val aggregate: Boolean = options["nuke.mode"] == "aggregate"
    private val collector = FeatureCollector(logger)
    private val queryCollector = QueryCollector(logger)
    private val models = ModelCollector(logger)
    private val contractCollector = ContractCollector(logger, models)
    private val contracts = mutableListOf<CollectedContract>()
    private val handlerCollector = HandlerCollector(logger)
    private val handlers = mutableListOf<CollectedHandler>()
    private val features = mutableListOf<CollectedFeature>()
    private val queries = mutableListOf<CollectedQuery>()
    private var unresolved: List<KSAnnotated> = emptyList()
    private var libraries: List<IndexModel>? = null
    private var categories: List<String> = emptyList()

    override fun process(resolver: Resolver): List<KSAnnotated> {
        if (module == null) {
            logger.error("processor option nuke.module is required")
            return emptyList()
        }
        if (aggregate && libraries == null) {
            libraries = readIndexes(resolver)
            categories = readCategories(resolver)
        }
        unresolved = emptyList()
        resolved(resolver, "Feature").mapNotNullTo(features, collector::collect)
        resolved(resolver, "QueryGroup").flatMapTo(queries, queryCollector::collect)
        for (type in resolved(resolver, "DependsOn")) {
            if (type.queryId() == null) logger.error("@DependsOn ${type.fullName} is not a query in a @QueryGroup object", type)
        }
        for (name in listOf("Requires", "Optional")) for (type in resolved(resolver, name)) {
            val supported = type.arguments("Feature") != null || listOf("CapabilityHandler", "EventSource").any { type.arguments(it, Names.CAPABILITY_PACKAGE) != null }
            if (!supported) logger.error("@$name is only supported on a @Feature, @CapabilityHandler or @EventSource class", type)
        }
        // Sorted, so that codecs come out in the same order in every build.
        resolved(resolver, "Model", Names.CAPABILITY_PACKAGE).sortedBy { it.fullName }.forEach(models::model)
        resolved(resolver, "CapabilitySpec", Names.CAPABILITY_PACKAGE).sortedBy { it.fullName }.mapNotNullTo(contracts, contractCollector::capability)
        resolved(resolver, "EventSpec", Names.CAPABILITY_PACKAGE).sortedBy { it.fullName }.mapNotNullTo(contracts, contractCollector::event)
        resolved(resolver, "CapabilityHandler", Names.CAPABILITY_PACKAGE).mapNotNullTo(handlers, handlerCollector::handler)
        resolved(resolver, "EventSource", Names.CAPABILITY_PACKAGE).mapNotNullTo(handlers, handlerCollector::source)
        return unresolved
    }

    /** Classes with the annotation [name]; those with unresolved types wait in [unresolved] for the next round. */
    private fun resolved(resolver: Resolver, name: String, packageName: String = Names.ANNOTATION_PACKAGE): List<KSClassDeclaration> {
        val (valid, deferred) = resolver.getSymbolsWithAnnotation("$packageName.$name").toList()
            .partition { it.validate(apiFeatures = apiFeatures) }
        unresolved = (unresolved + deferred).distinct()
        return valid.filterIsInstance<KSClassDeclaration>()
    }

    /** KSP calls this only when no round reported an error. */
    override fun finish() {
        val module = module ?: return
        val sorted = features.sortedBy { it.model.id }
        val order = QueryRules.order(queries.map { it.model })
        val conflicts = ContractRules.conflicts(contracts.map { it.model })
        val rivals = handlers.map { it.model }.groupBy({ it.id }, { it.className }).toSortedMap().filterValues { it.size > 1 }
        val problems = conflicts + rivals.map { (id, classes) -> "Contract $id has more than one handler or source: ${classes.sorted().joinToString(", ")}" }
        problems.forEach { logger.error(it) }
        if (reportErrors(sorted) or reportQueryErrors(order) or problems.isNotEmpty()) return
        val contracts = contracts.map { it.model }.sortedBy { it.id }
        val handlers = handlers.map { it.model }.sortedBy { it.id }
        val models = sorted.map { it.model }
        val files = (sorted.map { it.file } + queries.map { it.file } + this.contracts.map { it.file } + this.handlers.map { it.file } + this.models.files).filterNotNull().distinct().toTypedArray()
        val local = AggregateOutput.local(module, models, order.sorted, contracts, handlers)
        val indexes = libraries.orEmpty() + if (local.isEmpty) emptyList() else listOf(local)
        if (aggregate) {
            val problems = AggregateOutput.duplicateIds(indexes).ifEmpty { AggregateOutput.sharedStrings(indexes) } +
                AggregateOutput.unknownQueries(indexes) +
                listOfNotNull(AggregateOutput.contractCycle(indexes)?.let { "Capability dependency cycle: ${it.joinToString(" -> ")}" })
            problems.forEach { logger.error(it) }
            if (problems.isNotEmpty()) return
            AggregateOutput.unusedQueries(indexes).forEach { logger.warn("Query $it is not used by any feature or query") }
            AggregateOutput.unhandledContracts(indexes).forEach { logger.warn("Contract $it has no handler or source") }
        }

        val dependencies = Dependencies(aggregating = true, *files)
        if (models.isNotEmpty()) {
            write(dependencies, Names.modulePackage(module), ModuleOutput.REGISTRY, ModuleOutput.registry(module, models))
        }
        if (order.sorted.isNotEmpty()) {
            write(dependencies, Names.modulePackage(module), ModuleOutput.QUERY_REGISTRY, ModuleOutput.queryRegistry(module, order.sorted))
        }
        if (this.models.models.isNotEmpty()) {
            write(dependencies, Names.modulePackage(module), ContractOutput.CODECS, ContractOutput.codecs(module, this.models.models))
        }
        if (contracts.isNotEmpty()) {
            write(dependencies, Names.modulePackage(module), ContractOutput.REGISTRY, ContractOutput.registry(module, contracts))
        }
        if (handlers.isNotEmpty()) {
            write(dependencies, Names.modulePackage(module), HandlerOutput.REGISTRY, HandlerOutput.registry(module, handlers))
        }
        if (aggregate) {
            write(dependencies, Names.modulePackage(module), AggregateOutput.CATALOG, AggregateOutput.catalog(module, indexes))
            write(dependencies, "", "required-strings", AggregateOutput.requiredStrings(indexes, categories), "txt")
            write(dependencies, "", "catalog", AggregateOutput.catalogJson(indexes), "json")
        } else if (!local.isEmpty) {
            write(dependencies, Names.INDEX_PACKAGE, Names.indexName(module), ModuleOutput.index(local))
        }
    }

    /** The indexes of every dependency, from the classpath. */
    @OptIn(KspExperimental::class)
    private fun readIndexes(resolver: Resolver): List<IndexModel> =
        resolver.getDeclarationsFromPackage(Names.INDEX_PACKAGE).filterIsInstance<KSClassDeclaration>().mapNotNull { type ->
            val annotation = type.annotations.firstOrNull { it.shortName.asString() == "GeneratedIndex" } ?: return@mapNotNull null
            val values = annotation.arguments.associate { it.name?.asString() to it.value }
            fun strings(name: String) = (values[name] as List<*>?).orEmpty().map { it as String }
            IndexModel(values["module"] as String, values["registry"] as String, strings("features"), strings("strings"), strings("catalog"),
                values["queryRegistry"] as String, strings("queries"), strings("uses"), values["contractRegistry"] as String? ?: "", strings("capabilities"), strings("events"),
                values["handlerRegistry"] as String? ?: "", strings("handlers"), strings("sources"))
        }.toList()

    private fun readCategories(resolver: Resolver): List<String> {
        val type = checkNotNull(resolver.getClassDeclarationByName("${Names.ANNOTATION_PACKAGE}.Category")) { "Category is not on the classpath" }
        return type.declarations.filterIsInstance<KSClassDeclaration>()
            .filter { it.classKind == ClassKind.ENUM_ENTRY }.map { it.simpleName.asString() }.toList()
    }

    private fun reportErrors(sorted: List<CollectedFeature>): Boolean {
        unresolved.forEach { logger.error("Annotated declaration has unresolved types: $it", it) }
        val duplicates = sorted.groupBy { it.model.id }.filterValues { it.size > 1 }
        duplicates.forEach { (id, same) ->
            logger.error("Duplicate feature id \"$id\": ${same.map { it.model.className }.sorted().joinToString(", ")}")
        }
        // Equal ids share every key; report only their cause.
        val shared = if (duplicates.isEmpty()) FeatureRules.sharedStrings(sorted.map { it.model }) else emptyList()
        shared.forEach { logger.error(it) }
        return unresolved.isNotEmpty() || duplicates.isNotEmpty() || shared.isNotEmpty()
    }

    private fun reportQueryErrors(order: QueryRules.Order): Boolean {
        val duplicates = queries.groupBy { it.model.id }.filterValues { it.size > 1 }
        for ((id, same) in duplicates) logger.error("Duplicate query id \"$id\": ${same.map { it.model.className }.sorted().joinToString(", ")}")
        if (duplicates.isNotEmpty()) return true
        order.cycle?.let { logger.error("Query dependency cycle: ${it.joinToString(" -> ")}") }
        val local = queries.mapTo(HashSet()) { it.model.id }
        val foreign = queries.flatMap { q -> q.model.dependsOn.filter { it !in local }.map { q.model.id to it } }
        for ((id, upstream) in foreign) logger.error("Query $id depends on $upstream, which another module declares")
        return order.cycle != null || foreign.isNotEmpty()
    }

    private fun write(dependencies: Dependencies, packageName: String, name: String, text: String, extension: String = "kt") {
        codeGenerator.createNewFile(dependencies, packageName, name, extension).use { it.write(text.toByteArray(Charsets.UTF_8)) }
    }
}
