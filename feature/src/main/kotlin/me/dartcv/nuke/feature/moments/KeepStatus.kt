package me.dartcv.nuke.feature.moments

import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.before
import me.dartcv.nuke.feature.common.instanceFields
import me.dartcv.nuke.host.reflect.WireFields
import me.dartcv.nuke.query.defs.MomentsQueries
import me.dartcv.nuke.query.defs.StatusQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires

/** The status of a friend stays on this phone when the friend deletes it, until its time is up as with any other. */
@Feature(id = "moments.keep_status", category = Category.MOMENTS, hotToggle = true)
@Requires(queries = [StatusQueries.ApplyNotice::class, StatusQueries.ApplyParsedNotice::class, MomentsQueries.OwnId::class])
object KeepStatus : FeatureEntry {
    private const val NOTICE = ".sysmsg.modtextstatus"
    private const val DELETE = "StatusXmlDelete"

    /** In the message of [StatusQueries.ApplyParsedNotice], and in the status there. */
    private const val STATUS = 5
    private const val USER = 2

    override fun FeatureScope.install() {
        // The user's own comes here as well when it was deleted on another device.
        before(StatusQueries.ApplyNotice) {
            val texts = args[0] as Map<*, *>
            fun has(name: String) = !(texts["$NOTICE.$name"] as String?).isNullOrEmpty()
            val user = texts["$NOTICE.UserName"] as String? ?: return@before
            if (!(has("TextStatusID") && has("TextStatusExtInfo")) && !isOwn(user)) returnEarly(null)
        }

        val notice = queries.method(StatusQueries.ApplyParsedNotice).parameterTypes.single()
        val action = notice.instanceFields { it.isEnum }.single()
        val status = WireFields(notice).bytes(STATUS)
        val user = WireFields(status.type).bytes(USER)
        before(StatusQueries.ApplyParsedNotice) {
            val told = args[0] ?: return@before
            if ((action.get(told) as Enum<*>?)?.name != DELETE) return@before
            // Without a user there is nothing that WeChat could delete by.
            val whose = status.get(told)?.let(user::get) as String? ?: return@before
            if (!isOwn(whose)) returnEarly(null)
        }
    }
}
