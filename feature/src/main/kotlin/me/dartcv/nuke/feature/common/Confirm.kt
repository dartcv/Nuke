package me.dartcv.nuke.feature.common

import me.dartcv.nuke.feature.api.DialogButton
import me.dartcv.nuke.feature.api.DialogContent
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.i18n.R
import me.dartcv.nuke.i18n.Strings

/** Main thread. Asks before [action]; there is no way back once the user agrees, so [text] says what happens. */
internal fun FeatureScope.confirm(title: String, text: String, action: () -> Unit) {
    ui.dialog {
        DialogContent(
            title = title,
            text = text,
            buttons = listOf(DialogButton(Strings.get(R.string.web_cancel)), DialogButton(Strings.get(R.string.web_confirm), isMain = true) { action() }),
        )
    }
}
