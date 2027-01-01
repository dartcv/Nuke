package me.dartcv.nuke.query.cache

import me.dartcv.nuke.host.storage.AtomicFile
import me.dartcv.nuke.query.QueryEntry
import me.dartcv.nuke.query.QueryStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class QueryCacheTest {
    @get:Rule val tmp = TemporaryFolder()
    private val file by lazy { File(tmp.root, "query/cache.json") }
    private val cache by lazy { QueryCache(AtomicFile(file)) }
    private val entries = mapOf(
        "m.A" to QueryEntry(1, QueryStatus.OK, listOf("La/B;->c(I)V")),
        "m.B" to QueryEntry(2, QueryStatus.AMBIGUOUS, count = 3),
        "m.C" to QueryEntry(1, QueryStatus.DEPENDENCY_FAILED, cause = "m.B"),
    )

    @Test fun roundTrips() {
        assertEquals(CacheSnapshot(null, 0, emptyMap()), cache.read())
        assertTrue(cache.save(0, "id", entries))
        assertEquals(CacheSnapshot("id", 1, entries), cache.read())
    }

    @Test fun unknownIdentityIsKeptAsUnknown() {
        cache.save(0, null, entries)
        assertEquals(null, cache.read().identity)
    }

    @Test fun staleGenerationIsNotSaved() {
        cache.save(0, "id", entries)
        assertFalse(cache.save(0, "id2", emptyMap()))
        assertEquals("id", cache.read().identity)
    }

    @Test fun clearingDuringAScanDropsItsResult() {
        cache.save(0, "id", entries)
        val before = cache.read().generation
        cache.clear()
        assertFalse(cache.save(before, "id", entries))
        assertEquals(CacheSnapshot(null, before + 1, emptyMap()), cache.read())
    }

    @Test fun damagedFileIsEmptyAndReplaceable() {
        file.parentFile!!.mkdirs()
        for (text in listOf("", "{", "[]", "{\"schema\":1}", "{\"schema\":1,\"generation\":\"x\",\"entries\":{}}", "{\"schema\":1,\"generation\":1,\"entries\":[]}")) {
            file.writeText(text)
            assertEquals(text, CacheSnapshot(null, 0, emptyMap()), cache.read())
        }
        assertTrue(cache.save(0, "id", entries))
        assertEquals(entries, cache.read().entries)
    }

    @Test fun anotherSchemaIsEmpty() {
        cache.save(0, "id", entries)
        file.writeText(file.readText().replace("\"schema\":1", "\"schema\":2"))
        assertEquals(emptyMap<String, QueryEntry>(), cache.read().entries)
    }

    @Test fun unusableEntriesAreMissing() {
        cache.save(0, "id", entries)
        file.writeText(file.readText().replace("AMBIGUOUS", "FUTURE").replace("\"La/B;->c(I)V\"", "5"))
        assertEquals(setOf("m.C"), cache.read().entries.keys)
    }
}
