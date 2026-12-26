package neiro.kit.audio

import eu.kanade.tachiyomi.source.model.Page

/**
 * A background music track associated with a chapter page.
 *
 * [id] uniquely identifies the track and keys the media cache. For online tracks, [id] is
 * [Page.musicKey] (never the resolved URL, which may be short-lived), and [page] is passed to
 * [eu.kanade.tachiyomi.source.online.HttpSource.getMusicRequest] right before playback.
 * For downloaded tracks, [localUri] points to the stored audio file.
 */
class BgmTrack private constructor(
    val id: String,
    val page: Page?,
    val localUri: String?,
) {
    override fun equals(other: Any?): Boolean =
        other is BgmTrack && other.id == id && other.localUri == localUri

    override fun hashCode(): Int = 31 * id.hashCode() + (localUri?.hashCode() ?: 0)

    override fun toString(): String = "BgmTrack($id)"

    companion object {
        /** Returns the online track cued by [page], or `null` if [Page.musicKey] is null/blank. */
        fun online(page: Page): BgmTrack? =
            page.musicKey?.takeIf { it.isNotBlank() }?.let { BgmTrack(it, page, null) }

        /** Returns a track backed by a locally downloaded audio file or URI. */
        fun downloaded(uri: String): BgmTrack = BgmTrack(uri, null, uri)
    }
}
