package me.dartcv.nuke.capability.client

import me.dartcv.nuke.runtime.diagnostics.LockReason

/** Error codes of docs/05 section 6; the page shows them with the strings error_<name>. */
enum class ErrorCode {
    UNAVAILABLE, NOT_READY, FORBIDDEN, INVALID_ARGUMENT, NOT_FOUND, RATE_LIMITED, TIMEOUT, CANCELLED, HOST_REJECTED, PROTOCOL_ERROR, INTERNAL,
}

data class CapError(
    val code: ErrorCode,
    /** Technical English, for developers and language models. */
    val message: String,
    val retryable: Boolean = false,
    val lockReasons: List<LockReason> = emptyList(),
    /** WeChat's own error code. */
    val hostCode: Int? = null,
)

sealed interface CapResult<out R> {
    data class Ok<R>(val value: R) : CapResult<R>
    data class Err(val error: CapError) : CapResult<Nothing>
}
