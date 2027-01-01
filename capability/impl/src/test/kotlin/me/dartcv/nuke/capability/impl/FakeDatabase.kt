package me.dartcv.nuke.capability.impl

import android.database.Cursor
import me.dartcv.nuke.query.Query
import me.dartcv.nuke.query.defs.AccountQueries
import java.lang.reflect.Proxy

/** WeChat's database: tables by name, with the rows as the module's queries name their columns. */
object FakeDatabase {
    class Database {
        fun select(sql: String, arguments: Array<String>, type: Int): Cursor {
            asked += sql to arguments.toList()
            return cursor(checkNotNull(tables[sql.substringAfter(" from ").substringBefore(' ')]) { "No table for: $sql" })
        }
    }

    class Storages(@JvmField val database: Database?)

    val tables = mutableMapOf<String, List<List<Any?>>>()
    val asked = mutableListOf<Pair<String, List<String>>>()
    var isOpen = true

    @JvmStatic fun storages(): Storages = Storages(if (isOpen) Database() else null)

    /** For handlers that ask [FakeHost] about the account; those of the login are found and not used. */
    val queries: Map<Query, Any> = mapOf(
        AccountQueries.IsReady to methodOf(FakeDatabase::class.java, "storages"),
        AccountQueries.LoginInfo to methodOf(FakeDatabase::class.java, "storages"),
        AccountQueries.Storages to methodOf(FakeDatabase::class.java, "storages"),
        AccountQueries.Database to Storages::class.java.getField("database"),
        AccountQueries.Select to methodOf(Database::class.java, "select"),
    )

    fun reset() {
        tables.clear()
        asked.clear()
        isOpen = true
        tables["rcontact"] = emptyList()
        tables["chatroom"] = emptyList()
    }

    /** Android's own cursors are empty stubs in a unit test. */
    private fun cursor(rows: List<List<Any?>>): Cursor {
        var at = -1
        return Proxy.newProxyInstance(Cursor::class.java.classLoader, arrayOf(Cursor::class.java)) { _, method, arguments ->
            when (method.name) {
                "getColumnCount" -> 1
                "moveToNext" -> ++at < rows.size
                "getString" -> rows[at][arguments[0] as Int]
                "getLong" -> rows[at][arguments[0] as Int]?.toString()?.toLong() ?: 0L
                "getBlob" -> rows[at][arguments[0] as Int].let { if (it is String) it.toByteArray(Charsets.ISO_8859_1) else it }
                "getInt" -> rows[at][arguments[0] as Int] as Int? ?: 0
                "close" -> null
                else -> error("unused: ${method.name}")
            }
        } as Cursor
    }
}
