package android.content

/** The one of the tests' android.jar has no content, and is final. */
class ContentValues(private vararg val values: Pair<String, Any>) {
    fun getAsLong(key: String): Long? = (values.toMap()[key] as Number?)?.toLong()

    fun getAsInteger(key: String): Int? = getAsLong(key)?.toInt()
}
