package me.dartcv.nuke.feature.api.runtime

import me.dartcv.nuke.runtime.hook.AfterFrame
import me.dartcv.nuke.runtime.hook.BeforeFrame
import me.dartcv.nuke.runtime.hook.CallFrame
import me.dartcv.nuke.runtime.hook.HookCapability
import me.dartcv.nuke.runtime.hook.HookService
import me.dartcv.nuke.runtime.hook.InterceptFrame
import me.dartcv.nuke.runtime.hook.Outcome
import me.dartcv.nuke.runtime.hook.Subscription
import java.lang.reflect.Executable

internal class CountingHooks : HookService {
    var active = 0

    private fun subscribe() = object : Subscription {
        private var removed = false
        override val owner = "test"

        init {
            active++
        }

        override fun unsubscribe() {
            if (!removed) active--
            removed = true
        }
    }

    override fun before(target: Executable, priority: Int, callback: BeforeFrame.() -> Unit): Subscription = subscribe()
    override fun after(target: Executable, priority: Int, callback: AfterFrame.() -> Unit): Subscription = subscribe()
    override fun replace(target: Executable, callback: CallFrame.() -> Outcome): Subscription = subscribe()
    override fun intercept(target: Executable, callback: InterceptFrame.() -> Outcome): Subscription = subscribe()
    override fun supports(capability: HookCapability) = false
}
