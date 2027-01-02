package me.dartcv.nuke.feature.api.runtime

import android.app.Activity
import java.io.File
import me.dartcv.nuke.feature.api.DialogButton
import me.dartcv.nuke.feature.api.DialogContent
import me.dartcv.nuke.feature.api.FeatureDescriptor
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.OpenDialog
import me.dartcv.nuke.feature.api.OptionKind
import me.dartcv.nuke.feature.api.OptionSpec
import me.dartcv.nuke.feature.api.intOption
import me.dartcv.nuke.host.ui.Screen
import me.dartcv.nuke.query.QueryStore
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.ProcessKind
import me.dartcv.nuke.runtime.annotation.Stage
import me.dartcv.nuke.runtime.config.FeatureSettings
import me.dartcv.nuke.runtime.config.ModuleConfig
import me.dartcv.nuke.runtime.diagnostics.FailurePhase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class SurroundingsTest {
    private val posted = ArrayList<Pair<Long, () -> Unit>>()
    private val work = ArrayList<() -> Unit>()
    private val toasts = ArrayList<String>()
    private val listeners = ArrayList<(Activity, Boolean) -> Unit>()
    private val failures = ArrayList<Pair<String, FailurePhase>>()
    private val settings = ArrayList<Triple<String, String, Any?>>()
    private val events = ArrayList<String>()
    private var front: Activity? = null
    private lateinit var answer: () -> Unit
    private lateinit var gone: () -> Unit
    private var enabled = true
    private var isRunAtOnce = false

    private val surroundings = object : Surroundings {
        override fun setOption(id: String, key: String, value: Any?) = Unit.also { settings += Triple(id, key, value) }
        override fun openSettings(activity: Activity) = throw UnsupportedOperationException()
        override val screen = object : Screen {
            override val activity: Activity? get() = front
            override fun toast(text: String) = Unit.also { toasts += text }
            override fun post(delayMs: Long, action: () -> Unit): () -> Unit {
                val task = delayMs to action
                if (isRunAtOnce) action() else posted += task
                return { posted -= task }
            }
            override fun listen(change: (Activity, Boolean) -> Unit): () -> Unit {
                listeners += change
                return { listeners -= change }
            }
        }
        override fun folder(id: String) = File("/features/$id")
        override fun dialog(activity: Activity, content: DialogContent, run: (() -> Unit) -> Unit, onGone: () -> Unit) = object : OpenDialog {
            override fun setText(text: String) = Unit
            override fun setProgress(progress: Float) = Unit
            override fun refresh() = Unit
            override fun close() = Unit.also { events += "closed" }
        }.also {
            answer = { run { content.answer(0, emptyList()) } }
            gone = onGone
        }
        override fun background(action: () -> Unit) = Unit.also { work += action }
    }

    private lateinit var scope: FeatureScope
    private val option = intOption(default = 1, range = 1..5)
    private val entry = object : FeatureEntry {
        override fun FeatureScope.install() {
            scope = this
        }
    }
    private val manager = FeatureManager(
        listOf(FeatureDescriptor("a.x", Category.OTHER, Stage.EARLY, listOf(ProcessKind.MAIN), true, listOf(OptionSpec("size", OptionKind.INT, emptyList())), { entry }, { listOf(option) })),
        ProcessKind.MAIN, false, { CountingHooks() }, { ModuleConfig(1, emptyMap(), mapOf("a.x" to FeatureSettings(enabled, emptyMap()))) },
        QueryStore(emptyList(), javaClass.classLoader!!), NoContracts, surroundings, { id, phase, _ -> failures += id to phase },
    )

    init {
        manager.install(Stage.EARLY)
    }

    private fun close() {
        enabled = false
        manager.configChanged()
        assertTrue(scope.isClosed)
    }

    private fun runPosted() = posted.toList().also { posted.clear() }.forEach { it.second() }

    @Test fun postedWorkRunsOnceUnlessItIsTakenBack() {
        scope.post(5) { events += "a" }
        scope.post { events += "b" }.cancel()
        assertEquals(listOf(5L), posted.map { it.first })
        runPosted()
        assertEquals(listOf("a"), events)
    }

    @Test fun postedWorkMayBeOverBeforePostReturns() {
        isRunAtOnce = true
        scope.post { events += "a" }
        scope.post { error("b") }
        assertEquals(listOf("a"), events)
        assertEquals(listOf("a.x" to FailurePhase.EVENT_DELIVERY), failures)
        close()
        scope.post { events += "after" }
        assertEquals(listOf("a"), events)
    }

    @Test fun closingTakesBackWhatWaitsAndEndsTheListeners() {
        scope.post(5) { events += "late" }
        scope.ui.onActivity { _, _ -> events += "seen" }
        val task = posted.single().second
        close()
        assertTrue(posted.isEmpty() && listeners.isEmpty())
        // It may have been on its way to run.
        task()
        scope.post { events += "after" }
        runPosted()
        scope.ui.toast("x")
        assertEquals(emptyList<String>(), events + toasts)
    }

    @Test fun workThatFailsIsRecordedAndTheFeatureGoesOn() {
        scope.post { error("a") }
        scope.background { error("b") }
        scope.background { events += "c" }
        runPosted()
        work.forEach { it() }
        assertEquals(List(2) { "a.x" to FailurePhase.EVENT_DELIVERY }, failures)
        assertEquals(listOf("c"), events)
        assertTrue(!scope.isClosed && manager.state("a.x").installed)
    }

    @Test fun workInTheBackgroundIsDroppedOnceTheScopeClosed() {
        scope.background { events += "x" }
        close()
        work.forEach { it() }
        assertTrue(events.isEmpty())
    }

    @Test fun everyFeatureHasItsOwnFolder() = assertEquals(File("/features/a.x"), scope.folder)

    @Test fun aDialogNeedsAnActivity() {
        assertEquals(null, scope.ui.dialog { error("not reached") })
    }

    private fun open() = scope.ui.dialog { DialogContent("x", buttons = listOf(DialogButton("y") { error("a") })) }

    @Test fun aFeatureSetsItsOwnOptionsToValidValues() {
        scope.config[option] = 5
        assertEquals(listOf(Triple("a.x", "size", 5)), settings)
        assertThrows(IllegalArgumentException::class.java) { scope.config[option] = 6 }
        assertThrows(IllegalArgumentException::class.java) { scope.config[intOption(default = 1, range = 1..5)] = 2 }
        assertEquals(1, settings.size)
    }

    @Test fun aDialogClosesWithItsFeature() {
        front = Activity()
        assertTrue(open() != null)
        close()
        runPosted()
        assertEquals(listOf("closed"), events)
    }

    @Test fun aDialogThatIsGoneIsNotClosedAgainAndItsFailuresStayInside() {
        front = Activity()
        open()
        answer()
        gone()
        assertEquals(listOf("a.x" to FailurePhase.EVENT_DELIVERY), failures)
        close()
        runPosted()
        assertTrue(events.isEmpty())
    }
}
