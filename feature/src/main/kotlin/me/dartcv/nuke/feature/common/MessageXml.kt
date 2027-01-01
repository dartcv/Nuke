package me.dartcv.nuke.feature.common

import me.dartcv.nuke.host.service.StoredMessage
import me.dartcv.nuke.host.service.parseXml
import org.w3c.dom.Element

/** See [parseXml]. */
internal val StoredMessage.xml: Element? get() = parseXml()

/** The element that one gets to by [path] below this one, always by the first of a name. */
internal fun Element.at(vararg path: String): Element? = path.fold(this as Element?) { parent, name ->
    generateSequence(parent?.firstChild) { it.nextSibling }.firstOrNull { it is Element && it.tagName == name } as Element?
}

/** The text there, without the space around it; empty when there is none. */
internal fun Element.textAt(vararg path: String): String = at(*path)?.textContent?.trim().orEmpty()
