package me.dartcv.nuke.feature.message

import me.dartcv.nuke.capability.model.Peer
import me.dartcv.nuke.capability.model.PeerType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SecretTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun opensWhatTheOtherSideSealed() {
        val sealed = Secret("correct horse").seal("h\u00e9llo")
        assertTrue(Secret.isSealed(sealed))
        assertEquals("h\u00e9llo", Secret("correct horse").open(" $sealed\n"))
        assertNull("another passphrase", Secret("correct horsf").open(sealed))
    }

    @Test fun refusesWhatWasChanged() {
        val secret = Secret("correct horse")
        val sealed = secret.seal("hello")
        val last = sealed.last()
        assertNull(secret.open(sealed.dropLast(3) + (if (last == 'A') "BBB" else "AAA")))
        for (broken in listOf(Secret.START, Secret.START + "AAAA", Secret.START + "!", "")) assertNull(broken, secret.open(broken))
    }

    @Test fun sealsTheSameTextDifferently() {
        val secret = Secret("correct horse")
        assertNotEquals(secret.seal("hello"), secret.seal("hello"))
    }

    @Test fun keepsAPassphraseForEachChat() {
        val (one, other) = listOf("wxid_a", "wxid_b").map { Peer(PeerType.FRIEND, it) }
        Secure.Secrets(folder.root).set(one, "correct horse")
        val later = Secure.Secrets(folder.root)
        assertEquals("hello", later.of(one)?.open(Secret("correct horse").seal("hello")))
        assertNull(later.of(other))
        assertTrue(folder.root.list().orEmpty().none { "wxid" in it })
    }
}
