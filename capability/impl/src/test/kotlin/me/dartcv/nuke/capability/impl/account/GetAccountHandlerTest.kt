package me.dartcv.nuke.capability.impl.account

import me.dartcv.nuke.capability.impl.FakeContext
import me.dartcv.nuke.capability.impl.FakeHost
import me.dartcv.nuke.capability.impl.RecordingReply
import me.dartcv.nuke.capability.spec.account.GetAccount
import me.dartcv.nuke.host.service.Account
import org.junit.Assert.assertEquals
import org.junit.Test

class GetAccountHandlerTest {
    private fun ask(account: Account?): RecordingReply<GetAccount.Response> =
        RecordingReply<GetAccount.Response>().also { GetAccountHandler(FakeHost(account)).handle(FakeContext(), Unit, it) }

    @Test fun tellsTheAccount() = assertEquals(GetAccount.Response("wxid_a", "Nick"), ask(Account("wxid_a", "Nick", listOf("https://a"))).value)

    @Test fun withoutALoginTheCallerMayAskAgain() = assertEquals(listOf("NOT_READY true"), ask(null).log)
}
