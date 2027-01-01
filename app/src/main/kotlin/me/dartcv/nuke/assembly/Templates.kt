package me.dartcv.nuke.assembly

import me.dartcv.nuke.capability.Audience
import me.dartcv.nuke.host.storage.ConfigStore
import me.dartcv.nuke.runtime.config.FeatureSettings
import me.dartcv.nuke.runtime.config.ModuleConfig

/**
 * Sets of features that new users are offered. What is in them works without any option being set, shows nothing to other
 * people and sends nothing in the user's name.
 */
internal object Templates {
    /** Smallest first; the page has a text for each id and says nothing of templates while there are none. */
    val all: Map<String, List<String>> = emptyMap()

    /** Only switches on; what else the user has set stays. */
    private fun apply(config: ModuleConfig, chosen: List<String>): ModuleConfig =
        config.copy(features = config.features + chosen.associateWith { (config.features[it] ?: FeatureSettings()).copy(enabled = true) })

    /** [settle] waits until listeners of the config ran. */
    fun endpoints(config: ConfigStore, templates: Map<String, List<String>> = all, settle: () -> Unit): Map<String, Endpoint> = mapOf(
        "module.templates.get" to Endpoint(false, Audience.UI_ONLY, "", "{}") {
            mapOf("templates" to templates.map { (id, features) -> mapOf("id" to id, "features" to features) })
        },
        "module.templates.apply" to Endpoint(true, Audience.UI_ONLY, "", "{}") { input ->
            val id = input.required<String>("id")
            val chosen = requireNotNull(templates[id]) { "id must be one of ${templates.keys}" }
            config.update { apply(it, chosen) }
            settle()
            emptyMap()
        },
    )
}
