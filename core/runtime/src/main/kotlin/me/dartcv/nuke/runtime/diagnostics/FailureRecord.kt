package me.dartcv.nuke.runtime.diagnostics

import me.dartcv.nuke.runtime.loader.LoaderKind

enum class OwnerType { FEATURE, CAPABILITY, EVENT, QUERY, SYSTEM }

/** docs/11 section 3, plus INTERCEPT_CALLBACK (intercept Hooks) and STARTUP (startup phase listeners). */
enum class FailurePhase {
    QUERY, QUERY_RESOLVE, BOOTSTRAP, INSTALL, UNINSTALL, BEFORE_CALLBACK, AFTER_CALLBACK,
    REPLACE_CALLBACK, INTERCEPT_CALLBACK, HANDLER_LINKAGE, HANDLER_INTERNAL, EVENT_DELIVERY, STARTUP,
    ;

    /** Whether a feature with such a record stays off until the record is cleared (docs/11 section 3). */
    val locks: Boolean get() = this != UNINSTALL && this != EVENT_DELIVERY
}

data class FailureRecord(
    val ownerType: OwnerType,
    val ownerId: String,
    val phase: FailurePhase,
    val errorClass: String,
    val message: String?,
    val stackTrace: String,
    val timestamp: Long,
    val hostVersion: String,
    val hostIdentity: String,
    val loader: LoaderKind,
    val moduleBuild: String,
    val process: String,
)

/** The per-process facts every record carries. */
data class FailureContext(
    val hostVersion: String,
    val hostIdentity: String,
    val loader: LoaderKind,
    val moduleBuild: String,
    val process: String,
)
