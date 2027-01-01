package me.dartcv.nuke.feature.chat

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ReplacementSpan
import android.widget.TextView
import me.dartcv.nuke.capability.client.CapResult
import me.dartcv.nuke.capability.spec.group.ListGroupMembers
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.i18n.R
import me.dartcv.nuke.i18n.Strings
import me.dartcv.nuke.query.defs.ChatScreenQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires

/** Marks the owner and the administrators of a group before their names in its chat. */
@Feature(id = "chat.member_roles", category = Category.CHAT, hotToggle = true)
@Requires(
    queries = [ChatScreenQueries.BindRow::class, ChatScreenQueries.RowMessage::class, ChatScreenQueries.ListAdapter::class, ChatScreenQueries.Talker::class],
    capabilities = [ListGroupMembers::class],
)
object MemberRoles : FeatureEntry {
    internal enum class Role(val label: Int, val color: Int) {
        OWNER(R.string.member_role_owner, 0xFFE6A23C.toInt()),
        ADMIN(R.string.member_role_admin, 0xFF07C160.toInt()),
    }

    /** Main thread. The roles in one group, as they were when it was last asked. */
    private class Group(val askedAt: Long, var roles: Map<String, Role> = emptyMap())

    /** Somebody may be made an administrator while the chat is open. */
    private const val OUTDATED_MS = 60_000L

    override fun FeatureScope.install() = installWith(System::currentTimeMillis, ::mark)

    /** For tests, which have no texts to mark. */
    internal fun FeatureScope.installWith(now: () -> Long, mark: (TextView, Role) -> Unit) {
        val groups = HashMap<String, Group>()
        watchRows { row ->
            val sender = row.message.sender ?: return@watchRows
            val id = row.message.talker
            var group = groups[id]
            if (group == null || now() - group.askedAt !in 0..OUTDATED_MS) {
                group = Group(now(), group?.roles.orEmpty())
                groups[id] = group
                caps.newCall(ListGroupMembers, ListGroupMembers.Request(id)).enqueue { result ->
                    val roles = rolesIn((result as? CapResult.Ok ?: return@enqueue).value)
                    post {
                        val isNew = group.roles != roles
                        group.roles = roles
                        if (isNew) refillRows()
                    }
                }
            }
            val role = group.roles[sender] ?: return@watchRows
            row.name?.let { mark(it, role) }
        }
    }

    internal fun rolesIn(group: ListGroupMembers.Response): Map<String, Role> =
        group.members.filter { it.isAdmin }.associate { it.id to Role.ADMIN } + listOfNotNull(group.owner).associateWith { Role.OWNER }

    /** WeChat writes the name again each time it fills the row, or hides it. */
    private fun mark(name: TextView, role: Role) {
        val text = name.text
        if (text is Spanned && text.getSpans(0, text.length, Badge::class.java).isNotEmpty()) return
        name.text = SpannableStringBuilder(Strings.get(role.label)).append(text).apply { setSpan(Badge(role.color), 0, length - text.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE) }
    }
}

/** Draws its text white and a little smaller on a [color] with round corners, with a space behind it. */
private class Badge(private val color: Int) : ReplacementSpan() {
    private var width = 0f

    override fun getSize(paint: Paint, text: CharSequence, start: Int, end: Int, metrics: Paint.FontMetricsInt?): Int {
        metrics?.let(paint::getFontMetricsInt)
        width = small(paint).measureText(text, start, end)
        return (width + paint.textSize).toInt()
    }

    override fun draw(canvas: Canvas, text: CharSequence, start: Int, end: Int, x: Float, top: Int, y: Int, bottom: Int, paint: Paint) {
        val label = small(paint)
        val height = paint.textSize * 1.15f
        val middle = y + (paint.ascent() + paint.descent()) / 2
        label.color = color
        canvas.drawRoundRect(RectF(x, middle - height / 2, x + width + paint.textSize * 0.6f, middle + height / 2), height / 4, height / 4, label)
        label.color = -1
        canvas.drawText(text, start, end, x + paint.textSize * 0.3f, middle - (label.ascent() + label.descent()) / 2, label)
    }

    private fun small(paint: Paint) = Paint(paint).apply { textSize *= 0.8f }
}
