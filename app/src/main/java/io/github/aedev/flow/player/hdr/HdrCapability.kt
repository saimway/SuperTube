package io.github.aedev.flow.player.hdr

import android.content.Context
import android.hardware.display.DisplayManager
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.os.Build
import android.view.Display
import io.github.aedev.flow.data.local.HdrMode

/**
 * Checks whether the current device can physically output and decode HDR10 / HLG video streams.
 */
object HdrCapability {
    private const val MIME_VP9 = "video/x-vnd.on2.vp9"
    private const val MIME_AV1 = "video/av01"
    private const val MIME_HEVC = "video/hevc"

    @Volatile
    private var cachedDecoderSupport: Boolean? = null

    fun isDisplayHdrSupported(context: Context): Boolean {
        val display =
            runCatching {
                context.getSystemService(DisplayManager::class.java)?.getDisplay(Display.DEFAULT_DISPLAY)
            }.getOrNull() ?: return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val modeTypes = runCatching { display.mode?.supportedHdrTypes }.getOrNull()
            if (modeTypes != null && modeTypes.isNotEmpty()) return true
        }
        if (display.isHdr) return true
        @Suppress("DEPRECATION")
        val legacyTypes = runCatching { display.hdrCapabilities?.supportedHdrTypes }.getOrNull()
        return legacyTypes != null && legacyTypes.isNotEmpty()
    }

    fun hasHdrDecoder(): Boolean {
        cachedDecoderSupport?.let { return it }
        val supported =
            runCatching {
                val infos = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
                infos.any { info ->
                    !info.isEncoder && supportsHdrProfile(info)
                }
            }.getOrDefault(false)
        cachedDecoderSupport = supported
        return supported
    }

    fun isHdrEnabled(
        context: Context?,
        mode: HdrMode,
    ): Boolean {
        if (mode == HdrMode.ON) return true
        if (mode == HdrMode.OFF) return false
        if (context == null) return false
        return isHdrEnabled(
            mode = mode,
            displaySupportsHdr = isDisplayHdrSupported(context),
            decoderSupportsHdr = hasHdrDecoder(),
        )
    }

    fun isHdrEnabled(
        mode: HdrMode,
        displaySupportsHdr: Boolean,
        decoderSupportsHdr: Boolean = true,
    ): Boolean =
        when (mode) {
            HdrMode.ON -> true
            HdrMode.OFF -> false
            HdrMode.AUTO -> displaySupportsHdr && decoderSupportsHdr
        }

    fun shouldUseHdrSurface(
        context: Context,
        mode: HdrMode,
    ): Boolean = isHdrEnabled(context, mode)

    private fun supportsHdrProfile(info: MediaCodecInfo): Boolean {
        for (mime in info.supportedTypes) {
            val caps = runCatching { info.getCapabilitiesForType(mime) }.getOrNull() ?: continue
            val profiles = caps.profileLevels ?: continue
            when {
                mime.equals(MIME_VP9, ignoreCase = true) -> {
                    val hasVp9Hdr =
                        profiles.any { pl ->
                            pl.profile == MediaCodecInfo.CodecProfileLevel.VP9Profile2HDR ||
                                pl.profile == MediaCodecInfo.CodecProfileLevel.VP9Profile3HDR ||
                                (
                                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
                                        (
                                            pl.profile == MediaCodecInfo.CodecProfileLevel.VP9Profile2HDR10Plus ||
                                                pl.profile == MediaCodecInfo.CodecProfileLevel.VP9Profile3HDR10Plus
                                        )
                                )
                        }
                    if (hasVp9Hdr) return true
                }

                mime.equals(MIME_AV1, ignoreCase = true) && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q -> {
                    val hasAv1Hdr =
                        profiles.any { pl ->
                            pl.profile == MediaCodecInfo.CodecProfileLevel.AV1ProfileMain10HDR10 ||
                                pl.profile == MediaCodecInfo.CodecProfileLevel.AV1ProfileMain10HDR10Plus
                        }
                    if (hasAv1Hdr) return true
                }

                mime.equals(MIME_HEVC, ignoreCase = true) -> {
                    val hasHevcHdr =
                        profiles.any { pl ->
                            pl.profile == MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10HDR10 ||
                                (
                                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
                                        pl.profile == MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10HDR10Plus
                                )
                        }
                    if (hasHevcHdr) return true
                }
            }
        }
        return false
    }
}
