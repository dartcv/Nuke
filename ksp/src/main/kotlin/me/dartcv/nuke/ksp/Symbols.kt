package me.dartcv.nuke.ksp

import com.google.devtools.ksp.getAllSuperTypes
import com.google.devtools.ksp.isPrivate
import com.google.devtools.ksp.isProtected
import com.google.devtools.ksp.symbol.ClassKind
import com.google.devtools.ksp.symbol.KSAnnotated
import com.google.devtools.ksp.symbol.KSClassDeclaration
import com.google.devtools.ksp.symbol.KSDeclaration
import com.google.devtools.ksp.symbol.KSType
import com.google.devtools.ksp.symbol.KSTypeAlias
import me.dartcv.nuke.ksp.model.Names
import me.dartcv.nuke.ksp.model.Needs

/** The arguments of this symbol's annotation [name] by parameter, defaults included; null when it is not annotated. */
internal fun KSAnnotated.arguments(name: String, packageName: String = Names.ANNOTATION_PACKAGE): Map<String?, Any?>? = annotations
    .firstOrNull { it.shortName.asString() == name && it.annotationType.resolve().declaration.qualifiedName?.asString() == "$packageName.$name" }
    ?.let { a -> (a.defaultArguments + a.arguments).associate { it.name?.asString() to it.value } }

internal fun KSDeclaration.isHidden(): Boolean = isPrivate() || isProtected()

internal val KSDeclaration.fullName: String get() = qualifiedName?.asString() ?: simpleName.asString()

internal fun KSClassDeclaration.isQuery(): Boolean =
    classKind == ClassKind.OBJECT && getAllSuperTypes().any { it.declaration.qualifiedName?.asString() == "${Names.QUERY_PACKAGE}.Query" }

/** The id of a query object, which its group determines; null when it is not a query in a group. */
internal fun KSClassDeclaration.queryId(): String? {
    val group = parentDeclaration?.arguments("QueryGroup")?.get("name") as? String
    return if (group != null && isQuery()) "$group.${simpleName.asString()}" else null
}

/** The ids of the queries that the class array [value] of an annotation names; each wrong one is reported. */
internal fun queryIds(value: Any?, owner: String, fail: (String) -> Unit): List<String> = (value as? List<*>).orEmpty().mapNotNull { item ->
    val type = (item as? KSType)?.declaration as? KSClassDeclaration
    val id = type?.queryId()
    if (id == null) {
        val name = type?.fullName ?: item.toString()
        fail("$owner: $name is not ${if (type?.isQuery() == true) "in a @QueryGroup object" else "a query object"}")
    }
    id
}.distinct()

/** KSP hands enum arguments over as the entry's declaration or, in older versions, as its type. */
internal fun enumName(value: Any?): String = when (value) {
    is KSType -> value.declaration.simpleName.asString()
    is KSDeclaration -> value.simpleName.asString()
    else -> error("Unexpected enum argument: $value")
}

internal fun expandAliases(type: KSType): KSType =
    generateSequence(type) { (it.declaration as? KSTypeAlias)?.type?.resolve() }.last()

/** A capability or event as named by a class reference; [types] are the arguments of its interface. */
internal class ContractRef(val id: String, val className: String, val audience: String?, val types: List<KSType?>)

/** The contract that the class reference [value] names; [kind] is Capability or Event. Null when it names something else. */
internal fun contractOf(value: Any?, kind: String): ContractRef? {
    val type = (value as? KSType)?.declaration as? KSClassDeclaration ?: return null
    val arguments = type.arguments("${kind}Spec", Names.CAPABILITY_PACKAGE) ?: return null
    val base = type.getAllSuperTypes().firstOrNull { it.declaration.qualifiedName?.asString() == "${Names.CAPABILITY_PACKAGE}.$kind" } ?: return null
    return ContractRef(arguments["id"] as String, type.fullName, arguments["audience"]?.let(::enumName), base.arguments.map { it.type?.resolve() })
}

/** What @Requires and @Optional on [type] name; each wrong entry is reported. */
internal fun needsOf(type: KSClassDeclaration, fail: (String) -> Unit): Needs {
    val name = type.fullName
    fun contracts(arguments: Map<String?, Any?>?): List<ContractRef> = listOf("capabilities" to "Capability", "events" to "Event").flatMap { (field, kind) ->
        (arguments?.get(field) as? List<*>).orEmpty().mapNotNull { item ->
            contractOf(item, kind).also { if (it == null) fail("$name: ${(item as? KSType)?.declaration?.fullName} is not a @${kind}Spec object") }
        }
    }
    val requires = type.arguments("Requires")
    val optional = type.arguments("Optional")
    val all = listOf(contracts(requires), contracts(optional))
    // Management endpoints are for the settings page and for tokens with the admin scope.
    if (type.arguments("Feature") != null) all.flatten().filter { it.audience != null && it.audience != "PUBLIC" }.forEach { fail("$name: ${it.className} is not for features") }
    val result = Needs(
        queryIds(requires?.get("queries"), name, fail), queryIds(optional?.get("queries"), name, fail),
        all[0].map { it.id }.distinct(), all[1].map { it.id }.distinct(),
    )
    for (id in result.requires.intersect(result.optional.toSet()) + result.requiredContracts.intersect(result.optionalContracts.toSet())) {
        fail("$name lists $id as both required and optional")
    }
    return result
}
