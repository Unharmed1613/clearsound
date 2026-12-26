package eu.clearsound.core.player

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** The middle of each band in hertz; the outermost two work on everything beyond them. */
val EQUALIZER_BANDS = listOf(60, 250, 1_000, 4_000, 12_000)
const val EQUALIZER_RANGE_DB = 12

/** What to do with the sound, in dB for each of [EQUALIZER_BANDS]. Null changes nothing. */
data class EqualizerGains(val db: List<Int>)

/** How much louder a tone of [hertz] gets, the lowering against distortion included; never above 0.1. */
internal fun responseDb(gains: EqualizerGains, hertz: Double, sampleRate: Int): Double {
    val curve = EqualizerCurve(sampleRate)
    curve.set(DoubleArray(EQUALIZER_BANDS.size) { gains.db[it].toDouble() })
    return curve.db(hertz) + curve.loweringDb
}

private const val PEAK_Q = 0.7
/** A band closer to the highest tone of the file is left out. */
private const val HIGHEST_BAND = 0.45
private const val LOWEST_HERTZ = 20.0
private const val POINTS = 128

/** The filters of all bands for one sample rate, after the Audio EQ Cookbook by Robert Bristow-Johnson. */
internal class EqualizerCurve(private val sampleRate: Int) {
    val bands = EQUALIZER_BANDS.count { it < sampleRate * HIGHEST_BAND }

    /** b0, b1, b2, a1, a2 of each band. */
    val filters = Array(bands) { doubleArrayOf(1.0, 0.0, 0.0, 0.0, 0.0) }

    /** Lowers everything by the highest raise, so that no tone gets louder than it was. Never above 0. */
    var loweringDb = 0.0
        private set

    private val points = DoubleArray(POINTS) {
        place(LOWEST_HERTZ * (sampleRate / 2 / LOWEST_HERTZ).pow(it / (POINTS - 1.0)))
    }

    fun set(db: DoubleArray) {
        for (band in 0 until bands) design(band, db[band])
        loweringDb = -10 * log10(maxOf(1.0, points.maxOf(::power)))
    }

    fun db(hertz: Double): Double = 10 * log10(power(place(hertz)))

    private fun place(hertz: Double) = sin(PI * hertz / sampleRate).let { it * it }

    /** The power of all bands together; written this way it stays exact for low tones. */
    private fun power(place: Double): Double {
        fun part(b0: Double, b1: Double, b2: Double): Double {
            val sum = (b0 + b1 + b2) / 2
            return sum * sum - place * (4 * b0 * b2 * (1 - place) + b1 * (b0 + b2))
        }
        var power = 1.0
        for (f in filters) power *= part(f[0], f[1], f[2]) / part(1.0, f[3], f[4])
        return power
    }

    private fun design(band: Int, db: Double) {
        val a = 10.0.pow(db / 40)
        val w = 2 * PI * EQUALIZER_BANDS[band] / sampleRate
        val cos = cos(w)
        val f = filters[band]
        if (band != 0 && band != EQUALIZER_BANDS.lastIndex) {
            val alpha = sin(w) / (2 * PEAK_Q)
            f.put(1 + alpha * a, -2 * cos, 1 - alpha * a, 1 + alpha / a, -2 * cos, 1 - alpha / a)
            return
        }
        val slope = 2 * sqrt(a) * sin(w) / sqrt(2.0)
        // The high shelf is the low one mirrored.
        val c = if (band == 0) cos else -cos
        val side = if (band == 0) 1 else -1
        f.put(
            a * ((a + 1) - (a - 1) * c + slope), side * 2 * a * ((a - 1) - (a + 1) * c), a * ((a + 1) - (a - 1) * c - slope),
            (a + 1) + (a - 1) * c + slope, side * -2 * ((a - 1) + (a + 1) * c), (a + 1) + (a - 1) * c - slope,
        )
    }

    private fun DoubleArray.put(b0: Double, b1: Double, b2: Double, a0: Double, a1: Double, a2: Double) {
        this[0] = b0 / a0
        this[1] = b1 / a0
        this[2] = b2 / a0
        this[3] = a1 / a0
        this[4] = a2 / a0
    }
}
