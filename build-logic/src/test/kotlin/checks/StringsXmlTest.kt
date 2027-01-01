package checks

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Test

class StringsXmlTest {
    private val xml = """
        <?xml version="1.0" encoding="utf-8"?>
        <resources xmlns:tools="http://schemas.android.com/tools" tools:locale="zh">
            <string name="app_name" translatable="false">Nuke</string>
            <string name="greeting">你好，%1${'$'}s</string>
            <string name="quote">It\'s \"ok\"</string>
            <string name="raw" formatted="false">100%</string>
        </resources>
    """.trimIndent()

    @Test fun parsesKeysAndAttributes() {
        val v = StringsXml.parse(xml, "values/strings.xml")
        assertEquals(listOf("app_name", "greeting", "quote", "raw"), v.strings.map { it.key })
        assertFalse(v.strings[0].translatable)
        assertFalse(v.strings[3].formatted)
        assertEquals("你好，%1\$s", v.strings[1].text)
    }

    @Test fun crlfInputParsesTheSame() =
        assertEquals(StringsXml.parse(xml, "a").strings, StringsXml.parse(xml.replace("\n", "\r\n"), "a").strings)

    @Test fun reportsPluralsAndArrays() = assertEquals(listOf("plurals:n", "string-array:a"), StringsXml.parse(
        "<resources><plurals name=\"n\"><item quantity=\"other\">x</item></plurals><string-array name=\"a\"/></resources>", "x").otherElements)

    @Test fun rejectsDoctype() {
        assertThrows(Exception::class.java) { StringsXml.parse("<!DOCTYPE r [<!ENTITY e \"x\">]><resources/>", "x") }
    }
}
