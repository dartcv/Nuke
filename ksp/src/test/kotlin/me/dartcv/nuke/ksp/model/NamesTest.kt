package me.dartcv.nuke.ksp.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NamesTest {
    @Test fun optionKeys() {
        assertEquals("mode", Names.optionKey("mode"))
        assertEquals("auto_read_mode", Names.optionKey("autoReadMode"))
        assertEquals("max_url_count", Names.optionKey("maxURLCount"))
        assertEquals("top10_peers", Names.optionKey("top10Peers"))
    }

    @Test fun ids() {
        assertTrue(Names.isValidId("chat.auto_read"))
        assertTrue(Names.isValidId("system.settings_entry"))
        listOf("chat", "Chat.x", "chat.autoRead", "chat.x.y", "1chat.x", "chat._x").forEach { assertFalse(it, Names.isValidId(it)) }
    }

    @Test fun derivedKeys() {
        assertEquals(listOf("feature_chat_auto_read_title", "feature_chat_auto_read_desc"), Names.featureKeys("chat.auto_read"))
        assertEquals(
            listOf(
                "option_chat_auto_read_mode_title", "option_chat_auto_read_mode_desc",
                "option_chat_auto_read_mode_all", "option_chat_auto_read_mode_whitelist",
            ),
            Names.optionKeys("chat.auto_read", "mode", listOf("ALL", "WHITELIST")),
        )
        assertEquals("category_privacy", Names.categoryKey("PRIVACY"))
    }

    @Test fun generatedNames() {
        assertEquals("me.dartcv.nuke.generated.capability.api", Names.modulePackage("capability.api"))
        assertEquals("CapabilityApiIndex", Names.indexName("capability.api"))
        assertEquals("FeatureIndex", Names.indexName("feature"))
    }
}
