package me.dartcv.nuke.host.service

import me.dartcv.nuke.host.reflect.Members
import me.dartcv.nuke.runtime.log.Log
import java.lang.reflect.Method
import java.util.concurrent.atomic.AtomicReference

/** The logged-in account; [uid] is its wxid. [nickname] is null and [avatarUrls] are empty where WeChat has none; the small picture comes first. */
data class Account(val uid: String, val nickname: String?, val avatarUrls: List<String>)

/**
 * What WeChat knows about the account, for capability handlers, event sources and the module itself (docs/12 section 5). Each
 * call asks WeChat again, since the user may log out or switch accounts; callers must not keep what they get.
 */
interface HostServices {
    /** The account's wxid; null while nobody is logged in or WeChat is still starting. Any thread, and cheap. */
    fun uid(): String?

    /** The same account with its name and its pictures, whose addresses are in the database. Any thread. */
    fun account(): Account?
}

/**
 * The parts of WeChat that tell about the account. The static [isReady] says whether somebody is logged in and the storages are
 * open, the static [loginInfo] gives a map whose keys WeChat keeps for its login page.
 */
class AccountMembers(val isReady: Method, val loginInfo: Method, val database: HostDatabase)

/** [members] is asked at each call; it gives null until they have been found in WeChat's code. */
class WeChatHostServices(private val members: () -> AccountMembers?) : HostServices {
    private val login = Reading("account")
    private val pictures = Reading("avatar")

    override fun uid(): String? = loggedIn()?.uid

    override fun account(): Account? {
        val account = loggedIn() ?: return null
        // The name is worth having without the pictures.
        return account.copy(avatarUrls = pictures.attempt { members()?.let { avatarUrls(it.database, account.uid) } }.orEmpty())
    }

    /** The account without its pictures: WeChat has the rest in memory. */
    private fun loggedIn(): Account? = login.attempt {
        val members = members() ?: return@attempt null
        if (Members.invoke(members.isReady, null) != true) return@attempt null
        val info = Members.invoke(members.loginInfo, null) as Map<*, *>
        fun text(key: String) = (info[key] as? String)?.ifBlank { null }
        text("login_weixin_username")?.let { Account(it, text("last_login_nick_name"), emptyList()) }
    }

    /** The table img_flag calls the address of the small picture reserved2 and that of the big one reserved1. */
    private fun avatarUrls(database: HostDatabase, uid: String): List<String>? =
        database.select("select reserved2, reserved1 from img_flag where username = ?", uid) { listOf(it.getString(0), it.getString(1)) }
            ?.flatten()?.filterNot { it.isNullOrBlank() }?.distinct()

    /** Something that is read again and again; only a new reason why it is not there is worth a line in the log. */
    private class Reading(private val name: String) {
        private val lastReason = AtomicReference<String?>()

        fun <T : Any> attempt(read: () -> T?): T? {
            var error: Throwable? = null
            var reason: String? = null
            val value = try {
                read().also { if (it == null) reason = "not_there" }
            } catch (e: Exception) {
                // WeChat throws while it sets up or tears down an account.
                error = e
                null
            } catch (e: AssertionError) {
                // So do its own checks.
                error = e
                null
            }
            if (error != null) reason = error.javaClass.name
            if (lastReason.getAndSet(reason) != reason && reason != null) Log.w("host_not_ready reading=$name reason=$reason", error)
            return value
        }
    }
}
