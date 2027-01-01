package me.dartcv.nuke.host.service

import org.w3c.dom.Element
import org.xml.sax.InputSource
import org.xml.sax.SAXException
import java.io.StringReader
import javax.xml.parsers.DocumentBuilderFactory

/** The XML that most messages other than texts have as their content; null when it is none. */
fun StoredMessage.parseXml(): Element? = parseXml(body)

/** Whoever sent the [content] may have written it, so one with definitions of its own, which could grow without end, is not read. */
fun parseXml(content: String): Element? {
    val text = content.trimStart()
    if (!text.startsWith("<") || "<!DOCTYPE" in text) return null
    return try {
        DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(InputSource(StringReader(text))).documentElement
    } catch (_: SAXException) {
        null
    }
}
