package me.dartcv.nuke.ksp

import com.google.devtools.ksp.processing.KSPLogger
import com.google.devtools.ksp.symbol.ClassKind
import com.google.devtools.ksp.symbol.KSClassDeclaration
import com.google.devtools.ksp.symbol.KSDeclaration
import com.google.devtools.ksp.symbol.KSFile
import me.dartcv.nuke.ksp.model.QueryModel
import me.dartcv.nuke.ksp.model.QueryRules

class CollectedQuery(val model: QueryModel, val file: KSFile?)

/** Reads the queries of one @QueryGroup object; every broken rule is reported on the symbol that breaks it. */
class QueryCollector(private val logger: KSPLogger) {
    fun collect(group: KSClassDeclaration): List<CollectedQuery> {
        val name = group.arguments("QueryGroup")?.get("name") as String
        // A hidden outer class hides the queries from generated code as well.
        if (group.classKind != ClassKind.OBJECT || generateSequence<KSDeclaration>(group) { it.parentDeclaration }.any { it.isHidden() }) {
            logger.error("@QueryGroup ${group.fullName} must be an object that is not private", group)
            return emptyList()
        }
        if (!QueryRules.isValidGroup(name)) {
            logger.error("@QueryGroup name \"$name\" must be lower snake case", group)
            return emptyList()
        }
        return group.declarations.filterIsInstance<KSClassDeclaration>().filter { it.classKind == ClassKind.OBJECT }
            .mapNotNull(::query).toList()
    }

    private fun query(type: KSClassDeclaration): CollectedQuery? {
        val name = type.fullName
        var valid = true
        fun fail(message: String) {
            valid = false
            logger.error(message, type)
        }
        val id = type.queryId()
        if (id == null) {
            fail("$name is not a query; a @QueryGroup may hold no other objects")
            return null
        }
        if (type.isHidden()) fail("Query $name must not be private")
        if (!QueryRules.isValidName(type.simpleName.asString())) fail("Query $name must be named in upper camel case")
        val dependsOn = queryIds(type.arguments("DependsOn")?.get("queries"), name, ::fail)
        return if (valid) CollectedQuery(QueryModel(id, name, dependsOn), type.containingFile) else null
    }
}
