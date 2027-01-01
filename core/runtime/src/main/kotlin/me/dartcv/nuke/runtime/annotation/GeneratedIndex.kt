package me.dartcv.nuke.runtime.annotation

/**
 * Marks the per-module index the KSP processor generates in me.dartcv.nuke.generated.index (docs/02 section 4).
 * The application module's processor reads these from its classpath to build the catalog; nothing reads them at run time.
 * A registry is empty when the module has no such declarations. [uses] lists dependencies as
 * "user>query" when the user needs the query and "user?query" when it is optional; the user is a feature, a query or,
 * written with a leading '@', a contract, which stands for its handler. Contracts are used under the same name.
 */
@Target(AnnotationTarget.CLASS)
@Retention(AnnotationRetention.BINARY)
annotation class GeneratedIndex(
    val module: String,
    val registry: String,
    val features: Array<String>,
    val strings: Array<String>,
    val catalog: Array<String>,
    val queryRegistry: String,
    val queries: Array<String>,
    val uses: Array<String>,
    val contractRegistry: String = "",
    val capabilities: Array<String> = [],
    val events: Array<String> = [],
    val handlerRegistry: String = "",
    val handlers: Array<String> = [],
    val sources: Array<String> = [],
)
