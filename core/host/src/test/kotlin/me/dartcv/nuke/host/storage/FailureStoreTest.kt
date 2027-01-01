package me.dartcv.nuke.host.storage

import me.dartcv.nuke.runtime.diagnostics.FailurePhase
import me.dartcv.nuke.runtime.diagnostics.FailureRecord
import me.dartcv.nuke.runtime.diagnostics.OwnerType
import me.dartcv.nuke.runtime.loader.LoaderKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.concurrent.thread

class FailureStoreTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun rec(id: String, t: Long) = FailureRecord(
        OwnerType.FEATURE, id, FailurePhase.INSTALL, "E", null, "st", t, "v", "pending", LoaderKind.LIBXPOSED102, "b", "p",
    )

    private val store by lazy { FailureStore(AtomicFile(File(tmp.root, "diagnostics/failures.json"))) }

    @Test fun keepsLatestPerSubject() {
        store.append(rec("a", 1))
        store.append(rec("a", 2))
        store.append(rec("b", 3))
        assertEquals(listOf(2L, 3L), store.all().map { it.timestamp })
    }

    @Test fun harmlessRecordDoesNotReplaceALockingOne() {
        store.append(rec("a", 1))
        store.append(rec("a", 2).copy(phase = FailurePhase.UNINSTALL))
        assertEquals(FailurePhase.INSTALL, store.all().single().phase)
        store.append(rec("b", 3).copy(phase = FailurePhase.UNINSTALL))
        store.append(rec("b", 4))
        assertEquals(FailurePhase.INSTALL, store.all().last().phase)
    }

    @Test fun roundTripsEveryField() {
        val r = rec("a", 1).copy(message = "m", ownerType = OwnerType.SYSTEM, phase = FailurePhase.STARTUP)
        store.append(r)
        assertEquals(listOf(r), store.all())
    }

    @Test fun capsAtLimitDroppingOldest() {
        (1..FailureStore.LIMIT + 5).forEach { store.append(rec("id$it", it.toLong())) }
        assertEquals(FailureStore.LIMIT, store.all().size)
        assertEquals(6L, store.all().first().timestamp)
    }

    @Test fun clearBySubjectOrAll() {
        store.append(rec("a", 1))
        store.append(rec("b", 2))
        store.clear(OwnerType.FEATURE, "a")
        assertEquals(listOf("b"), store.all().map { it.ownerId })
        store.clear()
        assertEquals(emptyList<FailureRecord>(), store.all())
    }

    @Test fun recordsFromANewerBuildSurviveAppends() {
        val f = File(tmp.root, "diagnostics/failures.json")
        store.append(rec("a", 1))
        f.writeText(f.readText().replace("\"records\":[", "\"records\":[{\"ownerType\":\"FEATURE\",\"ownerId\":\"future\",\"phase\":\"NEW_PHASE\",\"timestamp\":2},"))
        store.append(rec("b", 3))
        assertEquals(listOf("a", "b"), store.all().map { it.ownerId })
        assertTrue(f.readText().contains("NEW_PHASE"))
    }

    @Test fun twoStoresOnOneFileKeepBothRecords() {
        val f = File(tmp.root, "shared.json")
        val threads = (1..2).map { n ->
            thread { val s = FailureStore(AtomicFile(f)); repeat(20) { s.append(rec("p$n-$it", it.toLong())) } }
        }
        threads.forEach { it.join() }
        assertEquals(40, FailureStore(AtomicFile(f)).all().size)
    }
}
