package eu.clearsound.app.albums

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import eu.clearsound.app.R
import eu.clearsound.core.library.AlbumDetail
import eu.clearsound.core.library.AudioQuality
import java.text.NumberFormat

/** "1993 · Pop · 44.1 kHz / 16 bit", without what is not known. */
@Composable
fun AlbumDetail.facts(): String = listOfNotNull(album.year?.let { "%d".format(it) }, genre, quality?.text()).joinToString(" · ")

@Composable
private fun AudioQuality.text(): String {
    val numbers = NumberFormat.getInstance(LocalConfiguration.current.locales[0]).apply { maximumFractionDigits = 2 }
    fun span(range: IntRange, format: (Int) -> String) = listOf(range.first, range.last).distinct().joinToString("–", transform = format)
    val rate = stringResource(R.string.sample_rate, span(sampleRate) { numbers.format(it / 1000.0) })
    val depth = bits?.let { stringResource(R.string.bit_depth, span(it) { bit -> numbers.format(bit) }) }
    return listOfNotNull(rate, depth).joinToString(" / ")
}
