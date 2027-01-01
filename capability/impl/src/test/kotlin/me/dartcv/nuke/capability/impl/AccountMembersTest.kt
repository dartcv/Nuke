package me.dartcv.nuke.capability.impl

import me.dartcv.nuke.generated.query.GeneratedQueries
import me.dartcv.nuke.host.service.AccountMembers
import me.dartcv.nuke.query.QueryEntry
import me.dartcv.nuke.query.QueryStatus
import me.dartcv.nuke.query.QueryStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

class AccountMembersTest {
    object Kernel {
        @JvmStatic fun isReady(): Boolean = true
        @JvmStatic fun loginInfo(): Map<String, String> = emptyMap()
    }

    private val store = QueryStore(GeneratedQueries.nodes, javaClass.classLoader!!)
    private val kernel = "L${Kernel::class.java.name.replace('.', '/')};"
    private val fake = "L${FakeDatabase::class.java.name.replace('.', '/')}"
    private val found = mapOf(
        "account.IsReady" to "$kernel->isReady()Z",
        "account.LoginInfo" to "$kernel->loginInfo()Ljava/util/Map;",
        "account.Storages" to "$fake;->storages()$fake\$Storages;",
        "account.Database" to "$fake\$Storages;->database:$fake\$Database;",
        "account.Select" to "$fake\$Database;->select(Ljava/lang/String;[Ljava/lang/String;I)Landroid/database/Cursor;",
    )

    @Before fun reset() = FakeDatabase.reset()

    private fun members(results: Map<String, String>): AccountMembers? {
        val versions = GeneratedQueries.nodes.associate { it.id to it.query.version }
        store.publish(results.mapValues { (id, descriptor) -> QueryEntry(versions.getValue(id), QueryStatus.OK, listOf(descriptor)) })
        return accountMembers(store)
    }

    @Test fun nothingUntilAllOfItIsFound() {
        assertNull(accountMembers(store))
        for (missing in found.keys) assertNull(missing, members(found - missing))
    }

    @Test fun eachPartInItsPlace() {
        val members = members(found)!!
        assertEquals("isReady" to "loginInfo", members.isReady.name to members.loginInfo.name)
        FakeDatabase.tables["img_flag"] = listOf(listOf("https://a"))
        assertEquals(listOf("https://a"), members.database.select("select reserved2 from img_flag where username = ?", "x") { it.getString(0) })
    }
}
