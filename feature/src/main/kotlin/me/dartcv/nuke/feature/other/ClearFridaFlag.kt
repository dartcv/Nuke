package me.dartcv.nuke.feature.other

import java.io.ByteArrayOutputStream
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.after
import me.dartcv.nuke.query.defs.EnvironmentQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires
import me.dartcv.nuke.runtime.hook.Outcome

/**
 * Clears the second bit of field 128 in the protobuf that WeChat's environment collector writes, the bit that a loaded
 * Frida agent leaves there on the builds where it was seen. It changes only the collected bytes, keeps all other bits,
 * and says nothing about whether the device is hidden or whether the server accepts the report.
 */
@Feature(id = "other.clear_frida_flag", category = Category.OTHER, hotToggle = true)
@Requires(queries = [EnvironmentQueries.Collector::class])
object ClearFridaFlag : FeatureEntry {
    override fun FeatureScope.install() {
        after(EnvironmentQueries.Collector) {
            val returned = outcome as? Outcome.Returned ?: return@after
            val bytes = returned.value as? ByteArray ?: return@after
            val cleared = clearFridaFlag(bytes)
            if (cleared !== bytes) outcome = Outcome.Returned(cleared)
        }
    }
}

/** Clears bit 1 of the varint that follows key 0x80 0x08 (field 128, varint), wherever it appears in [bytes]. */
internal fun clearFridaFlag(bytes: ByteArray): ByteArray {
    val out = ByteArrayOutputStream(bytes.size)
    var changed = false
    var at = 0
    while (at < bytes.size) {
        if (at + 2 < bytes.size && bytes[at] == 0x80.toByte() && bytes[at + 1] == 0x08.toByte()) {
            var end = at + 2
            var value = 0L
            var shift = 0
            var complete = false
            while (end < bytes.size && shift < 64) {
                val b = bytes[end].toInt() and 0xff
                value = value or ((b and 0x7f).toLong() shl shift)
                end++
                if (b and 0x80 == 0) {
                    complete = true
                    break
                }
                shift += 7
            }
            if (complete && (value and 2L) != 0L) {
                out.write(0x80)
                out.write(0x08)
                var v = value and 2L.inv()
                while (v >= 0x80) {
                    out.write(((v and 0x7f) or 0x80).toInt())
                    v = v ushr 7
                }
                out.write(v.toInt())
                at = end
                changed = true
                continue
            }
        }
        out.write(bytes[at].toInt() and 0xff)
        at++
    }
    return if (changed) out.toByteArray() else bytes
}
