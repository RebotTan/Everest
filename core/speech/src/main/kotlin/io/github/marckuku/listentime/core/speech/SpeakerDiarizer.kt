package io.github.marckuku.listentime.core.speech

import com.k2fsa.sherpa.onnx.FastClusteringConfig
import com.k2fsa.sherpa.onnx.OfflineSpeakerDiarization
import com.k2fsa.sherpa.onnx.OfflineSpeakerDiarizationConfig
import com.k2fsa.sherpa.onnx.OfflineSpeakerSegmentationModelConfig
import com.k2fsa.sherpa.onnx.OfflineSpeakerSegmentationPyannoteModelConfig
import com.k2fsa.sherpa.onnx.SpeakerEmbeddingExtractor
import com.k2fsa.sherpa.onnx.SpeakerEmbeddingExtractorConfig
import java.io.IOException

internal data class AudioTurn(
    val startSample: Int,
    val endSample: Int,
) {
    val sampleCount: Int get() = (endSample - startSample).coerceAtLeast(0)
}

internal data class RawDiarizationSpan(
    val startSec: Float,
    val endSec: Float,
    val localSpeaker: Int,
)

/**
 * Wraps sherpa-onnx Pyannote segmentation 3.0 + 3D-Speaker CAM++ to:
 * 1. Detect seamless speaker turns inside longer VAD segments (`>= 1.8 s`) where narration and dialogue have no pause.
 * 2. Extract 16 kHz speaker embeddings for cross-episode narrator & voice clustering.
 */
internal class SpeakerDiarizer private constructor(
    private val diarization: OfflineSpeakerDiarization,
    private val extractor: SpeakerEmbeddingExtractor,
) {
    fun splitBySpeakerTurns(samples: FloatArray): List<AudioTurn> {
        if (samples.size < SplitMinSamples) {
            return listOf(AudioTurn(0, samples.size))
        }
        val rawSegments = runCatching { diarization.process(samples) }.getOrNull()
        if (rawSegments == null || rawSegments.isEmpty()) {
            return listOf(AudioTurn(0, samples.size))
        }
        val spans = rawSegments.map { RawDiarizationSpan(it.start, it.end, it.speaker) }
        return mergeDiarizationTurns(spans, samples.size, AudioPcmDecoder.TargetSampleRate)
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
        runCatching { diarization.release() }
        runCatching { extractor.release() }
    }

    companion object {
        private const val SampleRate = AudioPcmDecoder.TargetSampleRate
        private const val SplitMinSamples = (SampleRate * 1.8f).toInt() // 1.8 s
        private const val MinEmbeddingSamples = (SampleRate * 0.65f).toInt() // 650 ms
        private const val SameSpeakerMergeGapSec = 0.45f
        private const val MinTurnDurationSec = 0.35f
        private const val TurnPaddingSec = 0.06f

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
                    threshold = 0.55f,
                    computeConfidence = false,
                ),
                minDurationOn = 0.35f,
                minDurationOff = 0.30f,
            )
            val createdDiar = OfflineSpeakerDiarization(assetManager = null, config = diarConfig)
            val createdEmb = try {
                SpeakerEmbeddingExtractor(assetManager = null, config = embConfig)
            } catch (error: Throwable) {
                runCatching { createdDiar.release() }
                throw error
            }
            return SpeakerDiarizer(createdDiar, createdEmb)
        }

        /**
         * Merges raw diarization spans into clean ASR-ready audio turns.
         * Returns the whole [totalSamples] intact when only one speaker is detected so narration never gets chopped.
         */
        internal fun mergeDiarizationTurns(
            spans: List<RawDiarizationSpan>,
            totalSamples: Int,
            sampleRate: Int,
        ): List<AudioTurn> {
            if (totalSamples <= 0 || spans.isEmpty()) {
                return if (totalSamples > 0) listOf(AudioTurn(0, totalSamples)) else emptyList()
            }
            val sorted = spans
                .filter { it.endSec > it.startSec }
                .sortedBy { it.startSec }
            if (sorted.isEmpty()) return listOf(AudioTurn(0, totalSamples))

            // Merge adjacent fragments from the same local speaker.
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

            // Drop very short transient bursts and re-merge neighbours if a burst sat between identical speakers.
            val cleaned = ArrayList<RawDiarizationSpan>(merged.size)
            for (span in merged) {
                if (span.endSec - span.startSec < MinTurnDurationSec) continue
                val prev = cleaned.lastOrNull()
                if (prev != null && prev.localSpeaker == span.localSpeaker) {
                    cleaned[cleaned.lastIndex] = prev.copy(endSec = maxOf(prev.endSec, span.endSec))
                } else {
                    cleaned += span
                }
            }

            val distinctSpeakers = cleaned.mapTo(HashSet()) { it.localSpeaker }
            if (cleaned.size <= 1 || distinctSpeakers.size <= 1) {
                return listOf(AudioTurn(0, totalSamples))
            }

            // Convert to sample intervals with small boundary padding while covering lead/tail speech.
            val padSamples = (TurnPaddingSec * sampleRate).toInt()
            return cleaned.mapIndexed { index, span ->
                val rawStart = (span.startSec * sampleRate).toInt()
                val rawEnd = (span.endSec * sampleRate).toInt()
                val startSample = if (index == 0) {
                    0
                } else {
                    (rawStart - padSamples).coerceIn(0, totalSamples)
                }
                val endSample = if (index == cleaned.lastIndex) {
                    totalSamples
                } else {
                    (rawEnd + padSamples).coerceIn(startSample, totalSamples)
                }
                AudioTurn(startSample, endSample)
            }.filter { it.sampleCount > 0 }.ifEmpty { listOf(AudioTurn(0, totalSamples)) }
        }
    }
}
