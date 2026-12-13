package io.github.marckuku.listentime.core.speech

import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineTransducerModelConfig
import com.k2fsa.sherpa.onnx.SileroVadModelConfig
import com.k2fsa.sherpa.onnx.Vad
import com.k2fsa.sherpa.onnx.VadModelConfig
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal data class TranscriptionProgress(
    val cues: List<TranscriptCue>,
    val coveredRanges: List<TimeRange>,
    val durationMs: Long,
    val waitingForAudio: Boolean,
    val flushToDisk: Boolean,
)

internal data class TranscriptionResult(
    val cues: List<TranscriptCue>,
    val coveredRanges: List<TimeRange>,
    val durationMs: Long,
    val complete: Boolean,
)

/**
 * Runs Silero VAD + X-ASR Zipformer Transducer (int8, zh-en-punct) via sherpa-onnx with native hotwords
 * (`modified_beam_search`) to turn an episode's audio into timestamped cues.
 *
 * Supports two modes:
 * - **Offline full mode (`followBuffer = false`)**: for downloaded or fully-cached episodes; transcribes every
 *   uncovered gap (anchor-first `[pos - 15s, end)` then `[0, anchor)`) until the entire episode is complete.
 * - **Buffer-following mode (`followBuffer = true`)**: for online streaming episodes; strictly reads playback's local
 *   disk cache with zero extra network traffic, waits calmly at the buffer frontier, and follows user seeks into any
 *   uncovered interval while merging cues incrementally.
 */
internal class SherpaTranscriber {
    private val engineLock = Mutex()
    private var loadedPaths: SpeechModelPaths? = null
    private var loadedSpeakerPaths: SpeakerModelPaths? = null
    private var recognizer: OfflineRecognizer? = null
    private var vad: Vad? = null
    private var diarizer: SpeakerDiarizer? = null
    private var hotwordsFormatter: HotwordsFormatter? = null

    suspend fun transcribe(
        paths: SpeechModelPaths,
        speakerPaths: SpeakerModelPaths? = null,
        voiceTracker: AlbumVoiceTracker? = null,
        input: AudioPcmDecoder.Input,
        anchorPositionMs: Long,
        existingCues: List<TranscriptCue>,
        existingRanges: List<TimeRange>,
        existingDurationMs: Long,
        followBuffer: Boolean,
        playbackPositionProvider: () -> Long,
        glossaryProvider: () -> List<GlossaryEntry>,
        onProgress: suspend (TranscriptionProgress) -> Unit,
    ): TranscriptionResult = engineLock.withLock {
        val engine = ensureLoaded(paths, speakerPaths)
        val activeDiarizer = if (voiceTracker != null) engine.diarizer else null
        val cueClusters = HashMap<Long, Int>()
        var mergedCues = existingCues.sortedBy { it.startMs }
        var mergedRanges = TimeRanges.merge(existingRanges)
        var knownDurationMs = existingDurationMs

        fun relabelList(list: List<TranscriptCue>): List<TranscriptCue> {
            if (voiceTracker == null || cueClusters.isEmpty()) return list
            var changed = false
            val updated = list.map { cue ->
                val clusterId = cueClusters[cue.startMs] ?: return@map cue
                val (speakerId, tone) = voiceTracker.roleForCluster(clusterId)
                if (cue.speakerId == speakerId && cue.voiceTone == tone) {
                    cue
                } else {
                    changed = true
                    cue.copy(speakerId = speakerId, voiceTone = tone)
                }
            }
            return if (changed) updated else list
        }

        // Cache the formatted hotwords string per glossary snapshot so live edits apply on the next segment.
        var lastEntries: List<GlossaryEntry>? = null
        var cachedHotwords = ""
        fun currentHotwords(): String {
            val entries = glossaryProvider()
            if (entries != lastEntries) {
                lastEntries = entries
                cachedHotwords = engine.hotwords.format(entries)
            }
            return cachedHotwords
        }

        if (!followBuffer) {
            return@withLock runOfflineFull(
                engine = engine,
                diarizer = activeDiarizer,
                voiceTracker = voiceTracker,
                cueClusters = cueClusters,
                relabelList = ::relabelList,
                input = input,
                anchorPositionMs = anchorPositionMs,
                initialCues = mergedCues,
                initialRanges = mergedRanges,
                initialDurationMs = knownDurationMs,
                hotwordsProvider = ::currentHotwords,
                onProgress = onProgress,
            )
        }

        // Buffer-following mode: follow playback's local cache frontier and seek jumps until fully covered or cancelled.
        while (true) {
            coroutineContext.ensureActive()
            val livePos = playbackPositionProvider().coerceAtLeast(0L)
            val startMs = TimeRanges.nextUncoveredStart(mergedRanges, livePos)
            val minStartMs = if (startMs > livePos) {
                startMs
            } else {
                mergedRanges.lastOrNull { it.endMs <= startMs }?.endMs ?: 0L
            }

            if (knownDurationMs > 0L && TimeRanges.isFullyCovered(mergedRanges, knownDurationMs)) {
                return@withLock TranscriptionResult(mergedCues, mergedRanges, knownDurationMs, complete = true)
            }

            if (knownDurationMs > 0L && startMs >= (knownDurationMs - EndToleranceMs).coerceAtLeast(0L)) {
                // Playback's current tail is already covered, while an earlier unplayed portion wasn't buffered.
                // Stay calm with 0% CPU until the user seeks into an uncovered spot (or playback ends/cancels).
                onProgress(TranscriptionProgress(mergedCues, mergedRanges, knownDurationMs, waitingForAudio = true, flushToDisk = true))
                delay(IdlePollMs)
                continue
            }

            val nextCoveredStart = mergedRanges.firstOrNull { it.startMs > startMs }?.startMs
            val passCues = mutableListOf<TranscriptCue>()
            val passStartMs = AtomicLong(startMs)
            val passDecodedMs = AtomicLong(startMs)
            val passEmittedMs = AtomicLong(startMs)
            val currentlyWaiting = AtomicBoolean(false)

            // Only abort a waiting pass when playback has genuinely moved outside BOTH already-merged ranges and the
            // current pass's decoded coverage — never when ASR simply ran ahead of playback into the buffer.
            val shouldAbortForSeek = {
                if (!currentlyWaiting.get()) {
                    false
                } else {
                    val nowPos = playbackPositionProvider().coerceAtLeast(0L)
                    val pStart = passStartMs.get()
                    val pDecoded = passDecodedMs.get()
                    val insideCurrentPass = nowPos in (pStart - SeekCoverSlackMs)..(pDecoded + SeekCoverSlackMs)
                    val insideMerged = TimeRanges.contains(mergedRanges, nowPos)
                    !insideCurrentPass && !insideMerged
                }
            }

            val outcome = runPass(
                recognizer = engine.recognizer,
                vad = engine.vad,
                diarizer = activeDiarizer,
                voiceTracker = voiceTracker,
                input = input,
                startMs = startMs,
                minStartMs = minStartMs,
                endMs = nextCoveredStart,
                hotwordsProvider = ::currentHotwords,
                shouldAbort = shouldAbortForSeek,
                onEffectiveStart = { effectiveStart ->
                    passStartMs.set(effectiveStart)
                    passDecodedMs.set(effectiveStart)
                    passEmittedMs.set(effectiveStart)
                },
                onWaitingChanged = { waiting ->
                    currentlyWaiting.set(waiting)
                    if (waiting) {
                        val pStart = passStartMs.get()
                        val emittedEnd = passEmittedMs.get()
                        val passRange = TimeRange(pStart, emittedEnd)
                        val hasEmitted = passCues.isNotEmpty() && emittedEnd > pStart
                        val tempRanges = if (hasEmitted) {
                            TimeRanges.merge(mergedRanges + passRange)
                        } else {
                            mergedRanges
                        }
                        val tempCues = if (hasEmitted) {
                            TimeRanges.mergeCues(mergedCues, passCues.toList(), passRange)
                        } else {
                            mergedCues
                        }
                        onWaitingFlush(tempCues, tempRanges, knownDurationMs)
                    }
                },
                onDecodedPts = { ptsMs ->
                    passDecodedMs.accumulateAndGet(ptsMs, ::maxOf)
                },
                onCue = { cue, clusterId, narratorChanged ->
                    if (clusterId != null) cueClusters[cue.startMs] = clusterId
                    passCues += cue
                    if (narratorChanged) {
                        mergedCues = relabelList(mergedCues)
                        val relabeledPass = relabelList(passCues)
                        passCues.clear()
                        passCues.addAll(relabeledPass)
                    }
                    val pStart = passStartMs.get()
                    val emittedEnd = passEmittedMs.accumulateAndGet(cue.endMs, ::maxOf)
                    passDecodedMs.accumulateAndGet(emittedEnd, ::maxOf)
                    val passRange = TimeRange(pStart, emittedEnd)
                    val liveRanges = if (emittedEnd > pStart) {
                        TimeRanges.merge(mergedRanges + passRange)
                    } else {
                        mergedRanges
                    }
                    val liveCues = if (emittedEnd > pStart) {
                        TimeRanges.mergeCues(mergedCues, passCues.toList(), passRange)
                    } else {
                        mergedCues
                    }
                    onProgress(
                        TranscriptionProgress(
                            cues = liveCues,
                            coveredRanges = liveRanges,
                            durationMs = knownDurationMs,
                            waitingForAudio = false,
                            flushToDisk = false,
                        ),
                    )
                },
            )

            if (outcome.durationMs > 0L) knownDurationMs = outcome.durationMs
            val pStart = passStartMs.get()
            val reachedEndMs = when {
                !outcome.aborted && nextCoveredStart != null -> nextCoveredStart
                !outcome.aborted && knownDurationMs > 0L -> maxOf(outcome.lastDecodedMs, knownDurationMs)
                else -> maxOf(outcome.lastDecodedMs, passEmittedMs.get())
            }
            if (reachedEndMs > pStart) {
                val range = TimeRange(pStart, reachedEndMs)
                mergedRanges = TimeRanges.merge(mergedRanges + range)
                mergedCues = TimeRanges.mergeCues(mergedCues, passCues.toList(), range)
                onProgress(
                    TranscriptionProgress(
                        cues = mergedCues,
                        coveredRanges = mergedRanges,
                        durationMs = knownDurationMs,
                        waitingForAudio = false,
                        flushToDisk = true,
                    ),
                )
            }

            if (knownDurationMs > 0L && TimeRanges.isFullyCovered(mergedRanges, knownDurationMs)) {
                return@withLock TranscriptionResult(mergedCues, mergedRanges, knownDurationMs, complete = true)
            }
            if (!outcome.aborted && nextCoveredStart == null && knownDurationMs <= 0L) {
                return@withLock TranscriptionResult(mergedCues, mergedRanges, knownDurationMs, complete = true)
            }
        }
        @Suppress("UNREACHABLE_CODE")
        TranscriptionResult(mergedCues, mergedRanges, knownDurationMs, complete = false)
    }

    private fun onWaitingFlush(
        cues: List<TranscriptCue>,
        ranges: List<TimeRange>,
        durationMs: Long,
    ) {
        waitingCallback?.invoke(TranscriptionProgress(cues, ranges, durationMs, waitingForAudio = true, flushToDisk = true))
    }

    @Volatile
    internal var waitingCallback: ((TranscriptionProgress) -> Unit)? = null

    private suspend fun runOfflineFull(
        engine: LoadedEngine,
        diarizer: SpeakerDiarizer?,
        voiceTracker: AlbumVoiceTracker?,
        cueClusters: MutableMap<Long, Int>,
        relabelList: (List<TranscriptCue>) -> List<TranscriptCue>,
        input: AudioPcmDecoder.Input,
        anchorPositionMs: Long,
        initialCues: List<TranscriptCue>,
        initialRanges: List<TimeRange>,
        initialDurationMs: Long,
        hotwordsProvider: () -> String,
        onProgress: suspend (TranscriptionProgress) -> Unit,
    ): TranscriptionResult {
        var mergedCues = initialCues
        var mergedRanges = initialRanges
        var knownDurationMs = initialDurationMs

        val anchorStartMs = (anchorPositionMs - AnchorLeadMs).coerceAtLeast(0L)
        val firstStart = TimeRanges.nextUncoveredStart(mergedRanges, anchorStartMs)

        suspend fun decodeWindow(startMs: Long, endMs: Long?) {
            val passCues = mutableListOf<TranscriptCue>()
            var passEmittedEnd = startMs
            val outcome = runPass(
                recognizer = engine.recognizer,
                vad = engine.vad,
                diarizer = diarizer,
                voiceTracker = voiceTracker,
                input = input,
                startMs = startMs,
                minStartMs = startMs,
                endMs = endMs,
                hotwordsProvider = hotwordsProvider,
                shouldAbort = { false },
                onEffectiveStart = {},
                onWaitingChanged = {},
                onDecodedPts = {},
                onCue = { cue, clusterId, narratorChanged ->
                    if (clusterId != null) cueClusters[cue.startMs] = clusterId
                    passCues += cue
                    if (narratorChanged) {
                        mergedCues = relabelList(mergedCues)
                        val relabeledPass = relabelList(passCues)
                        passCues.clear()
                        passCues.addAll(relabeledPass)
                    }
                    if (cue.endMs > passEmittedEnd) passEmittedEnd = cue.endMs
                    val passRange = TimeRange(startMs, passEmittedEnd)
                    val liveRanges = TimeRanges.merge(mergedRanges + passRange)
                    val liveCues = TimeRanges.mergeCues(mergedCues, passCues.toList(), passRange)
                    onProgress(
                        TranscriptionProgress(
                            cues = liveCues,
                            coveredRanges = liveRanges,
                            durationMs = knownDurationMs,
                            waitingForAudio = false,
                            flushToDisk = false,
                        ),
                    )
                },
            )
            if (outcome.durationMs > 0L) knownDurationMs = outcome.durationMs
            val effectiveEnd = endMs ?: if (knownDurationMs > 0L) maxOf(outcome.lastDecodedMs, knownDurationMs) else maxOf(outcome.lastDecodedMs, passEmittedEnd)
            if (effectiveEnd > startMs) {
                val range = TimeRange(startMs, effectiveEnd)
                mergedRanges = TimeRanges.merge(mergedRanges + range)
                mergedCues = TimeRanges.mergeCues(mergedCues, passCues.toList(), range)
                onProgress(
                    TranscriptionProgress(
                        cues = mergedCues,
                        coveredRanges = mergedRanges,
                        durationMs = knownDurationMs,
                        waitingForAudio = false,
                        flushToDisk = true,
                    ),
                )
            }
        }

        // First pass: decode from anchor to end (skipping already-covered gaps).
        if (knownDurationMs <= 0L) {
            decodeWindow(firstStart, null)
        } else {
            for (gap in TimeRanges.uncoveredGaps(mergedRanges, anchorStartMs, knownDurationMs)) {
                decodeWindow(gap.startMs, gap.endMs)
            }
        }

        // Backfill pass: fill any uncovered gaps before the anchor so the complete episode is saved.
        if (anchorStartMs > 0L) {
            for (gap in TimeRanges.uncoveredGaps(mergedRanges, 0L, anchorStartMs)) {
                decodeWindow(gap.startMs, gap.endMs)
            }
        }

        val fullRanges = if (knownDurationMs > 0L) listOf(TimeRange(0L, knownDurationMs)) else mergedRanges
        return TranscriptionResult(mergedCues, fullRanges, knownDurationMs, complete = true)
    }

    suspend fun release() = engineLock.withLock {
        releaseInternal()
    }

    suspend fun releaseSpeaker() = engineLock.withLock {
        releaseDiarizerInternal()
    }

    private data class LoadedEngine(
        val recognizer: OfflineRecognizer,
        val vad: Vad,
        val hotwords: HotwordsFormatter,
        val diarizer: SpeakerDiarizer?,
    )

    private fun ensureLoaded(paths: SpeechModelPaths, speakerPaths: SpeakerModelPaths?): LoadedEngine {
        val threads = (Runtime.getRuntime().availableProcessors() / 2).coerceIn(2, 4)
        val existingRec = recognizer
        val existingVad = vad
        val existingHotwords = hotwordsFormatter
        if (existingRec != null && existingVad != null && existingHotwords != null && loadedPaths == paths) {
            val activeDiarizer = ensureDiarizerLoaded(speakerPaths, threads)
            return LoadedEngine(existingRec, existingVad, existingHotwords, activeDiarizer)
        }
        releaseInternal()
        if (!paths.encoder.isFile || !paths.decoder.isFile || !paths.joiner.isFile || !paths.tokens.isFile || !paths.sileroVad.isFile) {
            throw IOException("Speech model files missing")
        }
        val recConfig = OfflineRecognizerConfig(
            modelConfig = OfflineModelConfig(
                transducer = OfflineTransducerModelConfig(
                    encoder = paths.encoder.absolutePath,
                    decoder = paths.decoder.absolutePath,
                    joiner = paths.joiner.absolutePath,
                ),
                tokens = paths.tokens.absolutePath,
                numThreads = threads,
                provider = "cpu",
                debug = false,
                modelingUnit = "cjkchar",
            ),
            decodingMethod = "modified_beam_search",
            maxActivePaths = 4,
            hotwordsScore = 1.5f,
        )
        val vadConfig = VadModelConfig(
            sileroVadModelConfig = SileroVadModelConfig(
                model = paths.sileroVad.absolutePath,
                threshold = 0.45f,
                minSilenceDuration = 0.35f,
                minSpeechDuration = 0.25f,
                windowSize = VadWindowSize,
                maxSpeechDuration = 12.0f,
            ),
            sampleRate = AudioPcmDecoder.TargetSampleRate,
            numThreads = 1,
            provider = "cpu",
            debug = false,
        )
        val createdHotwords = HotwordsFormatter.fromTokensFile(paths.tokens)
        val createdRec = OfflineRecognizer(assetManager = null, config = recConfig)
        val createdVad = try {
            Vad(assetManager = null, config = vadConfig)
        } catch (error: Throwable) {
            runCatching { createdRec.release() }
            throw error
        }
        recognizer = createdRec
        vad = createdVad
        hotwordsFormatter = createdHotwords
        loadedPaths = paths
        val activeDiarizer = ensureDiarizerLoaded(speakerPaths, threads)
        return LoadedEngine(createdRec, createdVad, createdHotwords, activeDiarizer)
    }

    private fun ensureDiarizerLoaded(speakerPaths: SpeakerModelPaths?, threads: Int): SpeakerDiarizer? {
        if (speakerPaths == null) {
            releaseDiarizerInternal()
            return null
        }
        val existing = diarizer
        if (existing != null && loadedSpeakerPaths == speakerPaths) return existing
        releaseDiarizerInternal()
        // Never fail speech transcription if the optional speaker pack fails to load.
        val created = runCatching { SpeakerDiarizer.load(speakerPaths, threads.coerceAtMost(2)) }.getOrNull()
        diarizer = created
        loadedSpeakerPaths = if (created != null) speakerPaths else null
        return created
    }

    private fun releaseDiarizerInternal() {
        runCatching { diarizer?.release() }
        diarizer = null
        loadedSpeakerPaths = null
    }

    private fun releaseInternal() {
        releaseDiarizerInternal()
        runCatching { vad?.release() }
        runCatching { recognizer?.release() }
        vad = null
        recognizer = null
        hotwordsFormatter = null
        loadedPaths = null
    }

    private suspend fun runPass(
        recognizer: OfflineRecognizer,
        vad: Vad,
        diarizer: SpeakerDiarizer?,
        voiceTracker: AlbumVoiceTracker?,
        input: AudioPcmDecoder.Input,
        startMs: Long,
        minStartMs: Long,
        endMs: Long?,
        hotwordsProvider: () -> String,
        shouldAbort: () -> Boolean,
        onEffectiveStart: (Long) -> Unit,
        onWaitingChanged: (Boolean) -> Unit,
        onDecodedPts: (Long) -> Unit,
        onCue: suspend (cue: TranscriptCue, clusterId: Int?, narratorChanged: Boolean) -> Unit,
    ): AudioPcmDecoder.DecodeOutcome {
        vad.reset()
        var effectiveStartMs = startMs
        var passAnchorPtsMs = -1L
        val pending = FloatArray(VadWindowSize)
        var pendingLen = 0

        suspend fun drainSegments() {
            while (!vad.empty()) {
                coroutineContext.ensureActive()
                val segment = vad.front()
                vad.pop()
                val samples = segment.samples
                if (samples.size < MinSpeechSamples) continue
                val baseMs = if (passAnchorPtsMs >= 0L) passAnchorPtsMs else effectiveStartMs
                val segmentStartMs = baseMs + (segment.start * 1000L) / AudioPcmDecoder.TargetSampleRate
                val turns = if (diarizer != null && voiceTracker != null) {
                    diarizer.splitBySpeakerTurns(samples)
                } else {
                    listOf(AudioTurn(0, samples.size))
                }
                for (turn in turns) {
                    coroutineContext.ensureActive()
                    if (turn.sampleCount < MinSpeechSamples) continue
                    val turnSamples = if (turn.startSample == 0 && turn.endSample == samples.size) {
                        samples
                    } else {
                        samples.copyOfRange(turn.startSample, turn.endSample)
                    }
                    val cueStartMs = segmentStartMs + (turn.startSample.toLong() * 1000L) / AudioPcmDecoder.TargetSampleRate
                    val cueDurationMs = (turnSamples.size.toLong() * 1000L) / AudioPcmDecoder.TargetSampleRate
                    val cueEndMs = cueStartMs + cueDurationMs
                    val text = decodeSegment(recognizer, turnSamples, hotwordsProvider())
                    if (text.isEmpty()) continue
                    if (diarizer != null && voiceTracker != null) {
                        val embedding = diarizer.extractEmbedding(turnSamples)
                        val pitchHz = if (embedding != null && cueDurationMs >= AlbumVoiceTracker.MinClassifyDurationMs) {
                            PitchEstimator.estimateMedianHz(turnSamples)
                        } else {
                            null
                        }
                        val assignment = voiceTracker.assign(embedding, cueDurationMs, pitchHz)
                        onCue(
                            TranscriptCue(
                                startMs = cueStartMs,
                                endMs = cueEndMs,
                                text = text,
                                speakerId = assignment.speakerId,
                                voiceTone = assignment.voiceTone,
                            ),
                            assignment.clusterId,
                            assignment.narratorChanged,
                        )
                    } else {
                        onCue(TranscriptCue(cueStartMs, cueEndMs, text), null, false)
                    }
                }
            }
        }

        val outcome = AudioPcmDecoder.decodeRange(
            input = input,
            startMs = startMs,
            minStartMs = minStartMs,
            endMs = endMs,
            shouldAbort = shouldAbort,
            onEffectiveStart = { resolved ->
                effectiveStartMs = resolved
                onEffectiveStart(resolved)
            },
            onWaitingChanged = onWaitingChanged,
        ) { chunk, chunkPtsMs ->
            if (passAnchorPtsMs < 0L) passAnchorPtsMs = chunkPtsMs
            val chunkEndMs = chunkPtsMs + (chunk.size.toLong() * 1000L) / AudioPcmDecoder.TargetSampleRate
            onDecodedPts(chunkEndMs)
            var offset = 0
            while (offset < chunk.size) {
                coroutineContext.ensureActive()
                val take = minOf(VadWindowSize - pendingLen, chunk.size - offset)
                chunk.copyInto(pending, pendingLen, offset, offset + take)
                pendingLen += take
                offset += take
                if (pendingLen == VadWindowSize) {
                    vad.acceptWaveform(pending)
                    pendingLen = 0
                    drainSegments()
                }
            }
        }
        if (pendingLen > 0) {
            pending.fill(0f, pendingLen, VadWindowSize)
            vad.acceptWaveform(pending)
        }
        vad.flush()
        drainSegments()
        return outcome
    }

    private fun decodeSegment(recognizer: OfflineRecognizer, samples: FloatArray, hotwords: String): String {
        val stream = if (hotwords.isNotEmpty()) recognizer.createStream(hotwords) else recognizer.createStream()
        return try {
            stream.acceptWaveform(samples, AudioPcmDecoder.TargetSampleRate)
            recognizer.decode(stream)
            cleanDecodedText(recognizer.getResult(stream).text)
        } finally {
            stream.release()
        }
    }

    companion object {
        private const val VadWindowSize = 512
        private const val AnchorLeadMs = 15_000L
        private const val SeekCoverSlackMs = 5_000L
        private const val EndToleranceMs = 2_500L
        private const val IdlePollMs = 500L
        private const val MinSpeechSamples = AudioPcmDecoder.TargetSampleRate / 5
        private val SpaceAroundCjkPunct = Regex("""\s*([，。！？：；、])\s*""") // ui-text: data
        private val MultiSpace = Regex("""\s{2,}""")

        internal fun cleanDecodedText(raw: String): String =
            raw.replace('\u2581', ' ')
                .replace(SpaceAroundCjkPunct, "$1")
                .replace(MultiSpace, " ")
                .trim()
    }
}
