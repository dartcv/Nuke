package me.dartcv.nuke.feature.chat

import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.after
import me.dartcv.nuke.feature.api.before
import me.dartcv.nuke.query.defs.ChatInputQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires
import java.lang.reflect.Field
import java.lang.reflect.Modifier

/** Shows all tools behind the plus button, also those that WeChat leaves out in some chats. */
@Feature(id = "chat.all_tools", category = Category.CHAT, hotToggle = true)
@Requires(queries = [ChatInputQueries.ListTools::class, ChatInputQueries.ToolSwitches::class])
object AllTools : FeatureEntry {
    override fun FeatureScope.install() {
        val switches = queries.field(ChatInputQueries.ToolSwitches)
        val ons = switches.type.declaredFields.mapNotNull { field -> booleanOf(field.type)?.let { field.apply { isAccessible = true } to it } }
        val turned = ArrayList<Pair<Field, Any>>()
        before(ChatInputQueries.ListTools) {
            val all = checkNotNull(switches.get(receiver))
            for ((field, on) in ons) {
                val switch = field.get(all) ?: continue
                if (!on.getBoolean(switch)) {
                    on.setBoolean(switch, true)
                    turned += on to switch
                }
            }
        }
        // WeChat's own answer stays what it was, for everything else that asks and for the time after this.
        after(ChatInputQueries.ListTools) {
            for ((on, switch) in turned) on.setBoolean(switch, false)
            turned.clear()
        }
    }

    /** The one field of a switch; null when [type] is something else. */
    private fun booleanOf(type: Class<*>): Field? = type.takeUnless { it.isPrimitive || it.name.startsWith("java.") }
        ?.declaredFields?.filterNot { Modifier.isStatic(it.modifiers) }?.singleOrNull()
        ?.takeIf { it.type == Boolean::class.javaPrimitiveType }?.apply { isAccessible = true }
}
