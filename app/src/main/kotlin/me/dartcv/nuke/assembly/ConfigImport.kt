package me.dartcv.nuke.assembly

import me.dartcv.nuke.feature.api.OptionKind
import me.dartcv.nuke.feature.api.runtime.FeatureManager
import me.dartcv.nuke.feature.api.runtime.OptionValues
import me.dartcv.nuke.host.storage.ConfigCodec
import me.dartcv.nuke.host.storage.ConfigFormatException
import me.dartcv.nuke.runtime.config.FeatureSettings
import me.dartcv.nuke.runtime.config.ModuleConfig

/** Export and import of config.json (docs/07 section 7). MCP settings, tokens included, secrets and the files of options never leave the device. */
internal class ConfigImport(private val features: FeatureManager) {
    /** The keys of the options that name a file or keep a secret, by feature. */
    private val local = features.descriptors.associate { d -> d.id to d.options.filter { it.kind == OptionKind.FILE || it.kind == OptionKind.SECRET }.map { it.key } }

    fun export(config: ModuleConfig): String = ConfigCodec.encode(
        ModuleConfig(config.generation, config.global.filterKeys { !isLocal(it) }, config.features.mapValues { (id, settings) -> settings.copy(options = settings.options - local[id].orEmpty()) }),
    )

    /** Decodes and checks all of [text]; throws IllegalArgumentException when any part of it is unusable. */
    fun parse(text: String): ModuleConfig {
        val config = try {
            ConfigCodec.decode(text)
        } catch (e: ConfigFormatException) {
            throw IllegalArgumentException(e.message, e)
        } catch (_: StackOverflowError) {
            throw IllegalArgumentException("Nested too deeply")
        }
        UiSettings.check(config.global)
        val known = features.descriptors.map { it.id }.toSet()
        for ((id, settings) in config.features) {
            // Features and options of another build are kept as they are.
            if (id !in known) continue
            for ((spec, option) in features.options(id)) {
                if (spec.key !in settings.options) continue
                try {
                    OptionValues.parse(option, settings.options[spec.key])
                } catch (e: IllegalArgumentException) {
                    throw IllegalArgumentException("$id.${spec.key}: ${e.message}", e)
                }
            }
        }
        return config
    }

    /** [imported] with the device-local settings of [current]. */
    fun merge(current: ModuleConfig, imported: ModuleConfig): ModuleConfig {
        val kept = local.mapValues { (id, keys) -> current.features[id]?.options.orEmpty().filterKeys { it in keys } }.filterValues { it.isNotEmpty() }
        val features = (imported.features.keys + kept.keys).associateWith { id ->
            val settings = imported.features[id] ?: FeatureSettings()
            settings.copy(options = settings.options - local[id].orEmpty() + kept[id].orEmpty())
        }
        return imported.copy(global = imported.global.filterKeys { !isLocal(it) } + current.global.filterKeys(::isLocal), features = features)
    }

    private fun isLocal(key: String) = key.startsWith("mcp.")
}
