package me.dartcv.nuke.capability.spec.moments

import me.dartcv.nuke.capability.Capability
import me.dartcv.nuke.capability.CapabilitySpec
import me.dartcv.nuke.capability.Risk

@CapabilitySpec(
    id = "moments.refresh", risk = Risk.READ, timeoutMs = 30_000,
    summary = "Have WeChat load the newest posts of Moments, which moments.list has afterwards. Nobody sees it.",
)
object RefreshPosts : Capability<Unit, Unit>
