package io.github.aedev.flow.player.hdr

import androidx.media3.common.C
import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.local.HdrMode
import io.github.aedev.flow.data.local.VideoQuality
import io.github.aedev.flow.innertube.models.response.PlayerResponse.StreamingData.Format
import io.github.aedev.flow.innertube.models.response.PlayerResponse.StreamingData.Format.ColorInfo
import io.github.aedev.flow.innertube.models.response.PlayerResponse.StreamingData.Format.Range
import io.github.aedev.flow.player.config.VideoSizeCap
import io.github.aedev.flow.player.quality.QualityManager
import io.github.aedev.flow.player.stream.InnerTubeStreamBridge
import io.github.aedev.flow.player.stream.ServicePlaybackStreamSelector
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Test
import org.schabi.newpipe.extractor.stream.VideoStream

class VideoHdrTest {
    @After
    fun tearDown() {
        VideoHdrRegistry.clearForTesting()
    }

    private fun format(
        itag: Int,
        height: Int,
        mimeType: String,
        bitrate: Int,
        transfer: String? = null,
        primaries: String? = null,
    ): Format =
        Format(
            itag = itag,
            url = "https://rr1---sn-hdr-test.googlevideo.com/videoplayback?itag=$itag&h=$height&t=${transfer ?: "sdr"}",
            mimeType = mimeType,
            bitrate = bitrate,
            width = height * 16 / 9,
            height = height,
            contentLength = 12_000_000L,
            quality = "hd$height",
            fps = 60,
            qualityLabel = "${height}p60",
            averageBitrate = bitrate,
            audioQuality = null,
            approxDurationMs = "180000",
            audioSampleRate = null,
            audioChannels = null,
            loudnessDb = null,
            lastModified = 1_700_000_000_000_000L,
            signatureCipher = null,
            initRange = Range("0", "700"),
            indexRange = Range("701", "1400"),
            colorInfo = transfer?.let { ColorInfo(primaries = primaries, transferCharacteristics = it) },
        )

    @Test
    fun `format colorInfo detects PQ and HLG as HDR and maps to Media3 ColorInfo`() {
        val pq =
            format(
                itag = 337,
                height = 2160,
                mimeType = "video/webm; codecs=\"vp09.02.51.10.01.09.16.09.00\"",
                bitrate = 22_000_000,
                transfer = "COLOR_TRANSFER_CHARACTERISTICS_SMPTEST2084",
                primaries = "COLOR_PRIMARIES_BT2020",
            )
        val hlg =
            format(
                itag = 701,
                height = 2160,
                mimeType = "video/mp4; codecs=\"av01.0.13M.10.0.110.09.18.09.0\"",
                bitrate = 18_000_000,
                transfer = "COLOR_TRANSFER_CHARACTERISTICS_ARIB_STD_B67",
                primaries = "COLOR_PRIMARIES_BT2020",
            )
        val sdr =
            format(
                itag = 315,
                height = 2160,
                mimeType = "video/webm; codecs=\"vp09.00.51.08.01.01.01.01.00\"",
                bitrate = 16_000_000,
                transfer = "COLOR_TRANSFER_CHARACTERISTICS_BT709",
                primaries = "COLOR_PRIMARIES_BT709",
            )

        assertThat(pq.colorInfo?.isHdr).isTrue()
        assertThat(hlg.colorInfo?.isHdr).isTrue()
        assertThat(sdr.colorInfo?.isHdr).isFalse()

        val converted = InnerTubeStreamBridge.convertVideoFormats(listOf(pq, hlg, sdr))
        assertThat(converted).hasSize(3)

        val pqColor = VideoHdrRegistry.colorSpecFor(converted[0])?.toMedia3ColorInfo()
        val hlgColor = VideoHdrRegistry.colorSpecFor(converted[1])?.toMedia3ColorInfo()
        val sdrColor = VideoHdrRegistry.colorSpecFor(converted[2])?.toMedia3ColorInfo()

        assertThat(pqColor?.colorTransfer).isEqualTo(C.COLOR_TRANSFER_ST2084)
        assertThat(pqColor?.colorSpace).isEqualTo(C.COLOR_SPACE_BT2020)
        assertThat(pqColor?.lumaBitdepth).isEqualTo(10)
        assertThat(hlgColor?.colorTransfer).isEqualTo(C.COLOR_TRANSFER_HLG)
        assertThat(sdrColor).isNull()
    }

    @Test
    fun `HdrCapability honors AUTO ON and OFF modes against display and decoder support`() {
        assertThat(HdrCapability.isHdrEnabled(HdrMode.AUTO, displaySupportsHdr = true, decoderSupportsHdr = true)).isTrue()
        assertThat(HdrCapability.isHdrEnabled(HdrMode.AUTO, displaySupportsHdr = false, decoderSupportsHdr = true)).isFalse()
        assertThat(HdrCapability.isHdrEnabled(HdrMode.AUTO, displaySupportsHdr = true, decoderSupportsHdr = false)).isFalse()
        assertThat(HdrCapability.isHdrEnabled(HdrMode.ON, displaySupportsHdr = false, decoderSupportsHdr = false)).isTrue()
        assertThat(HdrCapability.isHdrEnabled(HdrMode.OFF, displaySupportsHdr = true, decoderSupportsHdr = true)).isFalse()
    }

    @Test
    fun `QualityManager keeps 2160p HDR and 2160p SDR separate when HDR enabled and hides HDR when disabled`() {
        val hdrStream =
            format(
                itag = 337,
                height = 2160,
                mimeType = "video/webm; codecs=\"vp09.02.51.10\"",
                bitrate = 20_000_000,
                transfer = "COLOR_TRANSFER_CHARACTERISTICS_SMPTEST2084",
                primaries = "COLOR_PRIMARIES_BT2020",
            )
        val sdrStream =
            format(
                itag = 315,
                height = 2160,
                mimeType = "video/webm; codecs=\"vp09.00.51.08\"",
                bitrate = 15_000_000,
            )
        val streams: List<VideoStream> = InnerTubeStreamBridge.convertVideoFormats(listOf(hdrStream, sdrStream))
        val qm =
            QualityManager(
                bandwidthMeter = null,
                trackSelector = null,
                videoSizeCap = VideoSizeCap.UHD,
                stateFlow = MutableStateFlow(io.github.aedev.flow.player.state.EnhancedPlayerState()),
                onQualitySwitch = { _, _ -> },
            )
        qm.setAvailableStreams(streams)

        qm.allowHdr = true
        val withHdr = qm.buildQualityOptions().filter { it.height == 2160 }
        assertThat(withHdr).hasSize(2)
        assertThat(withHdr.map { it.isHdr }).containsExactly(true, false).inOrder()

        qm.allowHdr = false
        val withoutHdr = qm.buildQualityOptions().filter { it.height == 2160 }
        assertThat(withoutHdr).hasSize(1)
        assertThat(withoutHdr.single().isHdr).isFalse()
    }

    @Test
    fun `ServicePlaybackStreamSelector honors allowHdr flag`() {
        val hdr1080 =
            format(
                itag = 335,
                height = 1080,
                mimeType = "video/webm; codecs=\"vp09.02.41.10\"",
                bitrate = 8_000_000,
                transfer = "COLOR_TRANSFER_CHARACTERISTICS_SMPTEST2084",
            )
        val sdr1080 =
            format(
                itag = 303,
                height = 1080,
                mimeType = "video/webm; codecs=\"vp09.00.41.08\"",
                bitrate = 6_000_000,
            )
        val streams = InnerTubeStreamBridge.convertVideoFormats(listOf(hdr1080, sdr1080))

        val pickedWithHdr =
            ServicePlaybackStreamSelector.selectStreams(
                videoCandidates = streams,
                audioCandidatesAll = emptyList(),
                preferredQuality = VideoQuality.Q_1080P,
                preferredAudioLanguage = "",
                preferredCodecKey = "vp9",
                allowHdr = true,
            ).first
        val pickedWithoutHdr =
            ServicePlaybackStreamSelector.selectStreams(
                videoCandidates = streams,
                audioCandidatesAll = emptyList(),
                preferredQuality = VideoQuality.Q_1080P,
                preferredAudioLanguage = "",
                preferredCodecKey = "vp9",
                allowHdr = false,
            ).first

        assertThat(VideoHdrRegistry.isHdrStream(pickedWithHdr!!)).isTrue()
        assertThat(VideoHdrRegistry.isHdrStream(pickedWithoutHdr!!)).isFalse()
    }
}
