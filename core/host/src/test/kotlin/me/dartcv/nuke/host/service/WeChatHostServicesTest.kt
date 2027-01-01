package me.dartcv.nuke.host.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

class WeChatHostServicesTest {
    private val services = WeChatHostServices(FakeKernel::members)
    private val login = mapOf("login_weixin_username" to "wxid_a", "login_user_name" to "someone", "last_login_nick_name" to "Nick")

    @Before fun loggedIn() {
        FakeKernel.ready = { true }
        FakeKernel.info = { login }
        FakeKernel.answer { _, _, _ -> rows() }
    }

    @Test fun theAccountWithItsPictures() {
        FakeKernel.answer { _, arguments, _ -> if (arguments.toList() == listOf("wxid_a")) rows(listOf("https://small", "https://big")) else rows() }
        assertEquals("wxid_a", services.uid())
        assertEquals(Account("wxid_a", "Nick", listOf("https://small", "https://big")), services.account())
    }

    @Test fun whatWeChatDoesNotHave() {
        FakeKernel.info = { login + ("last_login_nick_name" to "") }
        for (row in listOf(listOf(null, ""), listOf(" ", null))) {
            FakeKernel.answer { _, _, _ -> rows(row) }
            assertEquals(Account("wxid_a", null, emptyList()), services.account())
        }
        FakeKernel.answer { _, _, _ -> rows(listOf("https://a", "https://a")) }
        assertEquals(listOf("https://a"), services.account()!!.avatarUrls)
    }

    @Test fun nobodyIsLoggedIn() {
        FakeKernel.ready = { false }
        FakeKernel.info = { error("WeChat has no storages now") }
        assertNull(services.uid())
        assertNull(services.account())
        FakeKernel.ready = { true }
        FakeKernel.info = { login + ("login_weixin_username" to "") }
        assertNull(services.uid())
        assertNull(services.account())
    }

    @Test fun anotherAccountIsSeenAtOnce() {
        services.uid()
        FakeKernel.info = { mapOf("login_weixin_username" to "wxid_b") }
        assertEquals("wxid_b", services.uid())
    }

    @Test fun whatWeChatThrowsWhileItStartsIsNoAnswer() {
        FakeKernel.ready = { throw AssertionError("Kernel not initialized by MMApplication!") }
        assertNull(services.uid())
        FakeKernel.ready = { true }
        FakeKernel.info = { error("account not ready") }
        assertNull(services.account())
    }

    @Test fun theNameWithoutThePictures() {
        val bare = Account("wxid_a", "Nick", emptyList())
        FakeKernel.answer { _, _, _ -> rows(columns = 0) }
        assertEquals(bare, services.account())
        FakeKernel.storages = { throw AssertionError("mCoreStorage not initialized!") }
        assertEquals(bare, services.account())
        FakeKernel.storages = { null }
        assertEquals(bare, services.account())
    }

    @Test fun nothingUntilTheMembersAreFound() {
        var found: AccountMembers? = null
        val waiting = WeChatHostServices { found }
        assertNull(waiting.uid())
        assertNull(waiting.account())
        found = FakeKernel.members()
        assertEquals("wxid_a", waiting.uid())
    }
}
