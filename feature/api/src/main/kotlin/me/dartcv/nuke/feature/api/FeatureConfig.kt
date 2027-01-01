package me.dartcv.nuke.feature.api

/** The options of one installed feature (docs/07 section 4). */
interface FeatureConfig {
    /** The current value of [option], which must belong to this feature; the default when nothing valid is stored. */
    operator fun <T> get(option: Option<T>): T

    /**
     * Any thread. Sets [option] to a valid value, as the user can on the page, when the user has asked for it elsewhere. It is in
     * force when [onChange] says so.
     */
    operator fun <T> set(option: Option<T>, value: T)

    /** Runs on the main thread after the module configuration changed, until the feature's scope closes. */
    fun onChange(action: () -> Unit)
}
