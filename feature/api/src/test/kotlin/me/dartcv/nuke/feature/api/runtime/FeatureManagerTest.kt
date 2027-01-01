package me.dartcv.nuke.feature.api.runtime

import me.dartcv.nuke.feature.api.FeatureDescriptor
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.ActionOption
import me.dartcv.nuke.feature.api.Option
import me.dartcv.nuke.feature.api.OptionKind
import me.dartcv.nuke.feature.api.OptionSpec
import me.dartcv.nuke.feature.api.actionOption
import me.dartcv.nuke.feature.api.boolOption
import me.dartcv.nuke.query.ClassQuery
import me.dartcv.nuke.query.QueryEntry
import me.dartcv.nuke.query.QueryNode
import me.dartcv.nuke.query.QueryStatus
import me.dartcv.nuke.query.QueryStore
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.ProcessKind
import me.dartcv.nuke.runtime.annotation.Stage
import me.dartcv.nuke.runtime.config.FeatureSettings
import me.dartcv.nuke.runtime.config.ModuleConfig
import me.dartcv.nuke.runtime.diagnostics.FailurePhase
import me.dartcv.nuke.runtime.diagnostics.LockKind
import me.dartcv.nuke.runtime.diagnostics.LockReason
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Executable

class FeatureManagerTest {
    private val target: Executable = String::class.java.getMethod("length")
    private val hooks = CountingHooks()
    private val failures = mutableListOf<Pair<String, FailurePhase>>()
    private var config = ModuleConfig.EMPTY

    private class Probe(private val body: Probe.(FeatureScope) -> Unit) : FeatureEntry {
        val flag = boolOption()
        val button = actionOption()
        var installs = 0
        lateinit var scope: FeatureScope

        override fun FeatureScope.install() {
            installs++
            this@Probe.scope = this
            body(this@Probe, this)
        }
    }

    private object Found : ClassQuery(1, {})
    private object Lost : ClassQuery(1, {})
    private object Unscanned : ClassQuery(1, {})

    /** Runs once while a query is resolved, as a scan finishing at that moment would. */
    private var whileResolving: (() -> Unit)? = null
    private val loader = object : ClassLoader(javaClass.classLoader) {
        override fun loadClass(name: String, resolve: Boolean): Class<*> {
            if (name == "java.lang.String") whileResolving?.also { whileResolving = null }?.invoke()
            return super.loadClass(name, resolve)
        }
    }

    private val queries = QueryStore(
        listOf("q.Found" to Found, "q.Lost" to Lost, "q.Unscanned" to Unscanned)
            .map { (id, query) -> QueryNode(id, query, emptyList()) },
        loader,
    ).apply {
        publish(
            mapOf(
                "q.Found" to QueryEntry(1, QueryStatus.OK, listOf("Ljava/lang/String;")),
                "q.Lost" to QueryEntry(1, QueryStatus.NOT_FOUND),
            ),
        )
    }

    private fun probe(body: Probe.(FeatureScope) -> Unit = { it.hooks.after(target) {} }) = Probe(body)

    private fun descriptor(
        id: String,
        entry: Probe,
        stage: Stage = Stage.EARLY,
        hot: Boolean = false,
        process: ProcessKind = ProcessKind.MAIN,
        requires: List<String> = emptyList(),
        optional: List<String> = emptyList(),
        on: Boolean = false,
    ) = FeatureDescriptor(
        id, Category.OTHER, stage, listOf(process), hot, listOf(OptionSpec("flag", OptionKind.BOOL, emptyList()), OptionSpec("button", OptionKind.ACTION, emptyList())),
        { entry }, { (it as Probe).run { listOf<Option<*>>(flag, button) } }, requires, optional, defaultEnabled = on,
    )

    private fun manager(vararg d: FeatureDescriptor, process: ProcessKind? = ProcessKind.MAIN, safeMode: Boolean = false) =
        FeatureManager(d.toList(), process, safeMode, { hooks }, { config }, queries, NoContracts, NoSurroundings, { id, phase, _ -> failures += id to phase })

    private fun enable(vararg ids: String, options: Map<String, Any?> = emptyMap()) {
        config = ModuleConfig(config.generation + 1, emptyMap(), ids.associateWith { FeatureSettings(true, options) })
    }

    @Test fun aFeatureThatIsOnByDefaultRunsUntilItIsSwitchedOff() {
        val p = probe(); val off = probe()
        val m = manager(descriptor("a.x", p, on = true), descriptor("a.off", off))
        m.install(Stage.EARLY)
        assertEquals(listOf(1, 0), listOf(p.installs, off.installs))
        assertTrue(m.state("a.x").enabled)
        config = ModuleConfig(1, emptyMap(), mapOf("a.x" to FeatureSettings(options = mapOf("flag" to true))))
        assertTrue("an option alone is no switch", m.state("a.x").enabled)
        config = ModuleConfig(2, emptyMap(), mapOf("a.x" to FeatureSettings(false)))
        assertFalse(m.state("a.x").enabled)
    }

    @Test fun aButtonWorksWhileItsFeatureRuns() {
        var taps = 0
        val p = probe { it.onTap(button) { taps++ } }
        val m = manager(descriptor("a.x", p, hot = true))
        m.install(Stage.EARLY)
        assertFalse(m.tap("a.x", p.button))
        enable("a.x")
        m.configChanged()
        assertTrue(m.tap("a.x", p.button))
        assertEquals(1, taps)
        config = ModuleConfig.EMPTY
        m.configChanged()
        assertFalse(m.tap("a.x", p.button))
        assertEquals(1, taps)
    }

    @Test fun aButtonThatFailsIsRecordedAndTheFeatureGoesOn() {
        val p = probe { it.onTap(button) { error("boom") } }
        enable("a.x")
        val m = manager(descriptor("a.x", p))
        m.install(Stage.EARLY)
        assertEquals("boom", assertThrows(IllegalStateException::class.java) { m.tap("a.x", p.button) }.message)
        assertEquals(listOf("a.x" to FailurePhase.EVENT_DELIVERY), failures)
        assertTrue(m.state("a.x").installed)
        assertThrows("a button that nothing was said for", IllegalStateException::class.java) { m.tap("a.x", ActionOption()) }
    }

    @Test fun onlyTheFeaturesOwnButtonsCount() {
        val other = actionOption()
        enable("a.x")
        val m = manager(descriptor("a.x", probe { it.onTap(other) {} }))
        m.install(Stage.EARLY)
        assertEquals(listOf("a.x" to FailurePhase.INSTALL), failures)
    }

    @Test fun requiredFailureLocksTheFeature() {
        val lost = probe(); val good = probe()
        enable("a.lost", "a.good")
        val m = manager(descriptor("a.lost", lost, requires = listOf("q.Found", "q.Lost")), descriptor("a.good", good, requires = listOf("q.Found")))
        m.install(Stage.EARLY)
        assertEquals(listOf(0, 1), listOf(lost.installs, good.installs))
        assertEquals(
            FeatureState(FeatureStatus.LOCKED_QUERY, enabled = true, installed = false, restartRequired = false, listOf(LockReason(LockKind.QUERY, "q.Lost", "NOT_FOUND"))),
            m.state("a.lost"),
        )
        assertTrue(failures.isEmpty())
    }

    @Test fun aDisabledFeatureShowsItsLock() {
        val m = manager(descriptor("a.lost", probe(), requires = listOf("q.Lost")))
        assertEquals(FeatureStatus.LOCKED_QUERY, m.state("a.lost").status)
    }

    @Test fun pendingIsNotAFailure() {
        val p = probe()
        enable("a.x")
        val m = manager(descriptor("a.x", p, requires = listOf("q.Unscanned")), descriptor("a.y", probe(), requires = listOf("q.Unscanned", "q.Lost")))
        m.install(Stage.EARLY)
        assertEquals(0, p.installs)
        assertEquals(FeatureStatus.PENDING, m.state("a.x").status)
        assertEquals("a failure outweighs a pending query", FeatureStatus.LOCKED_QUERY, m.state("a.y").status)
    }

    @Test fun resultsArrivingDuringADecisionDoNotDisturbIt() {
        val found = QueryEntry(1, QueryStatus.OK, listOf("Ljava/lang/String;"))
        whileResolving = { queries.publish(mapOf("q.Unscanned" to found, "q.Found" to found)) }
        val m = manager(descriptor("a.x", probe(), requires = listOf("q.Unscanned", "q.Found")))
        assertEquals(FeatureStatus.PENDING, m.state("a.x").status)
        assertEquals(FeatureStatus.DISABLED, m.state("a.x").status)
    }

    @Test fun resultsLostDuringInstallDoNotFailTheFeature() {
        enable("a.x")
        val p = probe {
            queries.publish(emptyMap())
            it.queries.clazz(Found)
        }
        manager(descriptor("a.x", p, requires = listOf("q.Found"))).install(Stage.EARLY)
        assertEquals(emptyList<Pair<String, FailurePhase>>(), failures)
    }

    @Test fun newResultsStartHotFeaturesOnce() {
        val hot = probe(); val cold = probe()
        enable("a.hot", "a.cold")
        val m = manager(descriptor("a.hot", hot, hot = true, requires = listOf("q.Unscanned")), descriptor("a.cold", cold, requires = listOf("q.Unscanned")))
        m.install(Stage.EARLY)
        queries.publish(mapOf("q.Unscanned" to QueryEntry(1, QueryStatus.OK, listOf("Ljava/lang/String;"))))
        repeat(2) { m.dependenciesChanged() }
        assertEquals(listOf(1, 0), listOf(hot.installs, cold.installs))
        assertEquals(FeatureState(FeatureStatus.AVAILABLE, enabled = true, installed = false, restartRequired = true), m.state("a.cold"))
    }

    @Test fun givingUpBeforeTheScanIsNotAFailure() {
        val needsOne = probe { check(it.isAvailable(Unscanned) || it.isAvailable(Lost)) }
        enable("a.x")
        val m = manager(descriptor("a.x", needsOne, hot = true, optional = listOf("q.Unscanned", "q.Lost")))
        m.install(Stage.EARLY)
        repeat(2) { m.configChanged() }
        assertEquals("not tried again before there is something new", 1, needsOne.installs)
        assertEquals(FeatureStatus.PENDING to "q.Unscanned", m.state("a.x").let { it.status to it.reasons.single().subjectId })
        assertEquals(emptyList<Pair<String, FailurePhase>>(), failures)
        queries.publish(mapOf("q.Unscanned" to QueryEntry(1, QueryStatus.OK, listOf("Ljava/lang/String;")), "q.Lost" to QueryEntry(1, QueryStatus.NOT_FOUND)))
        m.dependenciesChanged()
        assertTrue(m.state("a.x").installed)
    }

    @Test fun givingUpAfterTheScanIsAFailure() {
        val needsOne = probe { check(it.isAvailable(Unscanned)) }
        enable("a.x")
        val m = manager(descriptor("a.x", needsOne, hot = true, optional = listOf("q.Unscanned")))
        m.install(Stage.EARLY)
        queries.publish(mapOf("q.Unscanned" to QueryEntry(1, QueryStatus.NOT_FOUND)))
        repeat(2) { m.dependenciesChanged() }
        assertEquals(FeatureStatus.LOCKED_FAILURE, m.state("a.x").status)
        assertEquals(listOf("a.x" to FailurePhase.INSTALL), failures)
    }

    @Test fun anOptionalResultThatCameLaterNeedsARestart() {
        val m = manager(descriptor("system.x", probe(), optional = listOf("q.Unscanned")), descriptor("system.y", probe(), optional = listOf("q.Found", "q.Lost")))
        m.install(Stage.EARLY)
        assertFalse(m.state("system.x").restartRequired)
        val found = QueryEntry(1, QueryStatus.OK, listOf("Ljava/lang/String;"))
        queries.publish(mapOf("q.Unscanned" to found, "q.Found" to found))
        assertTrue(m.state("system.x").restartRequired)
        assertFalse("nothing new for this one", m.state("system.y").restartRequired)
    }

    @Test fun optionalFailureDoesNotLock() {
        val seen = mutableListOf<Any>()
        val p = probe { scope ->
            seen += scope.isAvailable(Lost)
            seen += scope.isAvailable(Found)
            seen += scope.queries.clazz(Found)
        }
        enable("a.x")
        val m = manager(descriptor("a.x", p, requires = listOf("q.Found"), optional = listOf("q.Lost")))
        m.install(Stage.EARLY)
        assertEquals(FeatureStatus.AVAILABLE, m.state("a.x").status)
        assertEquals(listOf(false, true, String::class.java), seen)
    }

    @Test fun undeclaredUseFailsTheFeature() {
        enable("a.x")
        val m = manager(descriptor("a.x", probe { it.queries.clazz(Found) }))
        m.install(Stage.EARLY)
        assertEquals(listOf("a.x" to FailurePhase.INSTALL), failures)
        assertEquals(FeatureStatus.LOCKED_FAILURE, m.state("a.x").status)
    }

    @Test fun systemFeaturesAreNotLocked() {
        val p = probe()
        val m = manager(descriptor("system.x", p, optional = listOf("q.Lost"), requires = listOf("q.Lost")))
        m.install(Stage.EARLY)
        assertEquals(1, p.installs)
        assertEquals(FeatureStatus.AVAILABLE, m.state("system.x").status)
    }

    @Test fun installsOnlyEnabledFeaturesOfTheStage() {
        val on = probe(); val off = probe(); val late = probe()
        enable("a.on", "a.late")
        val m = manager(descriptor("a.on", on), descriptor("a.off", off), descriptor("a.late", late, Stage.DEFERRED))
        m.install(Stage.EARLY)
        assertEquals(listOf(1, 0, 0), listOf(on, off, late).map { it.installs })
        assertFalse(m.state("a.late").restartRequired)
        m.install(Stage.DEFERRED)
        assertEquals(1, late.installs)
        assertEquals(FeatureState(FeatureStatus.AVAILABLE, enabled = true, installed = true, restartRequired = false), m.state("a.on"))
        assertEquals(FeatureStatus.DISABLED, m.state("a.off").status)
    }

    @Test fun systemFeaturesIgnoreSafeModeSwitchAndLock() {
        val p = probe()
        val m = manager(descriptor("system.x", p), safeMode = true)
        m.lock(setOf("system.x"))
        m.install(Stage.EARLY)
        m.callbackFailed("system.x")
        assertEquals(FeatureStatus.AVAILABLE, m.state("system.x").status)
        assertEquals(1, hooks.active)
    }

    @Test fun safeModeSkipsUserFeatures() {
        val p = probe()
        enable("a.x")
        val m = manager(descriptor("a.x", p, hot = true), safeMode = true)
        m.install(Stage.EARLY)
        m.configChanged()
        assertEquals(0, p.installs)
        assertEquals(FeatureStatus.SAFE_MODE, m.state("a.x").status)
    }

    @Test fun otherProcessesAreSkipped() {
        val p = probe()
        enable("a.x")
        val m = manager(descriptor("a.x", p, process = ProcessKind.OTHER))
        m.install(Stage.EARLY)
        assertEquals(0, p.installs)
        assertEquals(FeatureStatus.NOT_IN_PROCESS, m.state("a.x").status)
        assertFalse(m.state("a.x").restartRequired)
        // Switching off stops it there at once; on again needs a restart.
        config = ModuleConfig.EMPTY
        m.configChanged()
        assertFalse(m.state("a.x").restartRequired)
        enable("a.x")
        m.configChanged()
        assertTrue(m.state("a.x").restartRequired)
        assertEquals(FeatureStatus.NOT_IN_PROCESS, manager(descriptor("system.x", p), process = null).state("system.x").status)
    }

    @Test fun failedInstallRollsBack() {
        val closed = mutableListOf<String>()
        val bad = probe { s ->
            s.hooks.after(target) {}
            s.onClose { closed += "first" }
            s.onClose { error("close") }
            s.onClose { closed += "last" }
            error("install")
        }
        val good = probe()
        enable("a.bad", "a.good")
        val m = manager(descriptor("a.bad", bad), descriptor("a.good", good))
        m.install(Stage.EARLY)
        assertEquals(listOf("last", "first"), closed)
        assertEquals(1, hooks.active)
        assertEquals(1, good.installs)
        assertEquals(setOf("a.bad" to FailurePhase.INSTALL, "a.bad" to FailurePhase.UNINSTALL), failures.toSet())
        assertEquals(FeatureStatus.LOCKED_FAILURE, m.state("a.bad").status)
    }

    @Test fun callbackFailureStopsOnlyThatFeature() {
        enable("a.x", "a.y")
        val m = manager(descriptor("a.x", probe()), descriptor("a.y", probe()))
        m.install(Stage.EARLY)
        m.callbackFailed("a.x")
        assertEquals(1, hooks.active)
        assertEquals(FeatureState(FeatureStatus.LOCKED_FAILURE, enabled = true, installed = false, restartRequired = false), m.state("a.x"))
        assertTrue(m.state("a.y").installed)
    }

    @Test fun failureDuringInstallLeavesNothingInstalled() {
        enable("a.x")
        lateinit var m: FeatureManager
        val p = probe { s ->
            s.hooks.after(target) {}
            m.callbackFailed("a.x")
        }
        m = manager(descriptor("a.x", p))
        m.install(Stage.EARLY)
        assertEquals(0, hooks.active)
        assertFalse(m.state("a.x").installed)
    }

    @Test fun lockedFeatureStaysOffUntilUnlocked() {
        val hot = probe(); val cold = probe()
        enable("a.hot", "a.cold")
        val m = manager(descriptor("a.hot", hot, hot = true), descriptor("a.cold", cold))
        m.lock(setOf("a.hot", "a.cold", "a.gone"))
        m.install(Stage.EARLY)
        assertEquals(0, hot.installs + cold.installs)
        m.unlock("a.hot")
        assertEquals(1, hot.installs)
        assertEquals(FeatureStatus.LOCKED_FAILURE, m.state("a.cold").status)
        m.unlock(null)
        assertEquals(0, cold.installs)
        assertTrue(m.state("a.cold").restartRequired)
    }

    @Test fun hotToggleInstallsAndCloses() {
        val p = probe()
        val m = manager(descriptor("a.x", p, hot = true))
        m.install(Stage.EARLY)
        enable("a.x")
        m.configChanged()
        assertEquals(1, hooks.active)
        config = ModuleConfig.EMPTY
        m.configChanged()
        assertEquals(0, hooks.active)
        assertFalse(m.state("a.x").restartRequired)
    }

    @Test fun hotToggleWaitsForItsStage() {
        val p = probe()
        val m = manager(descriptor("a.x", p, Stage.DEFERRED, hot = true))
        m.install(Stage.EARLY)
        enable("a.x")
        m.configChanged()
        assertEquals(0, p.installs)
        m.install(Stage.DEFERRED)
        assertEquals(1, p.installs)
    }

    @Test fun coldToggleNeedsRestart() {
        val p = probe()
        val m = manager(descriptor("a.x", p))
        m.install(Stage.EARLY)
        enable("a.x")
        m.configChanged()
        assertEquals(0, p.installs)
        assertTrue(m.state("a.x").restartRequired)
    }

    @Test fun switchingOffStopsAColdFeatureAtOnce() {
        val p = probe()
        enable("a.x")
        val m = manager(descriptor("a.x", p))
        m.install(Stage.EARLY)
        config = ModuleConfig.EMPTY
        m.configChanged()
        assertEquals(0, hooks.active)
        assertEquals(FeatureState(FeatureStatus.DISABLED, enabled = false, installed = false, restartRequired = false), m.state("a.x"))
        enable("a.x")
        m.configChanged()
        assertEquals(1, p.installs)
        assertTrue(m.state("a.x").restartRequired)
    }

    @Test fun configReadsOwnOptionsOnly() {
        val p = probe()
        enable("a.x", options = mapOf("flag" to true))
        val m = manager(descriptor("a.x", p))
        assertEquals(listOf("flag", "button"), m.options("a.x").map { it.first.key })
        m.install(Stage.EARLY)
        assertTrue(p.scope.config[p.flag])
        assertThrows(IllegalArgumentException::class.java) { p.scope.config[boolOption()] }
    }

    @Test fun onChangeStopsAfterClose() {
        var calls = 0
        val p = probe { s -> s.config.onChange { calls++ } }
        enable("a.x")
        val m = manager(descriptor("a.x", p, hot = true))
        m.install(Stage.EARLY)
        m.configChanged()
        assertEquals(1, calls)
        config = ModuleConfig.EMPTY
        m.configChanged()
        assertEquals(1, calls)
    }

    @Test fun failingOnChangeDropsOnlyThatSubscription() {
        var calls = 0
        val p = probe { s ->
            s.config.onChange { error("change") }
            s.config.onChange { calls++ }
        }
        enable("a.x")
        val m = manager(descriptor("a.x", p))
        m.install(Stage.EARLY)
        m.configChanged()
        m.configChanged()
        assertEquals(2, calls)
        assertEquals(listOf("a.x" to FailurePhase.EVENT_DELIVERY), failures)
        assertTrue(m.state("a.x").installed)
    }

    @Test fun closeIsIdempotent() {
        var closes = 0
        val p = probe { s -> s.onClose { closes++ } }
        enable("a.x")
        val m = manager(descriptor("a.x", p))
        m.install(Stage.EARLY)
        m.callbackFailed("a.x")
        m.callbackFailed("a.x")
        assertEquals(1, closes)
        assertThrows(IllegalStateException::class.java) { p.scope.hooks.after(target) {} }
        assertEquals(0, hooks.active)
    }
}
