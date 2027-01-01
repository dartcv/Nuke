package me.dartcv.nuke.host.service

import android.database.Cursor
import java.lang.reflect.Proxy

/** Rows as WeChat's database gives them. Android's own cursors are empty stubs in a unit test. */
fun rows(vararg rows: List<String?>, columns: Int = 2, closed: () -> Unit = {}): Cursor {
    var at = -1
    return Proxy.newProxyInstance(Cursor::class.java.classLoader, arrayOf(Cursor::class.java)) { _, method, arguments ->
        when (method.name) {
            "getColumnCount" -> columns
            "moveToNext" -> ++at < rows.size
            "getString" -> rows[at][arguments[0] as Int]
            "close" -> closed()
            else -> error("unused: ${method.name}")
        }
    } as Cursor
}

/** In the place of WeChat's classes, whose names are obfuscated. */
object FakeKernel {
    class Database(private val answer: (String, Array<String>, Int) -> Cursor?) {
        fun query(sql: String, arguments: Array<String>, type: Int): Cursor? = answer(sql, arguments, type)
    }

    class Storages(@JvmField val database: Database?)

    var ready: () -> Boolean = { true }
    var info: () -> Map<String, Any?> = { emptyMap() }
    var storages: () -> Storages? = { null }

    @JvmStatic fun isReady(): Boolean = ready()
    @JvmStatic fun loginInfo(): Map<String, Any?> = info()
    @JvmStatic fun storagesOfAccount(): Storages? = storages()

    fun answer(answer: (String, Array<String>, Int) -> Cursor?) {
        storages = { Storages(Database(answer)) }
    }

    fun database() = HostDatabase(
        FakeKernel::class.java.getMethod("storagesOfAccount"), Storages::class.java.getField("database"),
        Database::class.java.declaredMethods.single { it.name == "query" },
    )

    fun members() = AccountMembers(FakeKernel::class.java.getMethod("isReady"), FakeKernel::class.java.getMethod("loginInfo"), database())
}
