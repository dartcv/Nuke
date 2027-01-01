package me.dartcv.nuke.runtime.diagnostics

/** What kind of thing a [LockReason] is about; the page shows it with the string lock_<kind>. */
enum class LockKind { QUERY, CAPABILITY, EVENT, FAILURE }

/** One step from a locked subject to the root of the problem (docs/11 section 2); [detail] is technical English. */
data class LockReason(val kind: LockKind, val subjectId: String, val detail: String?)
