package me.dartcv.nuke.feature.other

import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.before
import me.dartcv.nuke.feature.api.intOption
import me.dartcv.nuke.feature.api.stringOption
import me.dartcv.nuke.host.reflect.HostProxy
import me.dartcv.nuke.host.reflect.Members
import me.dartcv.nuke.i18n.R
import me.dartcv.nuke.query.defs.SystemQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.ProcessKind
import me.dartcv.nuke.runtime.annotation.Requires
import me.dartcv.nuke.runtime.hook.arg
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/** WeChat and its mini programs hear of the place that the user chose instead of the one where the phone is. */
@Feature(id = "other.fake_location", category = Category.OTHER, hotToggle = true, process = [ProcessKind.MAIN, ProcessKind.MINI_APP])
@Requires(queries = [SystemQueries.Location::class, SystemQueries.LocationReceived::class, SystemQueries.ToChineseMap::class])
object FakeLocation : FeatureEntry {
    /** As Chinese maps count, which is what they show to copy. */
    val place = stringOption(default = "39.908722, 116.397499", maxLength = 60)

    /** The place moves about by as many metres, as a real one does. */
    val spread = intOption(default = 20, range = 0..1000)

    /** The satellites' own coordinates; the other type is that of Chinese maps. */
    private const val WGS84 = 0
    private const val METRES_PER_DEGREE = 111_320.0

    /** What tells nothing of where the phone is. */
    private val KEPT = setOf("getAccuracy", "getBearing", "getCoordinateType", "getDirection", "getElapsedRealtime", "getProvider", "getSpeed", "getTime")

    class Point(val latitude: Double, val longitude: Double)

    override fun FeatureScope.install() {
        val type = queries.clazz(SystemQueries.Location)
        val toChineseMap = queries.method(SystemQueries.ToChineseMap)
        var told = false
        config.onChange { told = false }
        before(*queries.methods(SystemQueries.LocationReceived).toTypedArray()) {
            val real = args[0] ?: return@before
            val chosen = parse(config[place])
            if (chosen == null) {
                // Not the real place either: whoever turned this on does not want it known.
                if (!told) ui.toast(R.string.feature_other_fake_location_invalid)
                told = true
                return@before returnEarly(null)
            }
            val near = around(chosen, config[spread], Random.nextDouble(), Random.nextDouble())
            val point = if (Members.call(real, "getCoordinateType") != WGS84) near else fromChineseMap(near) { from, to ->
                Members.invoke(toChineseMap, null, from, to) == true
            }
            args[0] = HostProxy.create(type) { method, arguments ->
                when (method.name) {
                    "getLatitude" -> point.latitude
                    "getLongitude" -> point.longitude
                    in KEPT -> Members.invoke(method, real, *arguments)
                    // Its address, the building, places nearby.
                    else -> null
                }
            }
        }
    }

    /** "latitude, longitude"; the other way round where only that makes sense, since some maps give them so. */
    internal fun parse(text: String): Point? {
        val numbers = text.split(Regex("[^0-9.+-]+")).filter { it.isNotEmpty() }.map { it.toDoubleOrNull() ?: return null }
        if (numbers.size != 2) return null
        val (first, second) = numbers
        return when {
            first in -90.0..90.0 && second in -180.0..180.0 -> Point(first, second)
            second in -90.0..90.0 && first in -180.0..180.0 -> Point(second, first)
            else -> null
        }
    }

    /** A point of the circle of [metres] about [center]; [turn] and [distance] are chances from 0 to 1. */
    internal fun around(center: Point, metres: Int, turn: Double, distance: Double): Point {
        val radius = metres * sqrt(distance) / METRES_PER_DEGREE
        val angle = 2 * PI * turn
        // Near the poles a degree of longitude is nothing.
        val narrow = cos(center.latitude * PI / 180).coerceAtLeast(0.01)
        return Point((center.latitude + radius * sin(angle)).coerceIn(-90.0, 90.0), (center.longitude + radius * cos(angle) / narrow).coerceIn(-180.0, 180.0))
    }

    /**
     * There is only the way to the Chinese maps, but the two differ by nearly the same everywhere within a kilometre. [convert] says
     * no when there is nothing to convert, as outside of China.
     */
    internal fun fromChineseMap(point: Point, convert: (from: DoubleArray, to: DoubleArray) -> Boolean): Point {
        val shifted = DoubleArray(2)
        if (!convert(doubleArrayOf(point.latitude, point.longitude), shifted)) return point
        return Point(2 * point.latitude - shifted[0], 2 * point.longitude - shifted[1])
    }
}
