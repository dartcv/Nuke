package me.dartcv.nuke.feature.moments

import me.dartcv.nuke.feature.FakeScope
import me.dartcv.nuke.query.defs.MomentsActionQueries
import me.dartcv.nuke.query.defs.MomentsUploadQueries
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

/** The features that change what the user publishes. */
class PublishingTest {
    @Suppress("unused")
    class NewPost {
        fun appId(id: String) = apply { log += "id $id" }
        fun appName(name: String) = apply { log += "name $name" }
        fun commit() = 1
    }

    @Suppress("unused", "UNUSED_PARAMETER")
    object Pictures {
        @JvmStatic fun make(folder: String, from: String, name: String): Boolean = true
        @JvmStatic fun convert(from: String, to: String): Boolean = true.also { log += "$from to $to" }
        @JvmStatic fun isConverted(path: String): Boolean = isConverted
    }

    private fun method(type: Class<*>, name: String) = type.declaredMethods.single { it.name == name }

    @Before fun reset() {
        log.clear()
        isConverted = true
    }

    @Test
    fun onlyWhatTheUserTypedChangesTheSource() {
        val commit = method(NewPost::class.java, "commit")
        val scope = FakeScope(
            mapOf(
                MomentsActionQueries.Publish to commit,
                MomentsActionQueries.SetAppId to method(NewPost::class.java, "appId"),
                MomentsActionQueries.SetAppName to method(NewPost::class.java, "appName"),
            ),
        ).install(SourceApp)
        scope.call(commit, receiver = NewPost())
        assertEquals(emptyList<String>(), log)
        scope.values[SourceApp.name] = " A phone "
        scope.call(commit, receiver = NewPost())
        scope.values[SourceApp.appId] = "wx1"
        scope.call(commit, receiver = NewPost())
        assertEquals(listOf("name A phone", "id wx1", "name A phone"), log)
    }

    @Test
    fun aPictureIsConvertedInItsFullSize() {
        val make = method(Pictures::class.java, "make")
        val scope = FakeScope(
            mapOf(
                MomentsUploadQueries.MakePicture to make,
                MomentsUploadQueries.Convert to method(Pictures::class.java, "convert"),
                MomentsUploadQueries.IsConverted to method(Pictures::class.java, "isConverted"),
            ),
        ).install(UploadOriginals)
        assertEquals(true, scope.call(make, "/cache/", "/sdcard/a.jpg", "pic_1") { true })
        assertEquals(listOf("/sdcard/a.jpg to /cache/pic_1"), log)
        assertEquals("WeChat could not read it", false, scope.call(make, "/cache/", "/sdcard/b.jpg", "pic_2") { false })
        isConverted = false
        scope.call(make, "/cache/", "/sdcard/c.jpg", "pic_3") { true }
        assertEquals(1, log.size)
    }

    private companion object {
        val log = ArrayList<String>()
        var isConverted = true
    }
}
