package me.dartcv.nuke.assembly

import me.dartcv.nuke.host.service.Account
import me.dartcv.nuke.runtime.log.Log

/** The current account for the settings page. */
internal object AccountCard {
    /** The page draws it with 46 dp; no screen has more than 4 px to one of them. */
    private const val SIZE = 184

    /** Any further address leads to the same picture. */
    private const val ATTEMPTS = 3

    /** Off the main thread, for the avatar. */
    fun read(account: () -> Account?): Map<String, Any?> {
        val current = account() ?: return mapOf("uid" to null, "nick" to null, "avatar" to null)
        val avatar = current.avatarUrls.take(ATTEMPTS).firstNotNullOfOrNull { RemotePicture.load(it, SIZE) }
        if (avatar == null) Log.i("own_avatar_missing urls=${current.avatarUrls.size}")
        return mapOf("uid" to current.uid, "nick" to current.nickname, "avatar" to avatar)
    }
}
