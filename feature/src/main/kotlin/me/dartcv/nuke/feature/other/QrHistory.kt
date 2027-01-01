package me.dartcv.nuke.feature.other

import me.dartcv.nuke.feature.api.DetailRow
import me.dartcv.nuke.feature.api.DetailSection
import me.dartcv.nuke.feature.api.DialogButton
import me.dartcv.nuke.feature.api.DialogContent
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.actionOption
import me.dartcv.nuke.feature.api.before
import me.dartcv.nuke.host.storage.RecordBook
import me.dartcv.nuke.i18n.R
import me.dartcv.nuke.i18n.Strings
import me.dartcv.nuke.query.defs.SystemQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires
import me.dartcv.nuke.runtime.hook.HookService
import java.text.DateFormat
import java.util.Date

/** Keeps what was in the codes that WeChat read, on this phone only. */
@Feature(id = "other.qr_history", category = Category.OTHER, hotToggle = true)
@Requires(queries = [SystemQueries.ReadCode::class])
object QrHistory : FeatureEntry {
    val show = actionOption()

    /** More than a code can hold is a mistake. */
    private const val MAX_TEXT = 4300

    override fun FeatureScope.install() {
        val book = RecordBook(folder)
        // Before NoQrLimit, which changes where the code comes from.
        before(SystemQueries.ReadCode, priority = HookService.DEFAULT_PRIORITY + 1) {
            val text = (args[1] as? String)?.take(MAX_TEXT)
            if (text.isNullOrEmpty()) return@before
            val origin = when (args[4]) {
                4 -> R.string.feature_other_qr_history_camera
                34 -> R.string.feature_other_qr_history_album
                else -> R.string.feature_other_qr_history_picture
            }
            background { book.add(text, RecordBook.Outcome.DONE, Strings.get(origin)) }
        }
        onTap(show) { background { book.all().let { all -> post { list(all, book) } } } }
    }

    private fun FeatureScope.list(all: List<RecordBook.Entry>, book: RecordBook) {
        if (all.isEmpty()) return ui.toast(R.string.web_records_empty)
        val date = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
        ui.dialog {
            DialogContent(
                title = Strings.get(R.string.feature_other_qr_history_title),
                sections = listOf(DetailSection("", all.map { DetailRow("${date.format(Date(it.time))} ${it.detail}", it.title) })),
                buttons = listOf(
                    DialogButton(Strings.get(R.string.feature_other_qr_history_clear)) { background(book::clear) },
                    DialogButton(Strings.get(R.string.web_close), isMain = true),
                ),
            )
        }
    }
}
