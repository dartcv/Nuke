package me.dartcv.nuke.capability.spec.account

import me.dartcv.nuke.capability.Capability
import me.dartcv.nuke.capability.CapabilitySpec
import me.dartcv.nuke.capability.Doc
import me.dartcv.nuke.capability.Model
import me.dartcv.nuke.capability.Risk

@CapabilitySpec(id = "account.get", risk = Risk.READ, summary = "Tells which WeChat account is logged in.")
object GetAccount : Capability<Unit, GetAccount.Response> {
    @Model
    data class Response(
        @Doc("The account's wxid, not the WeChat ID that people see.") val uid: String,
        @Doc("Null when WeChat has none.") val nickname: String?,
    )
}
