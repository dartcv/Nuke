package me.dartcv.nuke.host.service

import me.dartcv.nuke.i18n.R
import me.dartcv.nuke.i18n.Strings

/** What takes the place of a message that the user recalls. WeChat has the same, but under a name that changes with each version. */
fun recallNote(): String = Strings.get(R.string.note_own_recalled)
