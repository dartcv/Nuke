package me.dartcv.nuke.runtime.startup

import org.junit.Assert.assertEquals
import org.junit.Test

class StartupTimelineTest {
    private val log = mutableListOf<String>()
    private val failures = mutableListOf<Pair<StartupPhase, String>>()
    private val timeline = StartupTimeline { p, o, _ -> failures += p to o }

    @Test fun advanceRunsSkippedPhasesInOrder() {
        StartupPhase.entries.forEach { p -> timeline.on(p, "o") { log += p.name } }
        timeline.advance(StartupPhase.EARLY)
        assertEquals(listOf("ATTACH", "CRITICAL", "EARLY"), log)
        assertEquals(StartupPhase.EARLY, timeline.reached)
    }

    @Test fun phasesNeverRunTwiceOrBackwards() {
        timeline.on(StartupPhase.ATTACH, "o") { log += "a" }
        timeline.advance(StartupPhase.CRITICAL)
        timeline.advance(StartupPhase.ATTACH)
        timeline.advance(StartupPhase.CRITICAL)
        assertEquals(listOf("a"), log)
    }

    @Test fun lateRegistrationRunsImmediately() {
        timeline.advance(StartupPhase.ATTACH)
        timeline.on(StartupPhase.ATTACH, "o") { log += "late" }
        timeline.on(StartupPhase.EARLY, "o") { log += "early" }
        assertEquals(listOf("late"), log)
    }

    @Test fun failingListenerDoesNotStopOthers() {
        timeline.on(StartupPhase.ATTACH, "storage") { error("disk full") }
        timeline.on(StartupPhase.ATTACH, "next") { log += "next" }
        timeline.on(StartupPhase.CRITICAL, "later") { log += "later" }
        timeline.advance(StartupPhase.CRITICAL)
        assertEquals(listOf("next", "later"), log)
        assertEquals(listOf(StartupPhase.ATTACH to "storage"), failures)
    }

    @Test fun failingFailureHandlerIsSwallowed() {
        val strict = StartupTimeline { _, _, e -> throw e }
        strict.on(StartupPhase.ATTACH, "o") { error("boom") }
        strict.on(StartupPhase.ATTACH, "o") { log += "after" }
        strict.advance(StartupPhase.ATTACH)
        assertEquals(listOf("after"), log)
    }

    @Test fun listenerMayRegisterAnother() {
        timeline.on(StartupPhase.ATTACH, "o") { timeline.on(StartupPhase.CRITICAL, "o") { log += "nested" } }
        timeline.advance(StartupPhase.CRITICAL)
        assertEquals(listOf("nested"), log)
    }
}
