package me.dartcv.nuke.ksp

import com.google.devtools.ksp.getAllSuperTypes
import com.google.devtools.ksp.getConstructors
import com.google.devtools.ksp.processing.KSPLogger
import com.google.devtools.ksp.symbol.ClassKind
import com.google.devtools.ksp.symbol.KSClassDeclaration
import com.google.devtools.ksp.symbol.KSDeclaration
import com.google.devtools.ksp.symbol.KSFile
import com.google.devtools.ksp.symbol.KSPropertyDeclaration
import com.google.devtools.ksp.symbol.KSType
import com.google.devtools.ksp.symbol.Modifier
import me.dartcv.nuke.ksp.model.FeatureModel
import me.dartcv.nuke.ksp.model.FeatureRules
import me.dartcv.nuke.ksp.model.Names
import me.dartcv.nuke.ksp.model.OptionModel
import me.dartcv.nuke.ksp.model.Shape
import me.dartcv.nuke.ksp.model.ShapeKind

class CollectedFeature(val model: FeatureModel, val file: KSFile?)

/** Reads one @Feature class into a model; every broken rule is reported on the symbol that breaks it. */
class FeatureCollector(private val logger: KSPLogger) {
    fun collect(type: KSClassDeclaration): CollectedFeature? {
        val name = type.qualifiedName?.asString() ?: type.simpleName.asString()
        val arguments = checkNotNull(type.arguments("Feature"))
        val id = arguments["id"] as String

        var valid = true
        fun fail(message: String, symbol: KSDeclaration = type) {
            valid = false
            logger.error(message, symbol)
        }

        if (!Names.isValidId(id)) fail("@Feature id \"$id\" must be <domain>.<name> in lower snake case")
        FeatureRules.shapeError(shapeOf(type))?.let { fail("@Feature $name $it") }
        // Only the class's own properties count: generated code reads them through the feature's type.
        val options = type.declarations.filterIsInstance<KSPropertyDeclaration>()
            .mapNotNull { optionOf(name, it, ::fail) }.toList()
        FeatureRules.duplicateOptionKeys(options).forEach { fail("$name $it") }
        val needs = needsOf(type, ::fail)
        if ((needs.requires + needs.requiredContracts).isNotEmpty() && id.startsWith("system.")) fail("$name is a system feature and never locked; use @Optional")
        if (!valid) return null

        val model = FeatureModel(
            id = id,
            className = name,
            isObject = type.classKind == ClassKind.OBJECT,
            category = enumName(arguments["category"]),
            stage = enumName(arguments["stage"]),
            processes = (arguments["process"] as List<*>).map(::enumName).distinct(),
            hotToggle = arguments["hotToggle"] as Boolean,
            defaultEnabled = arguments["defaultEnabled"] as Boolean,
            options = options,
            needs = needs,
        )
        FeatureRules.invalidStrings(model).forEach { fail("$name derives the invalid string key \"$it\"") }
        return if (valid) CollectedFeature(model, type.containingFile) else null
    }

    private fun shapeOf(type: KSClassDeclaration): Shape {
        val constructors = type.getConstructors().toList()
        return Shape(
            kind = when {
                type.isCompanionObject -> ShapeKind.OTHER
                type.classKind == ClassKind.OBJECT -> ShapeKind.OBJECT
                type.classKind == ClassKind.CLASS -> ShapeKind.CLASS
                else -> ShapeKind.OTHER
            },
            isAbstract = Modifier.ABSTRACT in type.modifiers || Modifier.SEALED in type.modifiers,
            isInner = Modifier.INNER in type.modifiers,
            isGeneric = type.typeParameters.isNotEmpty(),
            // A hidden outer class hides the feature from generated code as well.
            isHidden = generateSequence<KSDeclaration>(type) { it.parentDeclaration }.any { it.isHidden() },
            hasNoArgConstructor = constructors.isEmpty() || constructors.any { c -> !c.isHidden() && c.parameters.all { it.hasDefault } },
            implementsEntry = type.getAllSuperTypes().any { it.declaration.qualifiedName?.asString() == "${Names.API_PACKAGE}.FeatureEntry" },
        )
    }

    private fun optionOf(owner: String, property: KSPropertyDeclaration, fail: (String, KSDeclaration) -> Unit): OptionModel? {
        val type = expandAliases(property.type.resolve())
        val typeName = type.declaration.qualifiedName?.asString()
        val name = property.simpleName.asString()
        val kind = OPTION_KINDS[typeName]
        if (kind == null) {
            if (typeName == "${Names.API_PACKAGE}.Option") {
                fail("$owner.$name option must be declared as one of ${OPTION_KINDS.keys.joinToString { it.substringAfterLast('.') }}", property)
            }
            return null
        }
        if (property.isHidden()) fail("$owner.$name option must not be private or protected", property)
        if (property.isMutable) fail("$owner.$name option must be a val", property)
        if (property.type.resolve().isMarkedNullable || type.isMarkedNullable) fail("$owner.$name option must not be nullable", property)
        if (property.extensionReceiver != null) {
            fail("$owner.$name option must not be an extension property", property)
        } else if (!property.hasBackingField && !property.isDelegated()) {
            // A getter would return a new option on every read.
            fail("$owner.$name option must be stored, not computed by a getter", property)
        }
        val values = if (kind == "ENUM" || kind == "ENUM_SET") enumValues(type) else emptyList()
        if (values == null) fail("$owner.$name enum option needs a Kotlin enum type", property)
        return OptionModel(name, Names.optionKey(name), kind, values.orEmpty())
    }

    private fun enumValues(option: KSType): List<String>? {
        val enum = option.arguments.singleOrNull()?.type?.resolve()?.let(::expandAliases)?.declaration as? KSClassDeclaration
        if (enum?.classKind != ClassKind.ENUM_CLASS) return null
        return enum.declarations.filterIsInstance<KSClassDeclaration>()
            .filter { it.classKind == ClassKind.ENUM_ENTRY }.map { it.simpleName.asString() }.toList()
    }

    private companion object {
        val OPTION_KINDS: Map<String, String> = mapOf(
            "BoolOption" to "BOOL",
            "IntOption" to "INT",
            "StringOption" to "STRING",
            "SecretOption" to "SECRET",
            "EnumOption" to "ENUM",
            "EnumSetOption" to "ENUM_SET",
            "StringListOption" to "STRING_LIST",
            "PeerListOption" to "PEER_LIST",
            "PeerNumbersOption" to "PEER_NUMBERS",
            "PeerGroupsOption" to "PEER_GROUPS",
            "PeerPicturesOption" to "PEER_PICTURES",
            "TimeOption" to "TIME",
            "ColorOption" to "COLOR",
            "FileOption" to "FILE",
            "ActionOption" to "ACTION",
        ).mapKeys { "${Names.API_PACKAGE}.${it.key}" }
    }
}
