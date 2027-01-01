package me.dartcv.nuke.feature.chat

import org.junit.Assert.assertEquals
import org.junit.Test

class RedirectDownloadTest {
    @Test fun nameComesFromTitleAndFileExt() {
        val xml = "<msg><appmsg><title>report.pdf</title><appattach><fileext>pdf</fileext></appattach></appmsg></msg>"
        assertEquals("report.pdf", attachmentName(xml, null))
        val other = "<msg><appmsg><title>report</title><fileext>pdf</fileext></appmsg></msg>"
        assertEquals("report.pdf", attachmentName(other, "/old/path.bin"))
        val attr = "<msg><appmsg title=\"A &amp; B\"/></msg>"
        assertEquals("A & B", attachmentName(attr, null))
    }

    @Test fun fallbackUsesOldFileName() {
        assertEquals("notes.docx", attachmentName("<msg/>", "/storage/old/notes.docx"))
    }
}
