package neiro.kit.audio

import kotlinx.serialization.Serializable

internal const val BGM_INFO_FILE = "bgm.json"
internal const val BGM_FILE_PREFIX = "bgm_"

/**
 * Sidecar manifest written alongside downloaded chapter pages to map page filenames
 * to their cued audio track IDs and local audio filenames.
 */
@Serializable
data class BgmInfo(
    val cues: Map<String, String> = emptyMap(),
    val files: Map<String, String> = emptyMap(),
)
