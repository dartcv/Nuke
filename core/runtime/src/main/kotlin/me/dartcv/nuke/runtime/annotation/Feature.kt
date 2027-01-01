package me.dartcv.nuke.runtime.annotation

/**
 * Declares a feature (docs/07 section 2). The KSP processor turns each one into a FeatureDescriptor and derives its
 * string keys from [id]; [id] is "<domain>.<name>" in lower snake case and never changes once released.
 */
@Target(AnnotationTarget.CLASS)
@Retention(AnnotationRetention.BINARY)
annotation class Feature(
    val id: String,
    val category: Category,
    val stage: Stage = Stage.EARLY,
    val process: Array<ProcessKind> = [ProcessKind.MAIN],
    val hotToggle: Boolean = false,
    /** On until the user switches it off. */
    val defaultEnabled: Boolean = false,
)

/** Feature categories of docs/07 section 9; each has the string key category_<name in lower case>. */
enum class Category { CHAT, MESSAGE, MEDIA, HOME, CONTACTS, MOMENTS, PAYMENT, MINIAPP, CHANNELS, CALLS, LOOK, AUTOMATION, OTHER, SYSTEM }

/** When a feature installs (docs/07 section 3). */
enum class Stage { CRITICAL, EARLY, DEFERRED }

/** Host processes a feature runs in: the main one, those of mini programs, and all other child processes. */
enum class ProcessKind { MAIN, MINI_APP, OTHER }
