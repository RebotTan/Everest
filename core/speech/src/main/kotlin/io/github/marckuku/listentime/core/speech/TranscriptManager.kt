package io.github.marckuku.listentime.core.speech

import android.content.Context
import android.media.MediaDataSource
import io.github.marckuku.listentime.core.ai.AiSettingsStore
import io.github.marckuku.listentime.core.ai.LlmClient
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
        val refinedCues: List<TranscriptCue> = emptyList(),
        val refinedRanges: List<TimeRange> = emptyList(),
        val glossarySuggestions: List<GlossarySuggestion> = emptyList(),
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
    val aiSettings: AiSettingsStore? = null,
    val aiClient: LlmClient? = null,
) {
    val models = SpeechModelManager(context, scope)
    val glossaries = AlbumGlossaryStore(context)
    val store = GeneratedTranscriptStore(context)

    private val preferences = context.applicationContext.getSharedPreferences(PrefsName, Context.MODE_PRIVATE)
    private val mutableAutoTranscribe = MutableStateFlow(preferences.getBoolean(AutoTranscribeKey, false))
    /** Whether missing official transcripts should be transcribed automatically while in the foreground. */
    val autoTranscribe: StateFlow<Boolean> = mutableAutoTranscribe.asStateFlow()

    private val transcriber = SherpaTranscriber()
    private val lock = Any()
    private var activeJob: Job? = null
    private var activeTrack: String? = null
    private var activeAlbumId: String? = null
    private var activeIsManual: Boolean = false
    private var activeFollowBuffer: Boolean = false
    private var activeLatestCues: List<TranscriptCue> = emptyList()
    private var activeLatestRanges: List<TimeRange> = emptyList()
    private var activeLatestDurationMs: Long = 0L
    private var activeAlbumTitle: String = ""
    private var activeEpisodeTitle: String = ""
    private var activeAlbumIntro: String? = null
    private var idleReleaseJob: Job? = null
    private val suppressedAutoTracks = HashSet<String>()
    private val failedAutoTracks = HashSet<String>()

    private val refineLock = Any()
    private val refineJobs = HashMap<String, Job>()
    private val mutableRefineStates = MutableStateFlow<Map<String, TranscriptRefineState>>(emptyMap())
    val refiningStates: StateFlow<Map<String, TranscriptRefineState>> = mutableRefineStates.asStateFlow()

    private val mutableStates = MutableStateFlow<Map<String, EpisodeTranscriptionState>>(emptyMap())
    val states: StateFlow<Map<String, EpisodeTranscriptionState>> = mutableStates.asStateFlow()

    fun setAutoTranscribe(enabled: Boolean) {
        if (enabled && !preferences.getBoolean(AutoTranscribePromptedKey, false)) {
            preferences.edit().putBoolean(AutoTranscribePromptedKey, true).apply()
        }
        if (mutableAutoTranscribe.value == enabled) return
        mutableAutoTranscribe.value = enabled
        preferences.edit().putBoolean(AutoTranscribeKey, enabled).apply()
        if (!enabled) pauseAutoIfRunning()
    }

    /** True once per install: when auto-transcribe is still off and the user has not yet seen the opt-in prompt. */
    fun shouldPromptAutoTranscribe(): Boolean =
        !mutableAutoTranscribe.value && !preferences.getBoolean(AutoTranscribePromptedKey, false)

    /** Permanently records that the one-time auto-transcribe prompt has been shown. */
    fun markAutoTranscribePrompted() {
        if (!preferences.getBoolean(AutoTranscribePromptedKey, false)) {
            preferences.edit().putBoolean(AutoTranscribePromptedKey, true).apply()
        }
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

    /** True when [transcript] already covers playback from [positionMs] continuously through the episode end. */
    fun isTailCovered(transcript: GeneratedTranscript, positionMs: Long): Boolean =
        transcript.complete || TimeRanges.isTailCovered(transcript.coveredRanges, positionMs, transcript.durationMs)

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
        albumTitle: String = "",
        episodeTitle: String = "",
        albumIntro: String? = null,
    ) {
        startTranscription(
            albumId = albumId,
            trackId = trackId,
            anchorPositionMs = anchorPositionMs,
            followBuffer = false,
            playbackPositionProvider = { anchorPositionMs },
            manual = manual,
            resetExisting = resetExisting,
            albumTitle = albumTitle,
            episodeTitle = episodeTitle,
            albumIntro = albumIntro,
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
        isFullyCached: () -> Boolean = { false },
        hasActiveWriter: () -> Boolean = { false },
        isPlaybackEnded: () -> Boolean = { false },
        manual: Boolean = true,
        resetExisting: Boolean = false,
        albumTitle: String = "",
        episodeTitle: String = "",
        albumIntro: String? = null,
        sourceFactory: (followBuffer: Boolean, shouldAbort: () -> Boolean, onWaitingChanged: (Boolean) -> Unit) -> MediaDataSource,
    ) {
        startTranscription(
            albumId = albumId,
            trackId = trackId,
            anchorPositionMs = anchorPositionMs,
            followBuffer = followBuffer,
            playbackPositionProvider = playbackPositionProvider,
            manual = manual,
            resetExisting = resetExisting,
            albumTitle = albumTitle,
            episodeTitle = episodeTitle,
            albumIntro = albumIntro,
        ) {
            AudioPcmDecoder.Input.DataSource(
                isByteRangeCached = isByteRangeCached,
                isFullyCached = isFullyCached,
                hasActiveWriter = hasActiveWriter,
                isPlaybackEnded = isPlaybackEnded,
                sourceFactory = sourceFactory,
            )
        }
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
        cancelRefine(trackId)
        synchronized(lock) {
            suppressedAutoTracks += trackId
            if (activeTrack == trackId) cancelLocked(suppressForUser = true)
        }
        store.delete(trackId)
        setState(trackId, EpisodeTranscriptionState.Idle)
    }

    fun clearAllTranscripts() {
        cancelAllRefines()
        cancel(byUser = false)
        store.clearAll()
        mutableStates.value = emptyMap()
    }

    /**
     * Refines an episode's generated transcript in sliding windows of [TranscriptRefiner.WindowSize] cues.
     * Safe to invoke manually at any time; preserves raw [GeneratedTranscript.cues] untouched.
     */
    fun refineEpisode(
        albumId: String,
        albumTitle: String,
        trackId: String,
        episodeTitle: String = "",
        albumIntro: String? = null,
        resetExisting: Boolean = true,
    ) {
        val client = aiClient ?: return
        val cfg = aiSettings?.config?.value ?: return
        if (!cfg.isConfigured) return
        val base = loadCached(trackId) ?: return
        if (base.cues.isEmpty()) return

        synchronized(refineLock) {
            refineJobs[trackId]?.cancel()
            val totalRaw = base.cues.size
            val initialDone = if (resetExisting) 0 else countRefinedRawCues(base.cues, base.refinedRanges)
            setRefineState(trackId, TranscriptRefineState.Running(refinedCues = initialDone, totalCues = totalRaw, refinedUpToMs = 0L))
            refineJobs[trackId] = scope.launch(Dispatchers.IO) {
                try {
                    var working = if (resetExisting) {
                        base.copy(refinedCues = emptyList(), refinedRanges = emptyList(), glossarySuggestions = emptyList())
                    } else {
                        base
                    }
                    if (resetExisting) commitRefined(working)

                    val rawCues = working.cues.sortedBy { it.startMs }
                    var idx = 0
                    var windowsDone = 0
                    while (idx < rawCues.size) {
                        val end = minOf(idx + TranscriptRefiner.WindowSize, rawCues.size)
                        val slice = rawCues.subList(idx, end)
                        if (!resetExisting && slice.all { cue ->
                                TimeRanges.contains(working.refinedRanges, (cue.startMs + cue.endMs) / 2L)
                            }
                        ) {
                            idx = end
                            continue
                        }
                        val contextPrefix = working.refinedCues.filter { it.endMs <= slice.first().startMs + 500L }
                            .takeLast(TranscriptRefiner.ContextOverlap)
                        val result = TranscriptRefiner.refineWindow(
                            client = client,
                            albumTitle = albumTitle,
                            episodeTitle = episodeTitle,
                            albumIntro = albumIntro,
                            glossary = glossaries.entriesFor(albumId),
                            contextPrefix = contextPrefix,
                            windowCues = slice,
                        ).getOrElse { err ->
                            if (err is CancellationException) throw err
                            setRefineState(trackId, TranscriptRefineState.Failed(err.message?.trim()?.take(80)))
                            return@launch
                        }
                        val latest = store.read(trackId) ?: working
                        working = mergeRefinedResult(latest, result)
                        commitRefined(working)
                        windowsDone++
                        val doneNow = countRefinedRawCues(working.cues, working.refinedRanges)
                        setRefineState(
                            trackId,
                            TranscriptRefineState.Running(
                                refinedCues = doneNow,
                                totalCues = working.cues.size,
                                refinedUpToMs = result.coveredRange.endMs,
                            ),
                        )
                        idx = end
                    }
                    val finalDone = countRefinedRawCues(working.cues, working.refinedRanges)
                    if (windowsDone > 0) {
                        setRefineState(
                            trackId,
                            TranscriptRefineState.Completed(
                                refinedCues = finalDone,
                                totalCues = working.cues.size,
                                suggestionCount = working.glossarySuggestions.size,
                            ),
                        )
                    } else {
                        setRefineState(trackId, TranscriptRefineState.Idle)
                    }
                } catch (cancelled: CancellationException) {
                    setRefineState(trackId, TranscriptRefineState.Idle)
                    throw cancelled
                } catch (err: Throwable) {
                    setRefineState(trackId, TranscriptRefineState.Failed(err.message?.trim()?.take(80)))
                } finally {
                    synchronized(refineLock) {
                        if (refineJobs[trackId]?.isActive == false) refineJobs.remove(trackId)
                    }
                }
            }
        }
    }

    fun cancelRefine(trackId: String) {
        synchronized(refineLock) {
            refineJobs.remove(trackId)?.cancel()
        }
        setRefineState(trackId, TranscriptRefineState.Idle)
    }

    fun dismissRefineNotice(trackId: String) {
        synchronized(refineLock) {
            val cur = mutableRefineStates.value[trackId]
            if (cur is TranscriptRefineState.Completed || cur is TranscriptRefineState.Failed) {
                setRefineState(trackId, TranscriptRefineState.Idle)
            }
        }
    }

    fun acceptGlossarySuggestions(albumId: String, albumTitle: String, trackId: String): Int {
        val saved = store.read(trackId) ?: return 0
        val items = saved.glossarySuggestions
        if (items.isEmpty()) return 0
        var added = 0
        for (item in items) {
            if (glossaries.addAlias(albumId, albumTitle, item.wrong, item.right)) added++
            if (item.pronoun != GlossaryPronoun.None) {
                glossaries.setPronoun(albumId, albumTitle, item.right, item.pronoun)
            }
        }
        commitRefined(saved.copy(glossarySuggestions = emptyList()))
        return added
    }

    fun dismissGlossarySuggestions(trackId: String) {
        val saved = store.read(trackId) ?: return
        if (saved.glossarySuggestions.isEmpty()) return
        commitRefined(saved.copy(glossarySuggestions = emptyList()))
    }

    private fun cancelAllRefines() {
        synchronized(refineLock) {
            refineJobs.values.forEach { it.cancel() }
            refineJobs.clear()
        }
        mutableRefineStates.value = emptyMap()
    }

    private fun maybeTriggerAutoSlidingRefine(
        albumId: String,
        albumTitle: String,
        trackId: String,
        episodeTitle: String,
        albumIntro: String?,
        forceFlush: Boolean,
    ) {
        val client = aiClient ?: return
        val cfg = aiSettings?.config?.value ?: return
        if (!cfg.isConfigured || !cfg.asrRefineAutoEnabled) return

        synchronized(refineLock) {
            if (refineJobs[trackId]?.isActive == true) return
            val snapshot = snapshotCuesForRefine(trackId) ?: return
            val unrefined = findNextUnrefinedWindow(snapshot.cues, snapshot.refinedRanges, forceFlush) ?: return
            val initDone = countRefinedRawCues(snapshot.cues, snapshot.refinedRanges)
            setRefineState(
                trackId,
                TranscriptRefineState.Running(
                    refinedCues = initDone,
                    totalCues = snapshot.cues.size,
                    refinedUpToMs = unrefined.first().startMs,
                ),
            )
            refineJobs[trackId] = scope.launch(Dispatchers.IO) {
                try {
                    var currentFlush = forceFlush
                    var windowsDone = 0
                    var lastUpdated: GeneratedTranscript? = null
                    while (true) {
                        val latest = snapshotCuesForRefine(trackId) ?: break
                        val window = findNextUnrefinedWindow(latest.cues, latest.refinedRanges, currentFlush) ?: break
                        val contextPrefix = latest.refinedCues
                            .filter { it.endMs <= window.first().startMs + 500L }
                            .takeLast(TranscriptRefiner.ContextOverlap)
                        val result = TranscriptRefiner.refineWindow(
                            client = client,
                            albumTitle = albumTitle,
                            episodeTitle = episodeTitle,
                            albumIntro = albumIntro,
                            glossary = glossaries.entriesFor(albumId),
                            contextPrefix = contextPrefix,
                            windowCues = window,
                        ).getOrElse { err ->
                            if (err is CancellationException) throw err
                            setRefineState(trackId, TranscriptRefineState.Failed(err.message?.trim()?.take(80)))
                            return@launch
                        }
                        val diskOrLive = store.read(trackId) ?: latest
                        val updated = mergeRefinedResult(diskOrLive, result)
                        commitRefined(updated)
                        lastUpdated = updated
                        windowsDone++
                        val doneNow = countRefinedRawCues(updated.cues, updated.refinedRanges)
                        setRefineState(
                            trackId,
                            TranscriptRefineState.Running(
                                refinedCues = doneNow,
                                totalCues = updated.cues.size,
                                refinedUpToMs = result.coveredRange.endMs,
                            ),
                        )
                        currentFlush = forceFlush || !isRunning(trackId)
                    }
                    if (windowsDone > 0 && lastUpdated != null && !isRunning(trackId)) {
                        val finalDone = countRefinedRawCues(lastUpdated.cues, lastUpdated.refinedRanges)
                        setRefineState(
                            trackId,
                            TranscriptRefineState.Completed(
                                refinedCues = finalDone,
                                totalCues = lastUpdated.cues.size,
                                suggestionCount = lastUpdated.glossarySuggestions.size,
                            ),
                        )
                    } else {
                        setRefineState(trackId, TranscriptRefineState.Idle)
                    }
                } catch (cancelled: CancellationException) {
                    setRefineState(trackId, TranscriptRefineState.Idle)
                    throw cancelled
                } catch (err: Throwable) {
                    setRefineState(trackId, TranscriptRefineState.Failed(err.message?.trim()?.take(80)))
                } finally {
                    synchronized(refineLock) {
                        refineJobs.remove(trackId)
                    }
                }
            }
        }
    }

    private fun snapshotCuesForRefine(trackId: String): GeneratedTranscript? {
        val saved = store.read(trackId)
        val live = mutableStates.value[trackId]
        return when {
            live is EpisodeTranscriptionState.Running -> {
                val baseCues = live.cues
                if (baseCues.isEmpty()) return null
                (saved ?: GeneratedTranscript(
                    trackId = trackId,
                    albumId = synchronized(lock) { activeAlbumId.orEmpty() },
                    cues = baseCues,
                    updatedAtMs = System.currentTimeMillis(),
                    complete = false,
                )).copy(
                    cues = baseCues,
                    refinedCues = saved?.refinedCues ?: live.refinedCues,
                    refinedRanges = saved?.refinedRanges ?: live.refinedRanges,
                    glossarySuggestions = saved?.glossarySuggestions ?: live.glossarySuggestions,
                )
            }
            saved != null -> saved
            live is EpisodeTranscriptionState.Ready -> live.transcript
            else -> null
        }
    }

    private fun findNextUnrefinedWindow(
        cues: List<TranscriptCue>,
        refinedRanges: List<TimeRange>,
        forceFlush: Boolean,
    ): List<TranscriptCue>? {
        if (cues.isEmpty()) return null
        val sorted = cues.sortedBy { it.startMs }
        val unrefined = sorted.filterNot { cue ->
            val mid = (cue.startMs + cue.endMs) / 2L
            TimeRanges.contains(refinedRanges, mid)
        }
        if (unrefined.isEmpty()) return null
        if (!forceFlush && unrefined.size < TranscriptRefiner.WindowSize) return null
        return unrefined.take(TranscriptRefiner.WindowSize)
    }

    private fun mergeRefinedResult(
        base: GeneratedTranscript,
        result: WindowRefineResult,
    ): GeneratedTranscript {
        val mergedCues = TimeRanges.mergeCues(base.refinedCues, result.cues, result.coveredRange)
        val mergedRanges = TimeRanges.merge(base.refinedRanges + result.coveredRange)
        val existingPairs = base.glossarySuggestions.mapTo(HashSet()) { it.wrong to it.right }
        val mergedSuggestions = base.glossarySuggestions + result.suggestions.filter { (it.wrong to it.right) !in existingPairs }
        return base.copy(
            updatedAtMs = System.currentTimeMillis(),
            refinedCues = mergedCues,
            refinedRanges = mergedRanges,
            glossarySuggestions = mergedSuggestions.take(16),
        )
    }

    private fun countRefinedRawCues(cues: List<TranscriptCue>, refinedRanges: List<TimeRange>): Int {
        if (cues.isEmpty() || refinedRanges.isEmpty()) return 0
        return cues.count { cue -> TimeRanges.contains(refinedRanges, (cue.startMs + cue.endMs) / 2L) }
    }

    private fun commitRefined(updated: GeneratedTranscript) {
        store.save(updated)
        synchronized(lock) {
            val current = mutableStates.value[updated.trackId]
            val nextState = when (current) {
                is EpisodeTranscriptionState.Running -> current.copy(
                    refinedCues = updated.refinedCues,
                    refinedRanges = updated.refinedRanges,
                    glossarySuggestions = updated.glossarySuggestions,
                )
                else -> EpisodeTranscriptionState.Ready(updated)
            }
            val nextMap = mutableStates.value.toMutableMap()
            nextMap[updated.trackId] = nextState
            mutableStates.value = nextMap
        }
    }

    private fun setRefineState(trackId: String, state: TranscriptRefineState) {
        synchronized(refineLock) {
            val next = mutableRefineStates.value.toMutableMap()
            if (state is TranscriptRefineState.Idle) next.remove(trackId) else next[trackId] = state
            mutableRefineStates.value = next
        }
    }

    fun deleteModel() {
        cancel(byUser = false)
        scope.launch {
            transcriber.release()
            models.deleteModel()
        }
    }

    private fun cancelLocked(suppressForUser: Boolean) {
        val cancelledTrack = activeTrack ?: return
        val cancelledAlbum = activeAlbumId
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
        activeLatestCues = emptyList()
        activeLatestRanges = emptyList()
        activeLatestDurationMs = 0L
        if (suppressForUser) suppressedAutoTracks += cancelledTrack
        val saved = if ((partialCues.isNotEmpty() || partialRanges.isNotEmpty()) && cancelledAlbum != null) {
            val existingDisk = store.read(cancelledTrack)
            val isDone = partialDuration > 0L && TimeRanges.isFullyCovered(partialRanges, partialDuration)
            GeneratedTranscript(
                trackId = cancelledTrack,
                albumId = cancelledAlbum,
                cues = partialCues,
                updatedAtMs = System.currentTimeMillis(),
                complete = isDone,
                durationMs = partialDuration,
                coveredRanges = partialRanges,
                refinedCues = existingDisk?.refinedCues.orEmpty(),
                refinedRanges = existingDisk?.refinedRanges.orEmpty(),
                glossarySuggestions = existingDisk?.glossarySuggestions.orEmpty(),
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
        albumTitle: String,
        episodeTitle: String,
        albumIntro: String?,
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
            val seedRefined = previous?.refinedCues.orEmpty()
            val seedRefinedRanges = previous?.refinedRanges.orEmpty()
            val seedSuggestions = previous?.glossarySuggestions.orEmpty()
            if (resetExisting) cancelRefine(trackId)
            activeTrack = trackId
            activeAlbumId = albumId
            activeAlbumTitle = albumTitle
            activeEpisodeTitle = episodeTitle
            activeAlbumIntro = albumIntro
            activeIsManual = manual
            activeFollowBuffer = followBuffer
            activeLatestCues = seedCues
            activeLatestRanges = seedRanges
            activeLatestDurationMs = seedDuration
            setState(
                trackId,
                EpisodeTranscriptionState.Running(
                    cues = seedCues,
                    waitingForAudio = false,
                    refinedCues = seedRefined,
                    refinedRanges = seedRefinedRanges,
                    glossarySuggestions = seedSuggestions,
                ),
            )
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
                    val currentRunning = mutableStates.value[trackId] as? EpisodeTranscriptionState.Running
                    setState(
                        trackId,
                        EpisodeTranscriptionState.Running(
                            cues = progress.cues,
                            waitingForAudio = progress.waitingForAudio,
                            refinedCues = currentRunning?.refinedCues.orEmpty(),
                            refinedRanges = currentRunning?.refinedRanges.orEmpty(),
                            glossarySuggestions = currentRunning?.glossarySuggestions.orEmpty(),
                        ),
                    )
                    val shouldFlush = (progress.flushToDisk && (progress.cues.size != lastSavedCueCount || progress.coveredRanges != lastSavedRanges)) ||
                        (progress.cues.size - lastSavedCueCount >= PartialSaveBatch)
                    if (shouldFlush && (progress.cues.isNotEmpty() || progress.coveredRanges.isNotEmpty())) {
                        lastSavedCueCount = progress.cues.size
                        lastSavedRanges = progress.coveredRanges
                        val existingDisk = store.read(trackId)
                        store.save(
                            GeneratedTranscript(
                                trackId = trackId,
                                albumId = albumId,
                                cues = progress.cues,
                                updatedAtMs = System.currentTimeMillis(),
                                complete = false,
                                durationMs = progress.durationMs,
                                coveredRanges = progress.coveredRanges,
                                refinedCues = existingDisk?.refinedCues.orEmpty(),
                                refinedRanges = existingDisk?.refinedRanges.orEmpty(),
                                glossarySuggestions = existingDisk?.glossarySuggestions.orEmpty(),
                            ),
                        )
                    }
                    maybeTriggerAutoSlidingRefine(
                        albumId = albumId,
                        albumTitle = albumTitle,
                        trackId = trackId,
                        episodeTitle = episodeTitle,
                        albumIntro = albumIntro,
                        forceFlush = progress.waitingForAudio,
                    )
                }

                transcriber.waitingCallback = { progress -> recordProgress(progress) }
                try {
                    val result = transcriber.transcribe(
                        paths = paths,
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
                    val existingDisk = store.read(trackId)
                    val finished = GeneratedTranscript(
                        trackId = trackId,
                        albumId = albumId,
                        cues = result.cues,
                        updatedAtMs = System.currentTimeMillis(),
                        complete = result.complete,
                        durationMs = result.durationMs,
                        coveredRanges = result.coveredRanges,
                        refinedCues = existingDisk?.refinedCues.orEmpty(),
                        refinedRanges = existingDisk?.refinedRanges.orEmpty(),
                        glossarySuggestions = existingDisk?.glossarySuggestions.orEmpty(),
                    )
                    store.save(finished)
                    setState(trackId, EpisodeTranscriptionState.Ready(finished))
                    maybeTriggerAutoSlidingRefine(
                        albumId = albumId,
                        albumTitle = albumTitle,
                        trackId = trackId,
                        episodeTitle = episodeTitle,
                        albumIntro = albumIntro,
                        forceFlush = true,
                    )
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
        private const val AutoTranscribePromptedKey = "auto_transcribe_prompted"
        private const val PartialSaveBatch = 20
        private const val IdleReleaseMs = 90_000L
    }
}
