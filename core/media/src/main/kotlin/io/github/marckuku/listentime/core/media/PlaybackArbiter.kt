package io.github.marckuku.listentime.core.media

import android.content.Context
import androidx.annotation.MainThread
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import io.github.marckuku.listentime.core.model.Playable
import io.github.marckuku.listentime.core.model.PlaybackItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

/**
 * Everything the mini player, the full player and the system notification show, from one place so the three of them
 * cannot disagree about what is playing.
 */
data class NowPlaying(
    val item: PlaybackItem? = null,
    val phase: PlaybackPhase = PlaybackPhase.Idle,
    val wantsToPlay: Boolean = false,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val canSeek: Boolean = false,
    val errorCode: String? = null,
    /** The album's queue is still loading, so the play key has nothing to toggle yet. */
    val isLoadingQueue: Boolean = false,
    /**
     * What the keys would move to, so the mini player can show the neighbour under the listener's finger before the
     * next episode is really there. Null where it is not known, an album's next page being the usual case.
     */
    val previous: PlaybackItem? = null,
    val next: PlaybackItem? = null,
) {
    val progress: Float get() = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
    val active: Boolean get() = item != null
}

/** From where a previous episode starts again instead of going back, as the system's player keys do. */
const val PlaybackRestartThresholdMs = 3_000L

/** Thin bridge exposing episode playback state and commands to the mini player and [PlaybackService]. */
@MainThread
@androidx.annotation.OptIn(UnstableApi::class)
class PlaybackArbiter(
    context: Context,
    private val episodes: PlaybackController,
    private val cache: EpisodeMediaCache,
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /** What is playing: the single state the UI and the system session read. */
    val nowPlaying: StateFlow<NowPlaying> = combine(episodes.state, episodes.queue) { episode, queue ->
        val selection = episode.selection
        if (selection != null) {
            NowPlaying(
                item = selection,
                phase = episode.phase,
                wantsToPlay = episode.wantsToPlay,
                positionMs = episode.positionMs,
                durationMs = episode.durationMs,
                canSeek = episode.canSeek,
                errorCode = episode.errorCode,
                isLoadingQueue = queue.isLoading,
                previous = episodeNeighbour(selection, queue, step = -1),
                next = episodeNeighbour(selection, queue, step = 1),
            )
        } else {
            NowPlaying()
        }
    }.stateIn(scope, SharingStarted.Eagerly, NowPlaying())

    /** An episode one step away in the album's queue; it does not wrap, an album starting and ending where it does. */
    private fun episodeNeighbour(selection: Playable.Episode, queue: PlaybackQueueState, step: Int): Playable? {
        val index = queue.items.indexOfFirst { it.id == selection.track.id }
        if (index < 0) return null
        return queue.items.getOrNull(index + step)?.let { track -> Playable.Episode(track, selection.album) }
    }

    internal fun attach(player: ExoPlayer) {
        val wakeLock = TransitionWakeLock(appContext)
        episodes.attach(
            player = player,
            prefetchTransport = prefetchTransport(appContext, cache),
            transitionWakeLock = wakeLock,
        )
    }

    internal fun detach(player: ExoPlayer) {
        episodes.detach(player)
    }

    fun toggle() = episodes.toggle()

    fun play() = episodes.resume()

    fun pause() = episodes.pause()

    fun stop() = episodes.stop()

    fun next() = episodes.nextEpisode()

    /**
     * The previous item itself, for the mini player: a listener who swiped back has already seen what it holds, so it
     * goes back rather than starting the current one again as the system's previous key does.
     */
    fun previousItem() = episodes.previousEpisode()

    /** The previous key of a player: one that is under way starts again, one that has not begun goes back. */
    fun previous() {
        if (episodes.state.value.positionMs > PlaybackRestartThresholdMs) episodes.seekTo(0) else episodes.previousEpisode()
    }

    fun seekToStart() = episodes.seekTo(0)

    /** Whether a next episode exists, which the album's queue decides rather than the player. */
    fun hasNext(): Boolean = episodes.queue.value.hasNext

    /** True while auto-advancing or resolving the next episode so MediaSessionService stays foreground. */
    internal fun isTransitioning(): Boolean = episodes.isTransitioning

    internal data class SessionChange(
        val hasNext: Boolean,
        val transitioning: Boolean,
    )

    internal val commits = combine(episodes.state, episodes.queue) { _, _ ->
        SessionChange(hasNext(), isTransitioning())
    }
}
