package me.dartcv.nuke.host.service

import android.database.Cursor
import me.dartcv.nuke.host.reflect.Members
import java.lang.reflect.Field
import java.lang.reflect.Method

/**
 * WeChat's main database, with the contacts, groups and pictures of the account that is logged in. The static [storages] gives
 * the storages of that account, [database] is the field with their database and [query] the database's method for any SELECT.
 */
class HostDatabase(private val storages: Method, private val database: Field, private val query: Method) {
    /**
     * What [read] makes of each row; null while the account has no database. Throws when WeChat cannot run [sql], which has a ?
     * for each of the [arguments]. Any thread, but a long list belongs on a worker.
     */
    fun <T> select(sql: String, vararg arguments: String, read: (Cursor) -> T): List<T>? {
        val host = Members.invoke(storages, null)?.let(database::get) ?: return null
        val cursor = checkNotNull(Members.invoke(query, host, sql, arguments, ORDINARY) as Cursor?) { "WeChat's database gave no cursor" }
        return cursor.use {
            // WeChat catches the errors of its database, a closed one included, and gives a cursor without columns.
            check(it.columnCount > 0) { "WeChat's database refused a query" }
            buildList { while (it.moveToNext()) add(read(it)) }
        }
    }

    private companion object {
        /** The kind of cursor that Android has too, which reads its rows as they are needed. */
        const val ORDINARY = 0
    }
}
