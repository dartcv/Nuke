package checks

import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element
import org.xml.sax.InputSource
import java.io.StringReader

data class StringEntry(val key: String, val text: String, val translatable: Boolean, val formatted: Boolean)

/** [otherElements] lists every non-`<string>` resource as "element:name", for example "plurals:count". */
data class ParsedValues(val strings: List<StringEntry>, val otherElements: List<String>)

object StringsXml {
    /** Parses one values XML file. Text is the element's textContent, without Android unescaping. */
    fun parse(xml: String, source: String): ParsedValues {
        val factory = DocumentBuilderFactory.newInstance().apply {
            setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
            isExpandEntityReferences = false
            isXIncludeAware = false
        }
        val document = try {
            factory.newDocumentBuilder().apply { setErrorHandler(null) }.parse(InputSource(StringReader(xml)))
        } catch (e: Exception) {
            throw IllegalArgumentException("Cannot parse $source: ${e.message}", e)
        }
        val strings = mutableListOf<StringEntry>()
        val others = mutableListOf<String>()
        val children = document.documentElement.childNodes
        for (i in 0 until children.length) {
            val element = children.item(i) as? Element ?: continue
            val name = element.getAttribute("name")
            if (element.tagName == "string") {
                strings += StringEntry(
                    key = name,
                    text = element.textContent,
                    translatable = element.getAttribute("translatable") != "false",
                    formatted = element.getAttribute("formatted") != "false",
                )
            } else {
                others += "${element.tagName}:$name"
            }
        }
        return ParsedValues(strings, others)
    }
}
