package me.dartcv.nuke.feature.payment

import android.app.Activity
import android.content.Intent
import android.widget.Button
import me.dartcv.nuke.capability.client.CapError
import me.dartcv.nuke.capability.client.CapResult
import me.dartcv.nuke.capability.client.ErrorCode
import me.dartcv.nuke.capability.model.PeerType
import me.dartcv.nuke.capability.spec.payment.OpenRedPacket.Response
import me.dartcv.nuke.capability.spec.payment.OpenRedPacket.State
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.after
import me.dartcv.nuke.feature.api.before
import me.dartcv.nuke.host.service.RedPacketAnswer
import me.dartcv.nuke.host.service.RedPacketLink
import me.dartcv.nuke.host.service.isAnsweredByPay
import me.dartcv.nuke.i18n.R
import me.dartcv.nuke.i18n.Strings
import me.dartcv.nuke.query.defs.PaymentQueries
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch

/**
 * Opens red packets on WeChat's own page by pressing the button there, which is what happens when the user taps one in a chat. The page
 * sends its requests itself; what the server answers to them tells how it went. Whatever else the page may ask is left to the user.
 */
internal class RedPacketPage(private val scope: FeatureScope, private val wait: (CountDownLatch, Long) -> Unit) {
    /** One red packet, from the page where the user is and back there. The Activities are for the main thread. */
    private class Visit(val packet: RedPacket, val link: RedPacketLink) {
        val over = CountDownLatch(1)

        /** By WeChat's request, which has no equality of its own. */
        val answers = ConcurrentHashMap<Any, RedPacketAnswer>()
        var from: Activity? = null
        var page: Activity? = null
        private var outcome: CapResult<Response>? = null

        @get:Synchronized
        var isPressed = false
            private set

        @get:Synchronized
        val isDecided: Boolean get() = outcome != null

        /** Only the first outcome counts; false for the others. */
        @Synchronized
        fun decide(result: CapResult<Response>): Boolean = (outcome == null).also { if (it) outcome = result }

        /** Whether the button may be pressed: once, and not after somebody was told how it ended. */
        @Synchronized
        fun press(): Boolean = (!isPressed && outcome == null).also { if (it) isPressed = true }

        /** The outcome, or what it is when there is none by now: nobody knows once the button was pressed, and nothing happened before. */
        @Synchronized
        fun result(uncertain: CapResult<Response>, untouched: CapResult<Response>): CapResult<Response> =
            outcome ?: (if (isPressed) uncertain else untouched).also { outcome = it }
    }

    @Volatile
    private var visit: Visit? = null

    private val isAvailable = PARTS.all(scope::isAvailable)

    init {
        if (isAvailable) listen()
    }

    private fun listen() {
        for (query in listOf(PaymentQueries.RedPacketAsked, PaymentQueries.RedPacketOpened)) scope.before(query) {
            val answer = args[2] as JSONObject?
            if (args[0] == 0 && answer != null) receiver?.let { visit?.answers?.put(it, RedPacketAnswer(answer)) }
        }
        val asked = scope.queries.method(PaymentQueries.RedPacketAsked).declaringClass
        val opened = scope.queries.method(PaymentQueries.RedPacketOpened).declaringClass
        scope.after(PaymentQueries.RedPacketPageEnd) {
            val page = receiver as Activity
            val request = args[3] ?: return@after
            // Not on a page that the user opened.
            val visit = visit?.takeIf { page.intent?.getStringExtra(OURS) == it.packet.msgId.toString() } ?: return@after
            val kind = args[0] as Int
            val answer = visit.answers.remove(request).takeIf { kind == 0 && args[1] == 0 }
            when {
                asked.isInstance(request) -> asked(visit, page, kind, args[2] as String?, answer)
                opened.isInstance(request) -> opened(visit, page, kind, args[2] as String?, answer)
            }
        }
        scope.ui.onActivity { activity, isFront -> if (isFront) visit?.let { shown(it, activity) } }
    }

    /** Waits until the user is back where they were. Not on the main thread, and one at a time: there is one screen. */
    fun open(packet: RedPacket): CapResult<Response> {
        if (!isAvailable) return failed(ErrorCode.UNAVAILABLE, Strings.get(R.string.payment_open_red_packets_no_page))
        val link = packet.link ?: return failed(ErrorCode.INVALID_ARGUMENT, "That is a red packet of a kind with a page of its own")
        val visit = Visit(packet, link)
        this.visit = visit
        scope.post { show(visit) }
        wait(visit.over, TIMEOUT_MS)
        val untouched = failed(ErrorCode.NOT_READY, "WeChat's page did not load")
        val result = visit.result(noAnswer(), untouched)
        // The page is of no more use then.
        if (result === untouched) scope.post { visit.page?.finish() }
        this.visit = null
        return result
    }

    private fun show(visit: Visit) {
        if (visit.isDecided) return
        val front = scope.ui.activity ?: return end(visit, failed(ErrorCode.NOT_READY, Strings.get(R.string.payment_open_red_packets_not_in_front)))
        val type = scope.queries.clazz(PaymentQueries.RedPacketPage)
        // WeChat shows no second one on top of it, and the user may have something to answer there.
        if (type.isInstance(front)) return end(visit, failed(ErrorCode.NOT_READY, Strings.get(R.string.payment_open_red_packets_busy)))
        visit.from = front
        val packet = visit.packet
        // As WeChat does for a tap in the chat, without the pictures of the cover.
        front.startActivity(
            Intent(front, type).apply {
                putExtra(OURS, packet.msgId.toString())
                putExtra("key_native_url", visit.link.url)
                putExtra("key_username", packet.peer.id)
                putExtra("key_from_username", packet.sender)
                putExtra("key_exclusive_username", packet.onlyFor)
                putExtra("key_way", if (packet.peer.type == PeerType.GROUP) 0 else 1)
                putExtra("key_msgid", packet.localId)
                packet.scene?.let { putExtra("scene_id", it) }
            },
        )
    }

    /** The page knows whether there is something to open, and shows the button if so. */
    private fun asked(visit: Visit, page: Activity, kind: Int, words: String?, answer: RedPacketAnswer?) {
        if (answer == null) {
            val error = if (isAnsweredByPay(kind)) refused(words) else failed(ErrorCode.NOT_READY, "WeChat Pay was not reached")
            return end(visit, error)
        }
        val closed = closedAs(answer) ?: return press(visit, page, PRESS_TRIES)
        page.finish()
        endWhenBack(visit, Response(closed, 0))
    }

    /** The button comes with an animation. */
    private fun press(visit: Visit, page: Activity, tries: Int) {
        scope.post(PRESS_MS) {
            val button = scope.queries.field(PaymentQueries.RedPacketButton).get(page) as Button?
            when {
                visit.isDecided -> Unit
                // Also not behind something else that came up.
                scope.ui.activity === page && button != null && button.isShown && button.isEnabled -> if (visit.press()) button.performClick()
                tries > 1 -> press(visit, page, tries - 1)
                else -> end(visit, refused("WeChat's page has no button to press"))
            }
        }
    }

    private fun opened(visit: Visit, page: Activity, kind: Int, words: String?, answer: RedPacketAnswer?) {
        if (answer == null) {
            val error = if (isAnsweredByPay(kind)) refused(words) else noAnswer()
            return end(visit, error)
        }
        // WeChat leaves this page by itself then, unless it has something to ask.
        if (answer.wasTaken && answer.amount > 0) return endWhenBack(visit, Response(State.TAKEN, answer.amount))
        val closed = closedAs(answer) ?: return end(visit, refused(answer.words))
        page.finish()
        endWhenBack(visit, Response(closed, 0))
    }

    /** Hears of every page that comes to the front. */
    private fun shown(visit: Visit, activity: Activity) {
        when {
            activity === visit.from -> when {
                visit.isDecided -> visit.over.countDown()
                visit.page != null && !visit.isPressed -> end(visit, failed(ErrorCode.CANCELLED, Strings.get(R.string.payment_open_red_packets_closed)))
            }
            // The page that lists who got how much. WeChat also goes there at once when the user has opened the red packet before.
            activity.intent?.getStringExtra("key_sendid") == visit.link.id -> {
                if (!visit.isPressed) endWhenBack(visit, Response(State.TAKEN_BEFORE, 0))
                activity.finish()
            }
            activity.intent?.getStringExtra(OURS) == visit.packet.msgId.toString() -> visit.page = activity
        }
    }

    /** Why there is nothing to open; null when there is. */
    private fun closedAs(answer: RedPacketAnswer): State? = when {
        answer.wasTaken -> State.TAKEN_BEFORE
        answer.isForOthers -> State.NOT_FOR_USER
        answer.isEmpty -> State.EMPTY
        answer.isExpired -> State.EXPIRED
        else -> null
    }

    /** What WeChat shows stays there for the user. */
    private fun end(visit: Visit, result: CapResult<Response>) {
        if (visit.decide(result)) visit.over.countDown()
    }

    /** The next one should not come up while WeChat's pages are still closing. */
    private fun endWhenBack(visit: Visit, response: Response) {
        if (visit.decide(CapResult.Ok(response))) scope.post(BACK_MS) { visit.over.countDown() }
    }

    private fun noAnswer() = failed(ErrorCode.TIMEOUT, "WeChat Pay did not answer; the red packet may be open all the same")

    private fun refused(words: String?) = failed(ErrorCode.HOST_REJECTED, words.orEmpty().ifBlank { "WeChat Pay refused without a reason" })

    private fun failed(code: ErrorCode, message: String) = CapResult.Err(CapError(code, message))

    companion object {
        private val PARTS = listOf(
            PaymentQueries.RedPacketPage, PaymentQueries.RedPacketPageEnd, PaymentQueries.RedPacketButton,
            PaymentQueries.RedPacketAsked, PaymentQueries.RedPacketOpened,
        )

        /** In the Intent of the pages that this class opens: the id of the message. */
        const val OURS = "nuke_red_packet"
        private const val TIMEOUT_MS = 30_000L
        private const val BACK_MS = 5_000L
        private const val PRESS_MS = 100L
        private const val PRESS_TRIES = 15
    }
}
