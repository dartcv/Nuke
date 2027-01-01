package me.dartcv.nuke.ksp.model

/** Ids named in @Requires and @Optional; contracts are capabilities, then events. */
data class Needs(
    val requires: List<String> = emptyList(),
    val optional: List<String> = emptyList(),
    val requiredContracts: List<String> = emptyList(),
    val optionalContracts: List<String> = emptyList(),
) {
    /** Entries for GeneratedIndex.uses, where contract ids start with '@' to tell them from features and queries. */
    fun uses(user: String): List<String> =
        requires.map { "$user>$it" } + requiredContracts.map { "$user>@$it" } + optional.map { "$user?$it" } + optionalContracts.map { "$user?@$it" }
}

/** The class behind a contract; [arguments] are the expressions its constructor is called with, given `it: HandlerServices`. */
data class HandlerModel(
    val id: String,
    val className: String,
    val isSource: Boolean,
    /** A HandlerThread; empty for an event source. */
    val thread: String,
    val stage: String,
    val needs: Needs,
    val arguments: List<String>,
)
