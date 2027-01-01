package me.dartcv.nuke.feature.other

import android.app.Activity
import android.widget.Button
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.after
import me.dartcv.nuke.query.defs.SystemQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires

/** Presses the button that allows a login on another device, as the user would. WeChat's own checks after it stay. */
@Feature(id = "other.approve_login", category = Category.OTHER, hotToggle = true)
@Requires(queries = [SystemQueries.LoginPage::class, SystemQueries.LoginButton::class])
object ApproveLogin : FeatureEntry {
    override fun FeatureScope.install() {
        val button = queries.field(SystemQueries.LoginButton)
        after(SystemQueries.LoginPage) {
            val page = receiver as Activity
            val intent = page.intent
            val plain = isPlain(
                type = intent.getIntExtra("intent.key.type", 0),
                url = intent.getStringExtra("intent.key.login.url"),
                warning = intent.getStringExtra("intent.key.spam.url"),
                agreement = intent.getBooleanExtra("intent.key.need.show.privacy.agreement", false),
            )
            if (!plain) return@after
            // The page has no window yet, and pressing the button opens a dialog.
            post {
                val allow = button.get(page) as? Button
                if (!page.isFinishing && allow != null && allow.isEnabled && allow.isShown) allow.performClick()
            }
        }
    }

    /** Other types say that the login is over. One that WeChat warns of, or that has terms to agree to, is left to the user. */
    internal fun isPlain(type: Int, url: String?, warning: String?, agreement: Boolean): Boolean =
        type == 0 && !url.isNullOrEmpty() && warning.isNullOrEmpty() && !agreement
}
