package io.github.marckuku.listentime.core.speech

import kotlin.math.sqrt

/**
 * Lightweight YIN fundamental-frequency (F0) estimator for 16 kHz mono PCM speech.
 *
 * Used strictly as a secondary cue on non-narrator voice clusters to assign a subtle cool/warm line palette
 * (male vs female) while falling back to [VoiceTone.Neutral] whenever pitch is ambiguous or unvoiced.
 */
internal object PitchEstimator {
    private const val SampleRate = AudioPcmDecoder.TargetSampleRate
    private const val MinHz = 70f
    private const val MaxHz = 360f
    private const val MinLag = (SampleRate / MaxHz).toInt() // 44 samples (~363 Hz)
    private const val MaxLag = (SampleRate / MinHz).toInt() // 228 samples (~70 Hz)
    private const val FrameSize = 512 // 32 ms
    private const val BaseHop = 320 // 20 ms
    private const val MaxAnalyzedFrames = 64
    private const val MinRms = 0.015f
    private const val YinThreshold = 0.18f
    private const val MinVoicedFrames = 4

    /** Male/female pitch boundaries with a deliberate neutral band in between to avoid jitter on mid-range voices. */
    const val MaleUpperHz = 162f
    const val FemaleLowerHz = 178f

    /** Returns the median voiced pitch in Hz, or null when the segment has too few clear voiced frames. */
    fun estimateMedianHz(samples: FloatArray, start: Int = 0, end: Int = samples.size): Float? {
        val length = end - start
        val requiredSamples = FrameSize + MaxLag
        if (length < requiredSamples) return null

        val availableFrames = ((length - requiredSamples) / BaseHop) + 1
        val step = if (availableFrames > MaxAnalyzedFrames) {
            ((length - requiredSamples) / MaxAnalyzedFrames).coerceAtLeast(BaseHop)
        } else {
            BaseHop
        }

        val diff = FloatArray(MaxLag + 1)
        val cmndf = FloatArray(MaxLag + 1)
        val pitches = ArrayList<Float>(minOf(availableFrames, MaxAnalyzedFrames))

        var offset = start
        val lastStart = end - requiredSamples
        while (offset <= lastStart && pitches.size < MaxAnalyzedFrames) {
            val f0 = estimateFrameHz(samples, offset, diff, cmndf)
            if (f0 != null) pitches += f0
            offset += step
        }

        if (pitches.size < MinVoicedFrames) return null
        pitches.sort()
        val mid = pitches.size / 2
        return if (pitches.size % 2 == 1) pitches[mid] else (pitches[mid - 1] + pitches[mid]) * 0.5f
    }

    fun classifyTone(pitchSamples: List<Float>): VoiceTone {
        if (pitchSamples.isEmpty()) return VoiceTone.Neutral
        val sorted = pitchSamples.sorted()
        val mid = sorted.size / 2
        val median = if (sorted.size % 2 == 1) sorted[mid] else (sorted[mid - 1] + sorted[mid]) * 0.5f
        return when {
            median < MaleUpperHz -> VoiceTone.Male
            median > FemaleLowerHz -> VoiceTone.Female
            else -> VoiceTone.Neutral
        }
    }

    private fun estimateFrameHz(
        samples: FloatArray,
        offset: Int,
        diff: FloatArray,
        cmndf: FloatArray,
    ): Float? {
        var energy = 0.0
        for (i in 0 until FrameSize) {
            val v = samples[offset + i].toDouble()
            energy += v * v
        }
        if (sqrt(energy / FrameSize) < MinRms) return null

        diff[0] = 0f
        cmndf[0] = 1f
        var runningSum = 0.0

        for (tau in 1..MaxLag) {
            var sum = 0.0
            for (i in 0 until FrameSize) {
                val delta = samples[offset + i] - samples[offset + i + tau]
                sum += (delta * delta).toDouble()
            }
            diff[tau] = sum.toFloat()
            runningSum += sum
            cmndf[tau] = if (runningSum > 0.0) (sum * tau / runningSum).toFloat() else 1f
        }

        var bestTau = -1
        var tau = MinLag
        while (tau < MaxLag) {
            if (cmndf[tau] < YinThreshold) {
                while (tau + 1 < MaxLag && cmndf[tau + 1] < cmndf[tau]) {
                    tau += 1
                }
                bestTau = tau
                break
            }
            tau += 1
        }
        if (bestTau < MinLag || bestTau >= MaxLag) return null

        // Parabolic interpolation around the local minimum for sub-sample frequency accuracy.
        val s0 = cmndf[bestTau - 1]
        val s1 = cmndf[bestTau]
        val s2 = cmndf[bestTau + 1]
        val denom = 2f * (2f * s1 - s2 - s0)
        val refinedTau = if (denom > 1e-6f || denom < -1e-6f) {
            bestTau + (s2 - s0) / denom
        } else {
            bestTau.toFloat()
        }
        val hz = SampleRate / refinedTau
        return if (hz in MinHz..MaxHz) hz else null
    }
}
