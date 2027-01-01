package me.dartcv.nuke.feature.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MarkdownPartsTest {
    /** The text as it is shown, and the looks with what they are on. */
    private fun render(text: String): String {
        val parts = MarkdownParts.of(text) ?: return text
        val shown = StringBuilder(text)
        for (edit in parts.edits.asReversed()) shown.replace(edit.range.first, edit.range.last + 1, edit.text)
        return "$shown | " + parts.styles.joinToString { "${it.style}=${text.substring(it.range)}" }
    }

    @Test fun partsOfALine() {
        assertEquals("这是重点内容 | BOLD=重点", render("这是**重点**内容"))
        assertEquals("a b c | BOLD=b, ITALIC=c", render("a __b__ *c*"))
        assertEquals("both | BOLD=both, ITALIC=both", render("***both***"))
        assertEquals("old new | STRIKE=old", render("~~old~~ new"))
        assertEquals("run a*b*c | CODE=a*b*c", render("run `a*b*c`"))
        assertEquals("see here (https://a.b/_c_) | ", render("see [here](https://a.b/_c_)"))
    }

    @Test fun linesOfTheirOwn() {
        assertEquals("Title\nSmall | HEADING_1=Title, HEADING_3=Small", render("# Title\n#### Small"))
        assertEquals("• one\n  • two | BOLD=two", render("- one\n  * **two**"))
        assertEquals("x\nval a = **b**\ny | CODE_BLOCK=val a = **b**", render("x\n```kotlin\nval a = **b**\n```\ny").replace("\n\n", "\n"))
    }

    @Test fun whatPeopleWriteAnywayStays() {
        for (text in listOf(
            "2*3*4=24", "(*^_^*)", "snake_case_name", "好的~~明天见~~", "哈哈~~~", "****", "https://a.b/_c_d_", "#话题# 你好", "-1", "```", "a * b * c",
            "[微笑][微笑]", "C:\\a_b_c",
        )) assertNull(text, MarkdownParts.of(text))
    }

    @Test fun noPlaceIsEditedTwice() {
        val parts = MarkdownParts.of("# **a** `b` [*c*](https://d.e) ~~f~~\n* *g*")!!
        val places = parts.edits.flatMap { it.range }
        assertEquals(places.distinct(), places)
    }
}
