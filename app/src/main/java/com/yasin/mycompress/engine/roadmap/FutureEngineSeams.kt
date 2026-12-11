package com.yasin.mycompress.engine.roadmap

import android.net.Uri
import java.time.DayOfWeek

/**
 * Architectural seam for v0.2 Auto-Schedule (WorkManager / JobScheduler).
 * Not wired to background jobs in v0.1 (manual mode only), keeping engines scheduler-ready.
 */
data class AutoScheduleConfig(
    val enabled: Boolean = false,
    val daysOfWeek: Set<DayOfWeek> = emptySet(),
    val hourOfDay: Int = 2,
    val minute: Int = 0,
    val chargingOnly: Boolean = true,
    val watchNewMediaFolders: List<Uri> = emptyList()
)

interface AutoScheduleCoordinator {
    suspend fun applySchedule(config: AutoScheduleConfig)
    suspend fun cancelSchedule()
}

/**
 * Architectural seam for v0.3 Video Any-to-Any Engine (Media3 Transformer + HW MediaCodec H.265/H.264).
 * 4K source videos (3840x2160+) are explicitly permitted and never blocked.
 * In v0.1, videos are only listed and skipped with a clear "Coming in v0.3" note.
 */
enum class TargetVideoCodec {
    H265_HEVC_HARDWARE,
    H264_AVC_HARDWARE_FALLBACK
}

data class VideoTranscodeOptions(
    val codec: TargetVideoCodec = TargetVideoCodec.H265_HEVC_HARDWARE,
    val maxLongEdgePx: Int? = null, // null = Original (4K allowed), or 3840 / 1920 / 1280 / 854
    val targetBitrateKbps: Int? = null
)

sealed interface VideoEngineOutcome {
    data class SkippedInV01(
        val note: String = "Coming in v0.3 (Media3 HW H.265 · 4K supported)"
    ) : VideoEngineOutcome
}

interface VideoCompressionEngine {
    suspend fun processVideo(sourceUri: Uri, options: VideoTranscodeOptions): VideoEngineOutcome
}

object V01PlaceholderVideoEngine : VideoCompressionEngine {
    override suspend fun processVideo(
        sourceUri: Uri,
        options: VideoTranscodeOptions
    ): VideoEngineOutcome = VideoEngineOutcome.SkippedInV01()
}
