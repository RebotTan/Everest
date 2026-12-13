package io.github.marckuku.listentime.core.speech

import android.content.Context
import android.media.MediaDataSource
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class TranscriptError {
    ModelMissing,
    AudioUnavailable,
    DecodeFailed,
    RecognitionFailed,
}

sealed interface EpisodeTranscriptionState {
    data object Idle : EpisodeTranscriptionState
    data class Running(
        val cues: List<TranscriptCue>,
        val waitingForAudio: Boolean = false,
    ) : EpisodeTranscriptionState
    data class Ready(val transcript: GeneratedTranscript) : EpisodeTranscriptionState
    data class Failed(val error: TranscriptError) : EpisodeTranscriptionState
}

/**
 * Coordinates on-device episode transcription, model lifecycle, cached transcripts and per-album glossaries.
 */
class TranscriptManager(
    context: Context,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
) {
    val models = SpeechModelManager(context, scope)
    val speakerModels = SpeakerModelManager(context, scope)
    val glossaries = AlbumGlossaryStore(context)
    val store = GeneratedTranscriptStore(context)
    private val voiceProfiles = AlbumVoiceProfileStore(context)

    private val preferences = context.applicationContext.getSharedPreferences(PrefsName, Context.MODE_PRIVATE)
    private val mutableAutoTranscribe = MutableStateFlow(preferences.getBoolean(AutoTranscribeKey, true))
    /** Whether missing official transcripts should be transcribed automatically while in the foreground. */
    val autoTranscribe: StateFlow<Boolean> = mutableAutoTranscribe.asStateFlow()

    private val mutableSpeakerSeparation = MutableStateFlow(preferences.getBoolean(SpeakerSeparationKey, false))
    /** Whether multi-cast narration vs dialogue speaker separation is enabled. */
    val speakerSeparation: StateFlow<Boolean> = mutableSpeakerSeparation.asStateFlow()

    private val transcriber = SherpaTranscriber()
    private val lock = Any()
    private var activeJob: Job? = null
    private var activeTrack: String? = null
    private var activeAlbumId: String? = null
    private var activeIsManual: Boolean = false
    private var activeFollowBuffer: Boolean = false
    private var activeVoiceTracker: AlbumVoiceTracker? = null
    private var activeLatestCues: List<TranscriptCue> = emptyList()
    private var activeLatestRanges: List<TimeRange> = emptyList()
    private var activeLatestDurationMs: Long = 0L
    private var idleReleaseJob: Job? = null
    private val suppressedAutoTracks = HashSet<String>()
    private val failedAutoTracks = HashSet<String>()

    private val mutableStates = MutableStateFlow<Map<String, EpisodeTranscriptionState>>(emptyMap())
    val states: StateFlow<Map<String, EpisodeTranscriptionState>> = mutableStates.asStateFlow()

    init {
        if (mutableSpeakerSeparation.value) {
            speakerModels.ensureDenoiserIfOptedIn()
        }
    }

    fun setAutoTranscribe(enabled: Boolean) {
        if (mutableAutoTranscribe.value == enabled) return
        mutableAutoTranscribe.value = enabled
        preferences.edit().putBoolean(AutoTranscribeKey, enabled).apply()
        if (!enabled) pauseAutoIfRunning()
    }

    fun setSpeakerSeparation(enabled: Boolean) {
        if (mutableSpeakerSeparation.value == enabled) return
        mutableSpeakerSeparation.value = enabled
        preferences.edit().putBoolean(SpeakerSeparationKey, enabled).apply()
    }

    /** True when the user stopped, deleted, or failed an automatic run on [trackId] during this session. */
    fun isAutoSuppressed(trackId: String): Boolean = synchronized(lock) {
        trackId in suppressedAutoTracks || trackId in failedAutoTracks
    }

    /** True when [trackId] already has a complete generated transcript on disk or in memory. */
    fun hasCompletedTranscript(trackId: String): Boolean {
        val current = mutableStates.value[trackId]
        if (current is EpisodeTranscriptionState.Ready && current.transcript.complete) return true
        return store.read(trackId)?.complete == true
    }

    /** True when [trackId] is currently being transcribed. */
    fun isRunning(trackId: String): Boolean = synchronized(lock) { activeTrack == trackId }

    /** Loads any persisted transcript for [trackId] into [states] if not already running. */
    fun loadCached(trackId: String): GeneratedTranscript? {
        val current = mutableStates.value[trackId]
        if (current is EpisodeTranscriptionState.Ready) return current.transcript
        if (current is EpisodeTranscriptionState.Running) return null
        val saved = store.read(trackId) ?: return null
        setState(trackId, EpisodeTranscriptionState.Ready(saved))
        return saved
    }

    /**
     * Starts on-device transcription for a local downloaded [file].
     * Cancels any other running transcription so CPU and memory stay bounded on mobile devices.
     */
    fun transcribeFile(
        albumId: String,
        trackId: String,
        file: File,
        anchorPositionMs: Long,
        manual: Boolean = true,
        resetExisting: Boolean = false,
    ) {
        startTranscription(
            albumId = albumId,
            trackId = trackId,
            anchorPositionMs = anchorPositionMs,
            followBuffer = false,
            playbackPositionProvider = { anchorPositionMs },
            manual = manual,
            resetExisting = resetExisting,
        ) { AudioPcmDecoder.Input.LocalFile(file) }
    }

    /**
     * Starts on-device transcription backed strictly by playback's local disk cache (zero extra network traffic).
     * When [followBuffer] is true, waits calmly at playback's buffer frontier and follows seek jumps.
     */
    fun transcribeCacheStream(
        albumId: String,
        trackId: String,
        anchorPositionMs: Long,
        followBuffer: Boolean,
        playbackPositionProvider: () -> Long,
        isByteRangeCached: (startPos: Long, endPos: Long) -> Boolean = { _, _ -> false },
        manual: Boolean = true,
        resetExisting: Boolean = false,
        sourceFactory: (shouldAbort: () -> Boolean, onWaitingChanged: (Boolean) -> Unit) -> MediaDataSource,
    ) {
        startTranscription(
            albumId = albumId,
            trackId = trackId,
            anchorPositionMs = anchorPositionMs,
            followBuffer = followBuffer,
            playbackPositionProvider = playbackPositionProvider,
            manual = manual,
            resetExisting = resetExisting,
        ) { AudioPcmDecoder.Input.DataSource(isByteRangeCached, sourceFactory) }
    }

    fun reportAudioUnavailable(trackId: String) {
        setState(trackId, EpisodeTranscriptionState.Failed(TranscriptError.AudioUnavailable))
    }

    /**
     * Pauses any currently running automatic transcription (e.g. after leaving foreground/screen off) while leaving
     * user-initiated manual transcriptions untouched. Partial cues & covered intervals are preserved on disk.
     */
    fun pauseAutoIfRunning() {
        synchronized(lock) {
            if (activeTrack == null || activeIsManual) return
            cancelLocked(suppressForUser = false)
        }
    }

    /**
     * Saves and stops any buffer-following transcription whose episode is no longer the one being played,
     * so an old online episode never lingers waiting for audio or blocks automatic transcription of the next chapter.
     */
    fun releaseStaleFollowStream(currentTrackId: String?) {
        synchronized(lock) {
            val running = activeTrack ?: return
            if (!activeFollowBuffer || running == currentTrackId) return
            cancelLocked(suppressForUser = false)
        }
    }

    fun cancel(trackId: String? = null, byUser: Boolean = true) {
        synchronized(lock) {
            if (trackId != null && activeTrack != trackId) return
            cancelLocked(suppressForUser = byUser)
        }
    }

    fun deleteTranscript(trackId: String) {
        synchronized(lock) {
            suppressedAutoTracks += trackId
            if (activeTrack == trackId) cancelLocked(suppressForUser = true)
        }
        store.delete(trackId)
        setState(trackId, EpisodeTranscriptionState.Idle)
    }

    fun clearAllTranscripts() {
        cancel(byUser = false)
        store.clearAll()
        voiceProfiles.clearAll()
        mutableStates.value = emptyMap()
    }

    fun deleteModel() {
        cancel(byUser = false)
        scope.launch {
            transcriber.release()
            models.deleteModel()
        }
    }

    fun deleteSpeakerModel() {
        cancel(byUser = false)
        setSpeakerSeparation(false)
        scope.launch {
            transcriber.releaseSpeaker()
            speakerModels.deleteModel()
            voiceProfiles.clearAll()
        }
    }

    private fun cancelLocked(suppressForUser: Boolean) {
        val cancelledTrack = activeTrack ?: return
        val cancelledAlbum = activeAlbumId
        val trackerSnapshot = activeVoiceTracker?.snapshot()
        val partialCues = activeLatestCues
        val partialRanges = activeLatestRanges
        val partialDuration = activeLatestDurationMs
        transcriber.waitingCallback = null
        activeJob?.cancel()
        activeJob = null
        activeTrack = null
        activeAlbumId = null
        activeIsManual = false
        activeFollowBuffer = false
        activeVoiceTracker = null
        activeLatestCues = emptyList()
        activeLatestRanges = emptyList()
        activeLatestDurationMs = 0L
        if (suppressForUser) suppressedAutoTracks += cancelledTrack
        if (trackerSnapshot != null) voiceProfiles.save(trackerSnapshot)
        val saved = if ((partialCues.isNotEmpty() || partialRanges.isNotEmpty()) && cancelledAlbum != null) {
            val isDone = partialDuration > 0L && TimeRanges.isFullyCovered(partialRanges, partialDuration)
            GeneratedTranscript(
                trackId = cancelledTrack,
                albumId = cancelledAlbum,
                cues = partialCues,
                updatedAtMs = System.currentTimeMillis(),
                complete = isDone,
                durationMs = partialDuration,
                coveredRanges = partialRanges,
            ).also(store::save)
        } else {
            store.read(cancelledTrack)
        }
        if (saved != null) {
            setState(cancelledTrack, EpisodeTranscriptionState.Ready(saved))
        } else {
            setState(cancelledTrack, EpisodeTranscriptionState.Idle)
        }
        scheduleIdleReleaseLocked()
    }

    private fun startTranscription(
        albumId: String,
        trackId: String,
        anchorPositionMs: Long,
        followBuffer: Boolean,
        playbackPositionProvider: () -> Long,
        manual: Boolean,
        resetExisting: Boolean,
        inputFactory: () -> AudioPcmDecoder.Input,
    ) {
        val paths = models.modelPaths()
        if (paths == null) {
            if (manual) setState(trackId, EpisodeTranscriptionState.Failed(TranscriptError.ModelMissing))
            return
        }
        synchronized(lock) {
            if (manual) {
                suppressedAutoTracks -= trackId
                failedAutoTracks -= trackId
            } else {
                if (trackId in suppressedAutoTracks || trackId in failedAutoTracks) return
                if (activeTrack == trackId) return
                // Never interrupt a user-initiated offline full transcription with an automatic one,
                // but allow yielding a stale buffer-following stream belonging to a previous episode.
                if (activeTrack != null && activeIsManual && !(activeFollowBuffer && activeTrack != trackId)) return
            }
            idleReleaseJob?.cancel()
            idleReleaseJob = null
            if (activeTrack != null && activeTrack != trackId) {
                cancelLocked(suppressForUser = false)
            } else {
                transcriber.waitingCallback = null
                activeJob?.cancel()
            }
            val previous = if (resetExisting) null else store.read(trackId)
            val seedCues = previous?.cues.orEmpty()
            val seedRanges = previous?.coveredRanges.orEmpty()
            val seedDuration = previous?.durationMs ?: 0L
            val speakerPaths = if (mutableSpeakerSeparation.value) {
                speakerModels.ensureDenoiserIfOptedIn()
                speakerModels.modelPaths()
            } else {
                null
            }
            val voiceTracker = if (speakerPaths != null) AlbumVoiceTracker(voiceProfiles.read(albumId)) else null
            activeTrack = trackId
            activeAlbumId = albumId
            activeIsManual = manual
            activeFollowBuffer = followBuffer
            activeVoiceTracker = voiceTracker
            activeLatestCues = seedCues
            activeLatestRanges = seedRanges
            activeLatestDurationMs = seedDuration
            setState(trackId, EpisodeTranscriptionState.Running(seedCues, waitingForAudio = false))
            activeJob = scope.launch(Dispatchers.Default) {
                var lastSavedCueCount = seedCues.size
                var lastSavedRanges = seedRanges

                fun recordProgress(progress: TranscriptionProgress) {
                    val stillActive = synchronized(lock) {
                        if (activeTrack != trackId) return@synchronized false
                        activeLatestCues = progress.cues
                        activeLatestRanges = progress.coveredRanges
                        if (progress.durationMs > 0L) activeLatestDurationMs = progress.durationMs
                        true
                    }
                    if (!stillActive) return
                    setState(trackId, EpisodeTranscriptionState.Running(progress.cues, progress.waitingForAudio))
                    val shouldFlush = (progress.flushToDisk && (progress.cues.size != lastSavedCueCount || progress.coveredRanges != lastSavedRanges)) ||
                        (progress.cues.size - lastSavedCueCount >= PartialSaveBatch)
                    if (shouldFlush && (progress.cues.isNotEmpty() || progress.coveredRanges.isNotEmpty())) {
                        lastSavedCueCount = progress.cues.size
                        lastSavedRanges = progress.coveredRanges
                        if (voiceTracker != null) voiceProfiles.save(voiceTracker.snapshot())
                        store.save(
                            GeneratedTranscript(
                                trackId = trackId,
                                albumId = albumId,
                                cues = progress.cues,
                                updatedAtMs = System.currentTimeMillis(),
                                complete = false,
                                durationMs = progress.durationMs,
                                coveredRanges = progress.coveredRanges,
                            ),
                        )
                    }
                }

                transcriber.waitingCallback = { progress -> recordProgress(progress) }
                try {
                    val result = transcriber.transcribe(
                        paths = paths,
                        speakerPaths = speakerPaths,
                        voiceTracker = voiceTracker,
                        input = inputFactory(),
                        anchorPositionMs = anchorPositionMs,
                        existingCues = seedCues,
                        existingRanges = seedRanges,
                        existingDurationMs = seedDuration,
                        followBuffer = followBuffer,
                        playbackPositionProvider = playbackPositionProvider,
                        glossaryProvider = { glossaries.entriesFor(albumId) },
                        onProgress = { progress -> recordProgress(progress) },
                    )
                    val stillActive = coroutineContext.isActive && synchronized(lock) { activeTrack == trackId }
                    if (!stillActive) return@launch
                    if (voiceTracker != null) voiceProfiles.save(voiceTracker.snapshot())
                    val finished = GeneratedTranscript(
                        trackId = trackId,
                        albumId = albumId,
                        cues = result.cues,
                        updatedAtMs = System.currentTimeMillis(),
                        complete = result.complete,
                        durationMs = result.durationMs,
                        coveredRanges = result.coveredRanges,
                    )
                    store.save(finished)
                    setState(trackId, EpisodeTranscriptionState.Ready(finished))
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: IOException) {
                    val stillActive = coroutineContext.isActive && synchronized(lock) { activeTrack == trackId }
                    if (!stillActive) return@launch
                    if (!manual) synchronized(lock) { failedAutoTracks += trackId }
                    setState(trackId, EpisodeTranscriptionState.Failed(TranscriptError.DecodeFailed))
                } catch (_: Throwable) {
                    val stillActive = coroutineContext.isActive && synchronized(lock) { activeTrack == trackId }
                    if (!stillActive) return@launch
                    if (!manual) synchronized(lock) { failedAutoTracks += trackId }
                    setState(trackId, EpisodeTranscriptionState.Failed(TranscriptError.RecognitionFailed))
                } finally {
                    synchronized(lock) {
                        if (activeTrack == trackId) {
                            transcriber.waitingCallback = null
                            activeTrack = null
                            activeAlbumId = null
                            activeIsManual = false
                            activeFollowBuffer = false
                            activeVoiceTracker = null
                            activeLatestCues = emptyList()
                            activeLatestRanges = emptyList()
                            activeLatestDurationMs = 0L
                            activeJob = null
                            scheduleIdleReleaseLocked()
                        }
                    }
                }
            }
        }
    }

    private fun scheduleIdleReleaseLocked() {
        idleReleaseJob?.cancel()
        idleReleaseJob = scope.launch {
            delay(IdleReleaseMs)
            transcriber.release()
        }
    }

    private fun setState(trackId: String, state: EpisodeTranscriptionState) {
        synchronized(lock) {
            val next = mutableStates.value.toMutableMap()
            if (state is EpisodeTranscriptionState.Idle) next.remove(trackId) else next[trackId] = state
            mutableStates.value = next
        }
    }

    companion object {
        private const val PrefsName = "speech-settings"
        private const val AutoTranscribeKey = "auto_transcribe"
        private const val SpeakerSeparationKey = "speaker_separation"
        private const val PartialSaveBatch = 20
        private const val IdleReleaseMs = 90_000L
    }
}
