package me.dartcv.nuke.ksp.model

enum class ShapeKind { OBJECT, CLASS, OTHER }

/** The facts about a feature class that decide whether generated code can create it; [isHidden] means private or protected. */
data class Shape(
    val kind: ShapeKind,
    val isAbstract: Boolean,
    val isInner: Boolean,
    val isGeneric: Boolean,
    val isHidden: Boolean,
    val hasNoArgConstructor: Boolean,
    val implementsEntry: Boolean,
)

/** An option property; [kind] is an OptionKind name and [values] the enum value names for ENUM and ENUM_SET. */
data class OptionModel(val property: String, val key: String, val kind: String, val values: List<String>)

/** A feature as the processor collected it; [className] is the fully qualified name used in generated code. */
data class FeatureModel(
    val id: String,
    val className: String,
    val isObject: Boolean,
    val category: String,
    val stage: String,
    val processes: List<String>,
    val hotToggle: Boolean,
    val defaultEnabled: Boolean,
    val options: List<OptionModel>,
    val needs: Needs = Needs(),
)

object FeatureRules {
    /** The first rule [shape] breaks (docs/07 section 2), or null. */
    fun shapeError(shape: Shape): String? = when {
        shape.kind == ShapeKind.OTHER -> "must be an object or a class"
        shape.isHidden -> "must not be private or protected"
        shape.isAbstract -> "must not be abstract"
        shape.isInner -> "must not be inner"
        shape.isGeneric -> "must not be generic"
        shape.kind == ShapeKind.CLASS && !shape.hasNoArgConstructor -> "must have a no-argument constructor"
        !shape.implementsEntry -> "must implement FeatureEntry"
        else -> null
    }

    fun duplicateOptionKeys(options: List<OptionModel>): List<String> =
        options.groupBy { it.key }.filterValues { it.size > 1 }
            .map { (key, same) -> "option key \"$key\" is used by ${same.joinToString(", ") { it.property }}" }

    /** Every string key derived from [feature], in declaration order. */
    fun strings(feature: FeatureModel): List<String> = owners(feature).map { it.first }

    /** Keys derived by more than one feature, option or enum value: they would share one text (docs/03 section 4). */
    fun sharedStrings(features: List<FeatureModel>): List<String> =
        features.flatMap(::owners).groupBy({ it.first }, { it.second }).toSortedMap().filterValues { it.size > 1 }
            .map { (key, owners) -> "String key \"$key\" is derived by ${owners.joinToString(" and ")}" }

    /** Derived keys that Android cannot use as resource names, for example from a non-ASCII property name. */
    fun invalidStrings(feature: FeatureModel): List<String> = strings(feature).filterNot(KEY::matches)

    private val KEY = Regex("[a-z][a-z0-9_]*")

    private fun owners(feature: FeatureModel): List<Pair<String, String>> =
        Names.featureKeys(feature.id).map { it to "feature ${feature.id}" } + feature.options.flatMap { o ->
            val owner = "${feature.id}.${o.property}"
            val names = List(Names.optionKeys(feature.id, o.key, emptyList()).size) { "option $owner" } + o.values.map { "value $owner.$it" }
            Names.optionKeys(feature.id, o.key, o.values).zip(names)
        }
}
