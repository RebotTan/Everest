package io.github.marckuku.listentime.core.media

import java.io.File

/**
 * Already-available audio for an episode, obtained without resolving a new paid link or charging listening time.
 */
sealed interface EpisodeAudioSource {
    data class LocalFile(val file: File) : EpisodeAudioSource
    /**
     * Reads strictly from [EpisodeMediaCache] with zero upstream network traffic.
     * When [fullyCached] is true, the entire episode is already on disk; otherwise ASR follows playback buffering.
     */
    data class CachedStream(val cacheKey: String, val fullyCached: Boolean) : EpisodeAudioSource
}
