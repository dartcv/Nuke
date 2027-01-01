package me.dartcv.nuke.capability.impl

import me.dartcv.nuke.capability.client.ErrorCode
import me.dartcv.nuke.capability.model.Conversations
import me.dartcv.nuke.capability.model.Peer
import me.dartcv.nuke.capability.spi.Reply

internal fun Reply<*>.notReady() = err(ErrorCode.NOT_READY, "Nobody is logged in or WeChat is still starting", retryable = true)

/** Whether the id is one of that type; a caller may have made it up. */
internal val Peer.isValid: Boolean get() = Conversations.peerOf(id) == this

internal fun Reply<*>.invalidPeer() =
    err(ErrorCode.INVALID_ARGUMENT, "The peer is no friend or group of that type; take it from the list of friends or groups")

/** The part of a list that the caller asked for. */
internal fun <T> List<T>.page(offset: Int, limit: Int): List<T> = drop(offset).take(limit)
