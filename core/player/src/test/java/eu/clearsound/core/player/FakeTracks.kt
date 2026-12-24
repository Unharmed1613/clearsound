package eu.clearsound.core.player

import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.Timeline
import androidx.media3.datasource.TransferListener
import androidx.media3.exoplayer.drm.DrmSessionManagerProvider
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import androidx.media3.test.utils.ExoPlayerTestRunner
import androidx.media3.test.utils.FakeMediaSource
import androidx.media3.test.utils.FakeTimeline
import java.io.IOException

/** Titles of [seconds]. Those in [broken] cannot be read, those in [silent] hold nothing to hear. */
class FakeTracks(vararg broken: Int, private val silent: Set<Int> = emptySet(), private val seconds: Long = 10) : MediaSource.Factory {
    val broken = broken.toMutableSet()
    var attempts = 0

    override fun createMediaSource(item: MediaItem): MediaSource {
        val id = item.mediaId.toInt()
        val timeline = FakeTimeline(
            FakeTimeline.TimelineWindowDefinition.Builder().setUid(id).setDurationUs(seconds * 1_000_000)
                .setWindowPositionInFirstPeriodUs(0).setMediaItem(item).build(),
        )
        val format = if (id in silent) TEXT else ExoPlayerTestRunner.AUDIO_FORMAT
        return object : FakeMediaSource(null as Timeline?, format) {
            override fun getMediaItem() = item

            @Synchronized
            override fun prepareSourceInternal(listener: TransferListener?) {
                super.prepareSourceInternal(listener)
                attempts++
                if (id !in this@FakeTracks.broken) setNewSourceInfo(timeline, false)
            }

            override fun maybeThrowSourceInfoRefreshError() {
                if (id in this@FakeTracks.broken) throw IOException("broken $id")
            }
        }
    }

    override fun getSupportedTypes() = intArrayOf()
    override fun setDrmSessionManagerProvider(provider: DrmSessionManagerProvider) = this
    override fun setLoadErrorHandlingPolicy(policy: LoadErrorHandlingPolicy) = this

    private companion object {
        val TEXT: Format = Format.Builder().setSampleMimeType(MimeTypes.APPLICATION_ID3).build()
    }
}

fun titles(count: Int): List<MediaItem> = titles(0 until count)

fun titles(ids: Iterable<Int>): List<MediaItem> =
    ids.map { MediaItem.Builder().setMediaId("$it").setUri("fake://$it").build() }
