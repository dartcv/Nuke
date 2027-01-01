package me.dartcv.nuke.feature.contacts

import android.view.View
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.before
import me.dartcv.nuke.feature.common.instanceFields
import me.dartcv.nuke.query.defs.ProfileQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires
import java.lang.ref.WeakReference
import java.lang.reflect.Modifier

/** The fields for the user's name, signature, status and names in groups take longer texts. What WeChat's servers say to them is theirs. */
@Feature(id = "contacts.no_profile_limits", category = Category.CONTACTS, hotToggle = true)
@Requires(
    queries = [
        ProfileQueries.SignaturePage::class, ProfileQueries.NamePage::class, ProfileQueries.GroupNamePage::class,
        ProfileQueries.Limit::class, ProfileQueries.StatusTyped::class, ProfileQueries.StatusPage::class,
    ],
)
object NoProfileLimits : FeatureEntry {
    /** In WeChat's count, where a Chinese character is two. */
    internal const val MOST = 2_000

    override fun FeatureScope.install() {
        val pages = listOf(ProfileQueries.SignaturePage, ProfileQueries.NamePage, ProfileQueries.GroupNamePage).map(queries::clazz)
        val limits = queries.method(ProfileQueries.Limit).declaringClass
        val edited = limits.instanceFields { it == WeakReference::class.java }.single()
        val numbers = limits.instanceFields { it == Int::class.javaPrimitiveType }
        // It limits what is typed, and checks it again when the user saves.
        before(ProfileQueries.Limit) {
            val field = (edited.get(receiver) as WeakReference<*>?)?.get() as? View ?: return@before
            if (pages.any(field::isOn)) numbers.maxBy { it.getInt(receiver) }.setInt(receiver, MOST)
        }

        val statusPage = queries.clazz(ProfileQueries.StatusPage)
        val page = queries.method(ProfileQueries.StatusTyped).declaringClass.instanceFields { it == statusPage }.single()
        val most = statusPage.instanceFields { it == Int::class.javaPrimitiveType }.single { Modifier.isFinal(it.modifiers) }
        before(ProfileQueries.StatusTyped) { most.setInt(page.get(receiver), MOST) }
    }
}
