package me.dartcv.nuke.ksp

/** Source stand-ins for :feature:api, an Android library the JVM fixtures cannot put on their classpath. */
object Fixtures {
    val FEATURE_API: Pair<String, String> = "FeatureApi.kt" to """
        package me.dartcv.nuke.feature.api

        interface FeatureEntry { fun FeatureScope.install() }
        interface FeatureScope
        sealed class Option<T>(val default: T)
        class BoolOption(default: Boolean) : Option<Boolean>(default)
        class IntOption(default: Int, val range: IntRange) : Option<Int>(default)
        class StringOption(default: String, val maxLength: Int) : Option<String>(default)
        class EnumOption<E : Enum<E>>(default: E, val values: List<E>) : Option<E>(default)
        class EnumSetOption<E : Enum<E>>(default: Set<E>, val values: List<E>) : Option<Set<E>>(default)
        class StringListOption(val maxItems: Int) : Option<List<String>>(emptyList())
        class PeerListOption(val groups: Boolean, val maxItems: Int) : Option<List<String>>(emptyList())
        class ActionOption : Option<Unit>(Unit)
        fun actionOption(): ActionOption = ActionOption()
        fun boolOption(default: Boolean = false): BoolOption = BoolOption(default)
        fun intOption(default: Int, range: IntRange): IntOption = IntOption(default, range)
        fun stringOption(default: String = "", maxLength: Int = 200): StringOption = StringOption(default, maxLength)
        inline fun <reified E : Enum<E>> enumOption(default: E): EnumOption<E> = EnumOption(default, enumValues<E>().toList())
        inline fun <reified E : Enum<E>> enumSetOption(vararg default: E): EnumSetOption<E> = EnumSetOption(default.toSet(), enumValues<E>().toList())
        fun stringListOption(maxItems: Int = 100): StringListOption = StringListOption(maxItems)
    """.trimIndent()

    /** The same for :query. */
    val QUERY_API: Pair<String, String> = "QueryApi.kt" to """
        package me.dartcv.nuke.query

        interface QueryResults
        sealed class Query(val version: Int)
        abstract class ClassQuery(version: Int, val find: () -> Unit) : Query(version)
        abstract class MethodQuery(version: Int, val find: () -> Unit) : Query(version)
        abstract class HostMethod(val className: String, val signature: String) : Query(1)
    """.trimIndent()
}
