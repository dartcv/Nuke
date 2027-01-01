package me.dartcv.nuke.feature.payment

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.security.GeneralSecurityException
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

class PasswordVaultTest {
    @get:Rule val folder = TemporaryFolder()

    private val key = object : VaultKey {
        var current: SecretKey? = null
        override fun create(): SecretKey = KeyGenerator.getInstance("AES").generateKey().also { current = it }
        override fun find() = current
        override fun delete() = Unit.also { current = null }
    }
    private val file by lazy { folder.root.resolve("password") }
    private val vault by lazy { PasswordVault(file, key) }

    private fun keep(account: String = "me") = vault.save(account, "135790".toByteArray(), vault.toSave())

    @Test fun givesBackWhatItKeptButNeverWritesIt() {
        keep()
        assertEquals("135790", vault.open("me", vault.toOpen("me")!!).decodeToString())
        assertFalse("135790" in file.readText())
        assertNull("the password of another account", vault.toOpen("other"))
    }

    @Test fun forgetsWhatNothingCanReadAnyMore() {
        keep()
        key.current = null
        assertThrows(GeneralSecurityException::class.java) { vault.toOpen("me") }
        assertFalse(file.exists())
        assertNull(vault.toOpen("me"))
    }

    @Test fun aNewPasswordThatWasNotUnlockedLeavesNoOldOne() {
        keep()
        vault.toSave()
        assertNull(vault.toOpen("me"))
        keep()
        vault.forget()
        assertNull(vault.toOpen("me"))
    }

    @Test fun aDamagedFileIsNone() {
        file.writeText("{")
        assertNull(vault.toOpen("me"))
    }
}
