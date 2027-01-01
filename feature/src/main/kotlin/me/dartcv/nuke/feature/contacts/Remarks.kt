package me.dartcv.nuke.feature.contacts

import me.dartcv.nuke.feature.common.dateText

/** WeChat's own limit for the user's name for somebody. */
private const val MAX_REMARK = 50

/** What [format] makes of somebody's [nickname] and the day [now], written as [dateFormat]; null for nothing. */
internal fun remarkOf(format: String, nickname: String, now: Long, dateFormat: String = ""): String? =
    format.replace("{date}", dateText(now, dateFormat, "yyyy-MM-dd")).replace("{name}", nickname).trim().take(MAX_REMARK).ifEmpty { null }
