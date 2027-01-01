package me.dartcv.nuke.feature.channels

import android.app.Activity
import android.content.Context
import android.content.Intent
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.after
import me.dartcv.nuke.feature.api.before
import me.dartcv.nuke.feature.api.boolOption
import me.dartcv.nuke.feature.common.instanceFields
import me.dartcv.nuke.host.reflect.Members
import me.dartcv.nuke.i18n.R
import me.dartcv.nuke.i18n.Strings
import me.dartcv.nuke.query.defs.ChannelsQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires
import me.dartcv.nuke.runtime.hook.Outcome
import me.dartcv.nuke.runtime.hook.arg

/**
 * Opens the box of official accounts as a plain list of them, the latest first, instead of the feed of articles. WeChat has kept
 * such a list for the accounts that offer a service; it takes the name of the box whose accounts it shows.
 */
@Feature(id = "channels.old_account_list", category = Category.CHANNELS, hotToggle = true)
@Requires(queries = [ChannelsQueries.OpenAccounts::class, ChannelsQueries.AccountList::class, ChannelsQueries.UnreadMark::class])
object OldAccountList : FeatureEntry {
    val hideUnread = boolOption()

    private const val BOX = "officialaccounts"
    private const val SERVICE_BOX = "service_officialaccounts"
    private const val OURS = "nuke_accounts"

    override fun FeatureScope.install() {
        val page = queries.method(ChannelsQueries.AccountList).declaringClass
        before(*queries.methods(ChannelsQueries.OpenAccounts).toTypedArray()) {
            val context = arg<Context>(0)
            val title = Strings.get(R.string.accounts_title)
            context.startActivity(Intent(context, page).putExtra(OURS, true).putExtra("enterprise_biz_display_name", title))
            returnEarly(true)
        }
        before(ChannelsQueries.AccountList) {
            val activity = receiver as Activity
            if (activity.intent?.getBooleanExtra(OURS, false) == true) showBox(activity)
        }
        after(ChannelsQueries.UnreadMark) {
            if (config[hideUnread] && args[0]?.let { Members.fieldOrNull(it, "field_username") } == BOX) outcome = Outcome.Returned(0)
        }
    }

    internal fun showBox(page: Any) =
        page.javaClass.instanceFields { it == String::class.java }.single { it.get(page) == SERVICE_BOX }.set(page, BOX)
}
