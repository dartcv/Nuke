package me.dartcv.nuke.feature.api

import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.ProcessKind
import me.dartcv.nuke.runtime.annotation.Stage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class FeatureApiTest {
    private enum class Mode { ALL, WHITELIST }

    private object Sample : FeatureEntry {
        val mode = enumOption(Mode.WHITELIST)
        val limit = intOption(5, 1..10)
        override fun FeatureScope.install() = Unit
    }

    private val descriptor = FeatureDescriptor(
        "chat.sample", Category.CHAT, Stage.EARLY, listOf(ProcessKind.MAIN), false,
        listOf(OptionSpec("mode", OptionKind.ENUM, listOf("ALL", "WHITELIST")), OptionSpec("limit", OptionKind.INT, emptyList())),
        { Sample }, { e -> (e as Sample).let { listOf(it.mode, it.limit) } },
    )

    @Test fun enumOptionListsEveryValue() {
        assertEquals(listOf(Mode.ALL, Mode.WHITELIST), Sample.mode.values)
        assertEquals(Mode.WHITELIST, Sample.mode.default)
    }

    @Test fun invalidDefaultsAreRejected() {
        assertThrows(IllegalArgumentException::class.java) { intOption(0, 1..10) }
        assertThrows(IllegalArgumentException::class.java) { stringOption("abc", maxLength = 2) }
        assertThrows(IllegalArgumentException::class.java) { stringListOption(0) }
    }

    @Test fun descriptorBindsTheInstanceOptions() {
        assertSame(Sample, descriptor.create())
        assertEquals(listOf(Sample.mode, Sample.limit), descriptor.options(descriptor.create()))
    }

    @Test fun systemIsDecidedByTheIdPrefix() {
        assertFalse(descriptor.system)
        val system = FeatureDescriptor(
            "system.settings_entry", Category.OTHER, Stage.EARLY, listOf(ProcessKind.MAIN), false, emptyList(), { Sample }, { emptyList() },
        )
        assertTrue(system.system)
    }
}
