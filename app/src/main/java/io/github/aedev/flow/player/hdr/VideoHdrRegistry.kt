package io.github.aedev.flow.player.hdr

import androidx.media3.common.C
import androidx.media3.common.ColorInfo
import androidx.media3.common.util.UnstableApi
import io.github.aedev.flow.innertube.models.response.PlayerResponse
import io.github.aedev.flow.player.stream.VideoCodecUtils
import org.schabi.newpipe.extractor.stream.VideoStream
import java.util.Collections

enum class HdrTransfer {
    NONE,
    PQ,
    HLG,
}

data class HdrColorSpec(
    val transfer: HdrTransfer,
    val primaries: String? = null,
    val matrixCoefficients: String? = null,
) {
    val isHdr: Boolean get() = transfer != HdrTransfer.NONE

    @UnstableApi
    fun toMedia3ColorInfo(): ColorInfo? {
        if (!isHdr) return null
        val colorSpace =
            when (primaries) {
                "COLOR_PRIMARIES_BT709" -> C.COLOR_SPACE_BT709
                else -> C.COLOR_SPACE_BT2020
            }
        val colorTransfer =
            when (transfer) {
                HdrTransfer.HLG -> C.COLOR_TRANSFER_HLG
                HdrTransfer.PQ -> C.COLOR_TRANSFER_ST2084
                HdrTransfer.NONE -> return null
            }
        return ColorInfo
            .Builder()
            .setColorSpace(colorSpace)
            .setColorRange(C.COLOR_RANGE_LIMITED)
            .setColorTransfer(colorTransfer)
            .setLumaBitdepth(10)
            .setChromaBitdepth(10)
            .build()
    }
}

/**
 * Preserves HDR color transfer / primaries metadata across NewPipe [VideoStream] conversion, since
 * [VideoStream] does not carry InnerTube's `ColorInfo` directly.
 */
object VideoHdrRegistry {
    private const val MAX_ENTRIES = 512

    // YouTube adaptive HDR itags: VP9 Profile 2 PQ (330..337) and AV1 10-bit HDR (694..701).
    private val HDR_ITAGS =
        setOf(
            330, 331, 332, 333, 334, 335, 336, 337,
            694, 695, 696, 697, 698, 699, 700, 701,
        )

    private val lock = Any()
    private val cache =
        object : LinkedHashMap<String, HdrColorSpec>(128, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, HdrColorSpec>?): Boolean =
                size > MAX_ENTRIES
        }

    fun fromFormatColorInfo(colorInfo: PlayerResponse.StreamingData.Format.ColorInfo?): HdrColorSpec? {
        if (colorInfo == null) return null
        val transfer =
            when (colorInfo.transferCharacteristics) {
                "COLOR_TRANSFER_CHARACTERISTICS_SMPTEST2084" -> HdrTransfer.PQ
                "COLOR_TRANSFER_CHARACTERISTICS_ARIB_STD_B67" -> HdrTransfer.HLG
                else -> HdrTransfer.NONE
            }
        if (transfer == HdrTransfer.NONE) return null
        return HdrColorSpec(
            transfer = transfer,
            primaries = colorInfo.primaries,
            matrixCoefficients = colorInfo.matrixCoefficients,
        )
    }

    fun register(
        streamUrl: String,
        colorInfo: PlayerResponse.StreamingData.Format.ColorInfo?,
    ) {
        if (streamUrl.isBlank()) return
        val spec = fromFormatColorInfo(colorInfo) ?: return
        synchronized(lock) {
            cache[streamUrl] = spec
        }
    }

    fun registerSpec(
        streamUrl: String,
        spec: HdrColorSpec?,
    ) {
        if (streamUrl.isBlank() || spec == null || !spec.isHdr) return
        synchronized(lock) {
            cache[streamUrl] = spec
        }
    }

    fun colorSpecFor(stream: VideoStream): HdrColorSpec? {
        val keys =
            listOfNotNull(
                runCatching { stream.content.takeIf { it.isNotBlank() } }.getOrNull(),
                runCatching { stream.url?.takeIf { it.isNotBlank() } }.getOrNull(),
            )
        synchronized(lock) {
            for (key in keys) {
                cache[key]?.let { return it }
            }
        }
        return inferFromStreamMetadata(stream)
    }

    fun isHdrStream(stream: VideoStream): Boolean = colorSpecFor(stream)?.isHdr == true

    fun inferFromFormat(format: PlayerResponse.StreamingData.Format): HdrColorSpec? {
        fromFormatColorInfo(format.colorInfo)?.let { return it }
        if (format.itag in HDR_ITAGS) {
            return HdrColorSpec(transfer = HdrTransfer.PQ, primaries = "COLOR_PRIMARIES_BT2020")
        }
        val mime = format.mimeType.lowercase()
        val codec = VideoCodecUtils.codecStringFromMimeType(mime)
        return inferFromCodecOrMime(codec = codec, mime = mime)
    }

    fun isHdrFormat(format: PlayerResponse.StreamingData.Format): Boolean = inferFromFormat(format)?.isHdr == true

    private fun inferFromStreamMetadata(stream: VideoStream): HdrColorSpec? {
        val itag = VideoCodecUtils.itagFromStream(stream)
        if (itag != null && itag in HDR_ITAGS) {
            return HdrColorSpec(transfer = HdrTransfer.PQ, primaries = "COLOR_PRIMARIES_BT2020")
        }
        val mime = runCatching { stream.format?.mimeType?.lowercase().orEmpty() }.getOrDefault("")
        val codec =
            runCatching {
                stream.codec
                    ?.lowercase()
                    ?.ifBlank { VideoCodecUtils.codecStringFromMimeType(mime) }
                    ?: VideoCodecUtils.codecStringFromMimeType(mime)
            }.getOrDefault("")
        return inferFromCodecOrMime(codec = codec, mime = mime)
    }

    private fun inferFromCodecOrMime(
        codec: String,
        mime: String,
    ): HdrColorSpec? =
        when {
            "arib-std-b67" in mime -> HdrColorSpec(transfer = HdrTransfer.HLG, primaries = "COLOR_PRIMARIES_BT2020")
            "smpte2084" in mime || "bt2020" in mime -> HdrColorSpec(transfer = HdrTransfer.PQ, primaries = "COLOR_PRIMARIES_BT2020")
            // YouTube restricts VP9 Profile 2/3 (`vp09.02` / `vp09.03`) to HDR streams.
            codec.startsWith("vp09.02") || codec.startsWith("vp09.03") ->
                HdrColorSpec(transfer = HdrTransfer.PQ, primaries = "COLOR_PRIMARIES_BT2020")
            else -> null
        }

    internal fun clearForTesting() {
        synchronized(lock) {
            cache.clear()
        }
    }
}
