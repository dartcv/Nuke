package me.dartcv.nuke.feature.api.runtime

import me.dartcv.nuke.capability.Capability
import me.dartcv.nuke.capability.Event
import me.dartcv.nuke.capability.client.Call
import me.dartcv.nuke.capability.client.CallOptions
import me.dartcv.nuke.capability.client.CapResult
import me.dartcv.nuke.capability.client.CapabilityClient
import me.dartcv.nuke.capability.client.EventSubscription
import me.dartcv.nuke.feature.api.FeatureDescriptor
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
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

class FeatureContractsTest {
    private object Send : Capability<String, String>
    private object Got : Event<String>
    private object Undeclared : Capability<String, String>

    private val failures = mutableListOf<Pair<String, FailurePhase>>()
    private val listeners = mutableListOf<(Any) -> Unit>()
    private val callbacks = mutableListOf<(CapResult<Any>) -> Unit>()
    private val locks = HashMap<String, ContractState>()
    private val clients = mutableListOf<Pair<String, Set<String>>>()
    private val contracts = object : ContractAccess {
        override fun state(id: String): ContractState = locks[id] ?: ContractState.AVAILABLE

        override fun idOf(contract: Any): String? = mapOf(Send to "x.send", Got to "x.got", Undeclared to "x.undeclared")[contract]

        override fun clientFor(featureId: String, declared: Set<String>) = object : CapabilityClient {
            init {
                clients += featureId to declared
            }

            @Suppress("UNCHECKED_CAST")
            override fun <Q : Any, R : Any> newCall(capability: Capability<Q, R>, request: Q, options: CallOptions): Call<R> = object : Call<R> {
                override fun execute(): CapResult<R> = CapResult.Ok(request as R)
                override fun enqueue(callback: (CapResult<R>) -> Unit) {
                    callbacks += callback as (CapResult<Any>) -> Unit
                }
                override fun cancel() = Unit
            }

            @Suppress("UNCHECKED_CAST")
            override fun <E : Any> subscribe(event: Event<E>, listener: (E) -> Unit): EventSubscription {
                val callback = listener as (Any) -> Unit
                listeners += callback
                return EventSubscription {
                    cancels++
                    listeners -= callback
                }
            }
        }
    }

    private lateinit var scope: FeatureScope
    private var installs = 0
    private var cancels = 0
    private var body: (FeatureScope) -> Unit = {}
    private val entry = object : FeatureEntry {
        override fun FeatureScope.install() {
            installs++
            this@FeatureContractsTest.scope = this
            body(this)
        }
    }

    private fun manager(required: List<String> = emptyList(), optional: List<String> = emptyList(), hot: Boolean = true): FeatureManager {
        val d = FeatureDescriptor(
            "a.x", Category.OTHER, Stage.EARLY, listOf(ProcessKind.MAIN), hot, emptyList(), { entry }, { emptyList() },
            requiredContracts = required, optionalContracts = optional,
        )
        val config = ModuleConfig(1, emptyMap(), mapOf("a.x" to FeatureSettings(true, emptyMap())))
        return FeatureManager(
            listOf(d), ProcessKind.MAIN, false, { CountingHooks() }, { config }, QueryStore(emptyList(), javaClass.classLoader!!),
            contracts, NoSurroundings, { id, phase, _ -> failures += id to phase },
        )
    }

    private fun locked(vararg reasons: LockReason, pending: Boolean = false) = ContractState(reasons.toList(), pending)

    @Test fun aLockedCapabilityLocksTheFeatureWithItsReasons() {
        val chain = arrayOf(LockReason(LockKind.CAPABILITY, "x.send", null), LockReason(LockKind.QUERY, "q.X", "NOT_FOUND"))
        locks["x.send"] = locked(*chain)
        locks["x.got"] = locked(LockReason(LockKind.EVENT, "x.got", null), pending = true)
        val m = manager(required = listOf("x.got", "x.send"))
        m.install(Stage.EARLY)
        val state = m.state("a.x")
        assertEquals("a failure tells more than a wait", FeatureStatus.LOCKED_DEPENDENCY to chain.toList(), state.status to state.reasons)
        assertFalse(state.installed || state.restartRequired)
        locks -= "x.send"
        assertEquals(FeatureStatus.PENDING, m.state("a.x").status)
        locks.clear()
        m.dependenciesChanged()
        assertEquals(1, installs)
        assertTrue(m.state("a.x").installed)
    }

    @Test fun aCapabilityLockedLaterStopsTheFeature() {
        body = { it.events.subscribe(Got) {} }
        val m = manager(required = listOf("x.send", "x.got"))
        m.install(Stage.EARLY)
        assertEquals(listOf("a.x" to setOf("x.send", "x.got")), clients)
        assertEquals(1, listeners.size)
        locks["x.send"] = locked(LockReason(LockKind.FAILURE, "x.send", null))
        m.dependenciesChanged()
        assertFalse(m.state("a.x").installed)
        assertTrue("closing the scope ends its subscriptions", listeners.isEmpty())
        assertEquals(emptyList<Any>(), failures)
    }

    @Test fun aCancelledSubscriptionIsForgotten() {
        body = { it.events.subscribe(Got) {}.cancel() }
        val m = manager(required = listOf("x.got"))
        m.install(Stage.EARLY)
        m.callbackFailed("a.x")
        assertEquals(1, cancels)
    }

    @Test fun aClosedScopeMakesNoCallsAndHearsNoResults() {
        var results = 0
        body = { it.caps.newCall(Send, "a").enqueue { results++ } }
        val m = manager(required = listOf("x.send"))
        m.install(Stage.EARLY)
        callbacks[0](CapResult.Ok("a"))
        m.callbackFailed("a.x")
        callbacks[0](CapResult.Ok("a"))
        assertEquals(1, results)
        assertThrows(IllegalStateException::class.java) { scope.caps.newCall(Send, "a") }
        assertThrows(IllegalStateException::class.java) { scope.events.subscribe(Got) {} }
    }

    /** Another thread may close the scope while a listener or a result is being handled; that is no failure. */
    @Test fun closingDuringACallbackIsNotAFailure() {
        lateinit var m: FeatureManager
        body = { s ->
            s.events.subscribe(Got) {
                m.callbackFailed("a.x")
                s.caps.newCall(Send, it)
            }
        }
        m = manager(required = listOf("x.send", "x.got"))
        m.install(Stage.EARLY)
        val listener = listeners.single()
        listener("a")
        listener("late")
    }

    @Test fun otherFailuresOfAListenerStay() {
        body = { it.events.subscribe(Got) { error("broken") } }
        manager(required = listOf("x.got")).install(Stage.EARLY)
        assertThrows(IllegalStateException::class.java) { listeners.single()("a") }
    }

    @Test fun optionalContractsAreAskedFor() {
        locks["x.got"] = locked(LockReason(LockKind.EVENT, "x.got", null))
        val seen = mutableListOf<Boolean>()
        body = { seen += listOf(it.isAvailable(Send), it.isAvailable(Got)) }
        val m = manager(optional = listOf("x.send", "x.got"), hot = false)
        m.install(Stage.EARLY)
        assertEquals(listOf(true, false), seen)
        assertThrows(IllegalArgumentException::class.java) { scope.isAvailable(Undeclared) }
        assertFalse(m.state("a.x").restartRequired)
        locks.clear()
        assertTrue("the event could be heard after a restart", m.state("a.x").restartRequired)
    }
}
