package io.github.marckuku.listentime.core.model

/** What the shared UI (mini player, notification, recent history, downloads) shows for an episode. */
interface PlaybackItem {
    /** `xmly:<id>` for episodes. */
    val key: String
    val title: String
    val subtitle: String
    val coverUrl: String?
}

sealed interface Playable : PlaybackItem {
    val durationSeconds: Double

    data class Episode(val track: Track, val album: Album) : Playable {
        override val key get() = track.key
        override val title get() = track.title.ifBlank { album.title }
        override val subtitle get() = album.title.ifBlank { track.albumTitle }
        override val coverUrl get() = track.coverUrl ?: album.coverUrl
        override val durationSeconds get() = track.durationSeconds
    }
}
