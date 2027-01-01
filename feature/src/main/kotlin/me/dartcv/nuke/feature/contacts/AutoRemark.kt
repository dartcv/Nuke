package me.dartcv.nuke.feature.contacts

import android.app.Activity
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.before
import me.dartcv.nuke.feature.api.stringOption
import me.dartcv.nuke.query.defs.ContactQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires

/**
 * Fills in the user's name for somebody on the page that asks them to be a friend or accepts them, where the user can still change it.
 * The page takes such a name from its Intent when WeChat has one already.
 */
@Feature(id = "contacts.auto_remark", category = Category.CONTACTS, hotToggle = true)
@Requires(queries = [ContactQueries.RequestPage::class, ContactQueries.NewRequestPage::class])
object AutoRemark : FeatureEntry {
    val format = stringOption("{name} {date}", 100)
    val dateFormat = stringOption("yyyy-MM-dd", 50)

    private const val REMARK = "Contact_RemarkName"

    override fun FeatureScope.install() {
        before(ContactQueries.RequestPage, ContactQueries.NewRequestPage) {
            val intent = (receiver as Activity).intent
            if (!intent.getBooleanExtra("sayhi_with_sns_perm_add_remark", false) || !intent.getStringExtra(REMARK).isNullOrBlank()) return@before
            val name = intent.getStringExtra("Contact_Nick").orEmpty()
            remarkOf(config[format], name, System.currentTimeMillis(), config[dateFormat])?.let { intent.putExtra(REMARK, it) }
        }
    }
}
