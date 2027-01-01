package me.dartcv.nuke.query

/** docs/06 section 7. */
enum class QueryStatus { OK, NOT_FOUND, AMBIGUOUS, ERROR, DEPENDENCY_FAILED, RESOLVE_FAILED, PENDING }

/**
 * The outcome of one query: [result] holds descriptors when OK, [count] the number of matches when AMBIGUOUS, and
 * [cause] the failed upstream query for DEPENDENCY_FAILED or a technical message for ERROR and RESOLVE_FAILED.
 */
data class QueryEntry(
    val version: Int,
    val status: QueryStatus,
    val result: List<String> = emptyList(),
    val count: Int = 0,
    val cause: String? = null,
)
