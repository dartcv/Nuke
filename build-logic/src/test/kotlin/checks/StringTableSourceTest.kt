package checks

import org.junit.Assert.assertTrue
import org.junit.Test

class StringTableSourceTest {
    @Test fun keysAreSortedAndReferencedById() {
        val s = StringTableSource.kotlin(listOf("module_description", "app_name"))
        assertTrue(s, s.contains("arrayOf(\"app_name\", \"module_description\")"))
        assertTrue(s, s.contains("intArrayOf(R.string.app_name, R.string.module_description)"))
        assertTrue(s, s.contains("package me.dartcv.nuke.i18n"))
    }
}
