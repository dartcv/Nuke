package me.dartcv.nuke.feature.moments

import android.app.Dialog
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.after
import me.dartcv.nuke.query.defs.MomentsActionQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires
import me.dartcv.nuke.runtime.hook.Outcome

/** Going back in the editor of a post has WeChat ask whether to keep it. Going back once more closes the question and stays there. */
@Feature(id = "moments.editor_back", category = Category.MOMENTS, hotToggle = true)
@Requires(queries = [MomentsActionQueries.AskInEditor::class])
object EditorBack : FeatureEntry {
    internal const val EDITOR = "com.tencent.mm.plugin.sns.ui.SnsUploadUI"

    override fun FeatureScope.install() {
        after(MomentsActionQueries.AskInEditor) {
            // Other screens ask with the same function.
            if (args[0]?.javaClass?.name != EDITOR) return@after
            // None when the editor is closing.
            val question = (outcome as? Outcome.Returned)?.value as Dialog? ?: return@after
            question.setCancelable(true)
            question.setCanceledOnTouchOutside(false)
        }
    }
}
