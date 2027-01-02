package me.dartcv.nuke.host.ui

import android.app.Activity
import android.content.ClipData
import android.content.Intent
import android.net.Place
import android.net.Uri
import me.dartcv.nuke.runtime.hook.HookService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.File
import java.io.IOException
import java.lang.reflect.Proxy
import java.nio.file.Files

class FilePickerTest {
    private open class Base : Activity() {
        override fun onActivityResult(request: Int, result: Int, data: Intent?) = Unit
        fun onActivityResult(request: Int) = Unit
    }
    private class Page : Base()

    private val folder: File = Files.createTempDirectory("picker").toFile()
    private val hooks = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(HookService::class.java)) { _, _, _ -> null } as HookService
    private val picker = FilePicker(hooks, folder) { it() }

    @Test fun theLastFileIsKept() {
        picker.keep("one".byteInputStream(), "a.b.mp3", 3)
        val kept = picker.keep("two".byteInputStream(), "x.p/n:g", 3)
        assertEquals(listOf("picked.png" to "two"), folder.listFiles()!!.map { it.name to it.readText() })
        assertEquals("picked.png", kept.name)
        assertEquals(listOf("picked", "picked", "picked.abcdefgh"), listOf(null, "none", "x.abcdefghi").map { picker.keep("".byteInputStream(), it, 3).name })
    }

    /** The user has chosen so many files; none of them can be read here. */
    private class Chosen(private val count: Int) : Intent() {
        override fun getData(): Uri? = Place.takeIf { count == 1 }
        override fun getClipData(): ClipData? = if (count < 2) null else object : ClipData("", arrayOf(), Item("")) {
            override fun getItemCount() = count
            override fun getItemAt(index: Int) = object : Item("") {
                override fun getUri(): Uri = Place
            }
        }
    }

    private fun answers(count: Int): List<String> {
        val heard = ArrayList<String>()
        var code = 0
        val activity = object : Activity() {
            override fun startActivityForResult(intent: Intent?, requestCode: Int) { code = requestCode }
        }
        picker.pickMany(activity, "image/*", 3, { heard += it.javaClass.simpleName }) { heard += "done" }
        picker.take(code, Activity.RESULT_OK, Chosen(count), activity)
        return heard
    }

    @Test fun eachOfSeveralFilesIsHeardOf() {
        assertEquals(listOf("Failed", "Failed", "Failed", "done"), answers(3))
        assertEquals(listOf("Failed", "done"), answers(1))
        assertEquals(listOf("Cancelled", "done"), answers(0))
    }

    @Test fun largeFilesAreRefused() {
        assertThrows(IOException::class.java) { picker.keep("four".byteInputStream(), null, 3) }
    }

    @Test fun theFirstToHearIsWatched() {
        assertEquals(Base::class.java, FilePicker.answerOf(Page::class.java).declaringClass)
        assertEquals(3, FilePicker.answerOf(Page::class.java).parameterCount)
        assertEquals(Activity::class.java, FilePicker.answerOf(Activity::class.java).declaringClass)
    }
}
