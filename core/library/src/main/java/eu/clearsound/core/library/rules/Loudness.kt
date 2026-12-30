package eu.clearsound.core.library.rules

import kotlin.math.pow

/** In dB, as if meant for ReplayGain 2. [peak] of 1.0 is full loudness; null if unknown. */
data class Gain(val db: Float, val peak: Float?)

/** What a file says about itself. One of the two is there. */
data class Loudness(val track: Gain?, val album: Gain?)

/** Anything beyond is a broken tag, and could hurt. */
private val SENSIBLE_DB = -30f..20f

/** R128 aims at -23 LUFS, ReplayGain 2 at -18. */
private const val R128_TO_REPLAYGAIN = 5f
private val number = Regex("""^\s*([+-]?\d{1,9}(?:[.,]\d{1,30})?)\s*(?:dB)?\s*$""", RegexOption.IGNORE_CASE)

/** [values] by the name of the field in capital letters. Null if they say nothing useful. */
fun loudnessOf(values: Map<String, List<String>>): Loudness? {
    fun read(field: String) = values[field]?.firstOrNull()?.let(number::find)?.groupValues?.get(1)?.replace(',', '.')?.toFloat()
    fun gain(kind: String): Gain? {
        val db = read("REPLAYGAIN_${kind}_GAIN")?.takeIf { it in SENSIBLE_DB }
        if (db != null) return Gain(db, read("REPLAYGAIN_${kind}_PEAK")?.takeIf { it > 0 })
        // In steps of 1/256 dB.
        return read("R128_${kind}_GAIN")?.let { it / 256 + R128_TO_REPLAYGAIN }?.takeIf { it in SENSIBLE_DB }?.let { Gain(it, null) }
    }
    val track = gain("TRACK")
    val album = gain("ALBUM")
    return if (track == null && album == null) null else Loudness(track, album)
}

/** What to multiply with. 1 without [gain]. Never lets a known peak pass full loudness; without one it only lowers. */
fun factor(gain: Gain?): Float {
    if (gain == null) return 1f
    return minOf(10f.pow(gain.db / 20), 1 / (gain.peak ?: 1f))
}
