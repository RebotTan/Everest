package io.github.marckuku.listentime.core.speech

import com.k2fsa.sherpa.onnx.FastClusteringConfig
import com.k2fsa.sherpa.onnx.OfflineSpeakerDiarization
import com.k2fsa.sherpa.onnx.OfflineSpeakerDiarizationConfig
import com.k2fsa.sherpa.onnx.OfflineSpeakerSegmentationModelConfig
import com.k2fsa.sherpa.onnx.OfflineSpeakerSegmentationPyannoteModelConfig
import com.k2fsa.sherpa.onnx.OfflineSpeechDenoiser
import com.k2fsa.sherpa.onnx.OfflineSpeechDenoiserConfig
import com.k2fsa.sherpa.onnx.OfflineSpeechDenoiserGtcrnModelConfig
import com.k2fsa.sherpa.onnx.OfflineSpeechDenoiserModelConfig
import com.k2fsa.sherpa.onnx.SpeakerEmbeddingExtractor
import com.k2fsa.sherpa.onnx.SpeakerEmbeddingExtractorConfig
import java.io.IOException
import kotlin.math.abs

internal data class RawDiarizationSpan(
    val startSec: Float,
    val endSec: Float,
    val localSpeaker: Int,
)

/** One local speaker aggregated across a 22–32 s diarization window, with a single stable long-audio embedding. */
internal data class WindowSpeakerTrack(
    val localSpeaker: Int,
    val spans: List<TimeRange>,
    val embedding: FloatArray?,
    val pitchHz: Float?,
    val totalDurationMs: Long,
)

/**
 * Wraps sherpa-onnx Pyannote segmentation 3.0 + 3D-Speaker CAM++ to run long-window speaker diarization (22–32 s with
 * 4 s left overlap):
 * 1. Produces accurate, context-rich speaker timelines even across zero-silence narrator/dialogue transitions.
 * 2. Concatenates each local speaker's activity within the window (up to 12 s) to extract a single rock-solid CAM++
 *    voiceprint embedding and median pitch for album-level clustering.
 */
internal class SpeakerDiarizer private constructor(
    private val diarization: OfflineSpeakerDiarization,
    private val extractor: SpeakerEmbeddingExtractor,
    private val denoiser: OfflineSpeechDenoiser?,
) {
    /**
     * Runs optional GTCRN speech enhancement (BGM/SFX suppression) followed by Pyannote diarization over
     * [windowSamples] starting at [windowStartMs], merges tiny gaps, and extracts one consolidated CAM++ embedding +
     * median pitch per local speaker in the window.
     */
    fun diarizeWindow(
        windowSamples: FloatArray,
        windowStartMs: Long,
    ): List<WindowSpeakerTrack> {
        if (windowSamples.size < MinWindowSamples) return emptyList()
        val speechSamples = suppressBackgroundMusic(windowSamples)
        val rawSegments = runCatching { diarization.process(speechSamples) }.getOrNull()
        if (rawSegments == null || rawSegments.isEmpty()) return emptyList()

        val rawSpans = rawSegments.map { RawDiarizationSpan(it.start, it.end, it.speaker) }
        val cleaned = mergeWindowSpans(rawSpans, speechSamples.size, SampleRate)
        if (cleaned.isEmpty()) return emptyList()

        val bySpeaker = LinkedHashMap<Int, MutableList<RawDiarizationSpan>>()
        for (span in cleaned) {
            bySpeaker.getOrPut(span.localSpeaker) { ArrayList() } += span
        }

        val tracks = ArrayList<WindowSpeakerTrack>(bySpeaker.size)
        for ((localSpeaker, speakerSpans) in bySpeaker) {
            val absRanges = speakerSpans.map { s ->
                TimeRange(
                    startMs = windowStartMs + (s.startSec * 1000f).toLong(),
                    endMs = windowStartMs + (s.endSec * 1000f).toLong(),
                )
            }
            val totalDurMs = absRanges.sumOf { (it.endMs - it.startMs).coerceAtLeast(0L) }
            val pooled = collectSpeakerSamples(speechSamples, speakerSpans, MaxEmbeddingSamples)
            val embedding = if (pooled.size >= MinEmbeddingSamples) extractEmbedding(pooled) else null
            val pitchHz = if (pooled.size >= MinEmbeddingSamples) PitchEstimator.estimateMedianHz(pooled) else null
            tracks += WindowSpeakerTrack(
                localSpeaker = localSpeaker,
                spans = absRanges,
                embedding = embedding,
                pitchHz = pitchHz,
                totalDurationMs = totalDurMs,
            )
        }
        return tracks
    }

    private fun suppressBackgroundMusic(samples: FloatArray): FloatArray {
        val activeDenoiser = denoiser ?: return samples
        val result = runCatching { activeDenoiser.run(samples, SampleRate) }.getOrNull() ?: return samples
        val cleaned = result.samples
        if (result.sampleRate != SampleRate || cleaned.isEmpty()) return samples
        // Ensure sample-length parity with the input window so segment timestamps stay perfectly aligned.
        if (abs(cleaned.size - samples.size) > MaxDenoiserDriftSamples) return samples
        return cleaned
    }

    fun extractEmbedding(samples: FloatArray): FloatArray? {
        if (samples.size < MinEmbeddingSamples) return null
        val stream = extractor.createStream()
        return try {
            stream.acceptWaveform(samples, AudioPcmDecoder.TargetSampleRate)
            stream.inputFinished()
            if (extractor.isReady(stream)) extractor.compute(stream) else null
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { stream.release() }
        }
    }

    fun release() {
        runCatching { denoiser?.release() }
        runCatching { diarization.release() }
        runCatching { extractor.release() }
    }

    companion object {
        private const val SampleRate = AudioPcmDecoder.TargetSampleRate
        private const val MinWindowSamples = (SampleRate * 1.2f).toInt()
        private const val MinEmbeddingSamples = (SampleRate * 0.65f).toInt()
        private const val MaxEmbeddingSamples = SampleRate * 12 // 12 s pooled per speaker per window
        private const val MaxDenoiserDriftSamples = SampleRate / 2 // <= 0.5 s tolerance
        private const val SameSpeakerMergeGapSec = 0.35f
        private const val MinSpanDurationSec = 0.25f
        private const val MinOverlapAnchorMs = 700L
        private const val MinOverlapAnchorShare = 0.60f

        fun load(paths: SpeakerModelPaths, threads: Int): SpeakerDiarizer {
            if (!paths.segmentation.isFile || !paths.embedding.isFile) {
                throw IOException("Speaker model files missing")
            }
            val embConfig = SpeakerEmbeddingExtractorConfig(
                model = paths.embedding.absolutePath,
                numThreads = threads,
                debug = false,
                provider = "cpu",
            )
            val diarConfig = OfflineSpeakerDiarizationConfig(
                segmentation = OfflineSpeakerSegmentationModelConfig(
                    pyannote = OfflineSpeakerSegmentationPyannoteModelConfig(
                        model = paths.segmentation.absolutePath,
                    ),
                    numThreads = threads,
                    debug = false,
                    provider = "cpu",
                ),
                embedding = embConfig,
                clustering = FastClusteringConfig(
                    numClusters = -1,
                    // Tighter cosine-distance cutoff (0.42 vs 0.55) prevents distinct audiobook voice actors from
                    // collapsing into a single cluster when speaking in the same studio/BGM environment.
                    threshold = 0.42f,
                    computeConfidence = false,
                ),
                minDurationOn = 0.20f,
                minDurationOff = 0.20f,
            )
            val createdDiar = OfflineSpeakerDiarization(assetManager = null, config = diarConfig)
            val createdEmb = try {
                SpeakerEmbeddingExtractor(assetManager = null, config = embConfig)
            } catch (error: Throwable) {
                runCatching { createdDiar.release() }
                throw error
            }
            val createdDenoiser = paths.denoiser?.takeIf(java.io.File::isFile)?.let { file ->
                runCatching {
                    OfflineSpeechDenoiser(
                        assetManager = null,
                        config = OfflineSpeechDenoiserConfig(
                            model = OfflineSpeechDenoiserModelConfig(
                                gtcrn = OfflineSpeechDenoiserGtcrnModelConfig(model = file.absolutePath),
                                numThreads = 1,
                                debug = false,
                                provider = "cpu",
                            ),
                        ),
                    )
                }.getOrNull()
            }
            return SpeakerDiarizer(createdDiar, createdEmb, createdDenoiser)
        }

        /**
         * Cleans and merges raw Pyannote spans inside a long window: merges adjacent fragments from the same local
         * speaker and drops sub-250 ms transient bursts.
         */
        internal fun mergeWindowSpans(
            spans: List<RawDiarizationSpan>,
            totalSamples: Int,
            sampleRate: Int,
        ): List<RawDiarizationSpan> {
            if (totalSamples <= 0 || spans.isEmpty()) return emptyList()
            val maxSec = totalSamples.toFloat() / sampleRate.toFloat()
            val sorted = spans
                .mapNotNull { s ->
                    val start = s.startSec.coerceIn(0f, maxSec)
                    val end = s.endSec.coerceIn(start, maxSec)
                    if (end > start) RawDiarizationSpan(start, end, s.localSpeaker) else null
                }
                .sortedBy { it.startSec }
            if (sorted.isEmpty()) return emptyList()

            val merged = ArrayList<RawDiarizationSpan>(sorted.size)
            for (span in sorted) {
                val prev = merged.lastOrNull()
                if (prev != null &&
                    prev.localSpeaker == span.localSpeaker &&
                    span.startSec - prev.endSec <= SameSpeakerMergeGapSec
                ) {
                    merged[merged.lastIndex] = prev.copy(endSec = maxOf(prev.endSec, span.endSec))
                } else {
                    merged += span
                }
            }

            val cleaned = ArrayList<RawDiarizationSpan>(merged.size)
            for (span in merged) {
                if (span.endSec - span.startSec < MinSpanDurationSec) continue
                val prev = cleaned.lastOrNull()
                if (prev != null &&
                    prev.localSpeaker == span.localSpeaker &&
                    span.startSec - prev.endSec <= SameSpeakerMergeGapSec
                ) {
                    cleaned[cleaned.lastIndex] = prev.copy(endSec = maxOf(prev.endSec, span.endSec))
                } else {
                    cleaned += span
                }
            }
            return cleaned
        }

        /**
         * Matches a new window's [trackSpans] against the previous window's tail [prevOverlapSpans] (from the 4 s
         * left overlap region). Returns the previous album cluster ID if one cluster strongly dominates the overlap.
         */
        internal fun findOverlapAnchorCluster(
            trackSpans: List<TimeRange>,
            prevOverlapSpans: List<LabeledSpeakerSpan>,
        ): Int? {
            if (trackSpans.isEmpty() || prevOverlapSpans.isEmpty()) return null
            val overlapStart = prevOverlapSpans.minOf { it.startMs }
            val overlapEnd = prevOverlapSpans.maxOf { it.endMs }
            if (overlapEnd <= overlapStart) return null

            var trackOverlapTotal = 0L
            for (span in trackSpans) {
                val ov = (minOf(span.endMs, overlapEnd) - maxOf(span.startMs, overlapStart)).coerceAtLeast(0L)
                trackOverlapTotal += ov
            }
            if (trackOverlapTotal < MinOverlapAnchorMs) return null

            val overlapByCluster = HashMap<Int, Long>()
            for (span in trackSpans) {
                for (prev in prevOverlapSpans) {
                    val ov = (minOf(span.endMs, prev.endMs) - maxOf(span.startMs, prev.startMs)).coerceAtLeast(0L)
                    if (ov > 0L) {
                        overlapByCluster[prev.clusterId] = (overlapByCluster[prev.clusterId] ?: 0L) + ov
                    }
                }
            }
            var bestCluster = -1
            var bestMs = 0L
            for ((cid, ms) in overlapByCluster) {
                if (ms > bestMs) {
                    bestMs = ms
                    bestCluster = cid
                }
            }
            if (bestCluster < 0 || bestMs < MinOverlapAnchorMs) return null
            return if (bestMs.toFloat() / trackOverlapTotal.toFloat() >= MinOverlapAnchorShare) bestCluster else null
        }

        private fun collectSpeakerSamples(
            windowSamples: FloatArray,
            spans: List<RawDiarizationSpan>,
            maxSamples: Int,
        ): FloatArray {
            var total = 0
            for (s in spans) {
                val a = (s.startSec * SampleRate).toInt().coerceIn(0, windowSamples.size)
                val b = (s.endSec * SampleRate).toInt().coerceIn(a, windowSamples.size)
                total += (b - a)
                if (total >= maxSamples) {
                    total = maxSamples
                    break
                }
            }
            if (total <= 0) return FloatArray(0)
            val out = FloatArray(total)
            var cursor = 0
            for (s in spans) {
                if (cursor >= total) break
                val a = (s.startSec * SampleRate).toInt().coerceIn(0, windowSamples.size)
                val b = (s.endSec * SampleRate).toInt().coerceIn(a, windowSamples.size)
                val take = minOf(b - a, total - cursor)
                if (take > 0) {
                    windowSamples.copyInto(out, destinationOffset = cursor, startIndex = a, endIndex = a + take)
                    cursor += take
                }
            }
            return if (cursor == out.size) out else out.copyOf(cursor)
        }
    }
}
