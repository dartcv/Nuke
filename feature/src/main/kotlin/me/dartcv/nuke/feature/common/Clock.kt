package me.dartcv.nuke.feature.common

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** The time [ms] since the epoch in the user's time zone, written as [format], or as [fallback] when that is no format. */
internal fun dateText(ms: Long, format: String = "", fallback: String = "yyyy-MM-dd HH:mm:ss"): String = try {
    SimpleDateFormat(format.ifBlank { fallback }, Locale.getDefault())
} catch (_: IllegalArgumentException) {
    SimpleDateFormat(fallback, Locale.getDefault())
}.format(Date(ms))
