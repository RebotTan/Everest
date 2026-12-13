package io.github.marckuku.listentime.core.speech

/** One ASR token with absolute episode timestamps in milliseconds. */
internal data class TimedToken(
    val token: String,
    val startMs: Long,
    val endMs: Long,
)

/** One VAD speech segment decoded by ASR with full token-level timing. */
internal data class DecodedSegment(
    val startMs: Long,
    val endMs: Long,
    val text: String,
    val tokens: List<TimedToken>,
)

/** One speaker activity interval mapped to an album-level voice cluster. */
internal data class LabeledSpeakerSpan(
    val startMs: Long,
    val endMs: Long,
    val clusterId: Int,
    val speakerId: Int,
    val voiceTone: VoiceTone,
)

/** Final transcript cue paired with its album voice cluster ID (for cold-start narrator relabeling). */
internal data class AlignedCue(
    val cue: TranscriptCue,
    val clusterId: Int?,
)

/**
 * Aligns ASR segments (with Zipformer token-level timestamps) onto a long-window speaker diarization timeline.
 *
 * Strategy:
 * 1. Keep single-speaker segments intact so narration is never fragmented.
 * 2. When a continuous segment spans multiple speakers (zero-silence seamless turn switch), split first at natural
 *    punctuation clause boundaries (`，。！？：；、,.!?;:`) whenever adjacent clauses belong to different speakers.
 * 3. If a speaker switch happens mid-clause with no punctuation, fall back to smoothed token-level boundaries while
 *    suppressing tiny 1–2 character jitters.
 */
internal object TokenSpeakerAligner {
    private const val MinClauseCharCount = 2
    private const val MinFallbackSplitChars = 3
    private const val MinFallbackSplitDurationMs = 450L
    private const val MinAnchorOverlapMs = 120L

    private val ClauseEndChars = setOf('，', '。', '！', '？', '：', '；', '、', ',', '.', '!', '?', ':', ';')

    fun alignSegments(
        segments: List<DecodedSegment>,
        spans: List<LabeledSpeakerSpan>,
        cleanText: (String) -> String = SherpaTranscriber::cleanDecodedText,
    ): List<AlignedCue> {
        if (segments.isEmpty()) return emptyList()
        val sortedSpans = spans
            .filter { it.endMs > it.startMs }
            .sortedBy { it.startMs }
        val result = ArrayList<AlignedCue>(segments.size)
        for (segment in segments) {
            result += alignSingleSegment(segment, sortedSpans, cleanText)
        }
        return result
    }

    private fun alignSingleSegment(
        segment: DecodedSegment,
        spans: List<LabeledSpeakerSpan>,
        cleanText: (String) -> String,
    ): List<AlignedCue> {
        val overlapping = spans.filter { it.endMs > segment.startMs && it.startMs < segment.endMs }
        if (overlapping.isEmpty()) {
            return listOf(
                AlignedCue(
                    cue = TranscriptCue(segment.startMs, segment.endMs, segment.text),
                    clusterId = null,
                ),
            )
        }

        val distinctClusters = overlapping.mapTo(HashSet()) { it.clusterId }
        val clusterInfo = HashMap<Int, LabeledSpeakerSpan>(distinctClusters.size)
        for (span in overlapping) clusterInfo.putIfAbsent(span.clusterId, span)

        // Single speaker or no usable token timing: keep the whole segment intact.
        if (distinctClusters.size <= 1 || segment.tokens.size < 4) {
            val dominant = dominantSpan(segment.startMs, segment.endMs, overlapping)
            return listOf(makeAlignedCue(segment.startMs, segment.endMs, segment.text, dominant))
        }

        // Step 1: Partition into punctuation-delimited clauses and attribute each clause.
        val clauses = splitIntoClauses(segment.tokens)
        val clauseClusters = IntArray(clauses.size) { idx ->
            val clause = clauses[idx]
            val best = dominantSpan(clause.startMs, clause.endMs, overlapping, minOverlapMs = MinAnchorOverlapMs)
            best?.clusterId ?: -1
        }
        fillUnassignedClusters(clauseClusters, clauses, overlapping)
        smoothTinyClauses(clauseClusters, clauses, cleanText)

        // Merge consecutive clauses belonging to the same speaker cluster.
        val groups = ArrayList<TokenGroup>()
        for (i in clauses.indices) {
            val clusterId = clauseClusters[i]
            val clause = clauses[i]
            val prev = groups.lastOrNull()
            if (prev != null && prev.clusterId == clusterId) {
                prev.tokens.addAll(clause.tokens)
                prev.endMs = maxOf(prev.endMs, clause.endMs)
            } else {
                groups += TokenGroup(
                    clusterId = clusterId,
                    startMs = clause.startMs,
                    endMs = clause.endMs,
                    tokens = clause.tokens.toMutableList(),
                )
            }
        }

        // Step 2: Within each group, check for unpunctuated mid-clause speaker transitions using token timestamps.
        val finalCues = ArrayList<AlignedCue>(groups.size)
        for (group in groups) {
            val subGroups = splitUnpunctuatedGroup(group, overlapping, cleanText)
            for (sub in subGroups) {
                val text = cleanText(sub.tokens.joinToString(separator = "") { it.token })
                if (text.isEmpty()) continue
                val info = clusterInfo[sub.clusterId] ?: dominantSpan(sub.startMs, sub.endMs, overlapping)
                finalCues += makeAlignedCue(sub.startMs, sub.endMs, text, info)
            }
        }

        if (finalCues.isEmpty()) {
            val dominant = dominantSpan(segment.startMs, segment.endMs, overlapping)
            return listOf(makeAlignedCue(segment.startMs, segment.endMs, segment.text, dominant))
        }
        return finalCues
    }

    private data class Clause(
        val startMs: Long,
        val endMs: Long,
        val tokens: List<TimedToken>,
    )

    private data class TokenGroup(
        val clusterId: Int,
        val startMs: Long,
        var endMs: Long,
        val tokens: MutableList<TimedToken>,
    )

    private fun splitIntoClauses(tokens: List<TimedToken>): List<Clause> {
        val clauses = ArrayList<Clause>()
        var current = ArrayList<TimedToken>()
        for (token in tokens) {
            current += token
            val trimmed = token.token.trim()
            if (trimmed.isNotEmpty() && trimmed.last() in ClauseEndChars) {
                clauses += Clause(current.first().startMs, current.last().endMs, current)
                current = ArrayList()
            }
        }
        if (current.isNotEmpty()) {
            clauses += Clause(current.first().startMs, current.last().endMs, current)
        }
        return clauses
    }

    private fun fillUnassignedClusters(
        clusters: IntArray,
        clauses: List<Clause>,
        spans: List<LabeledSpeakerSpan>,
    ) {
        val fallback = dominantSpan(
            clauses.first().startMs,
            clauses.last().endMs,
            spans,
        )?.clusterId ?: -1
        for (i in clusters.indices) {
            if (clusters[i] >= 0) continue
            val prev = if (i > 0) clusters[i - 1] else -1
            val next = (i + 1 until clusters.size).firstOrNull { clusters[it] >= 0 }?.let { clusters[it] } ?: -1
            clusters[i] = when {
                prev >= 0 -> prev
                next >= 0 -> next
                else -> fallback
            }
        }
    }

    /** Absorb 1-char interjections or tiny glitches surrounded by the same speaker into their neighbour. */
    private fun smoothTinyClauses(
        clusters: IntArray,
        clauses: List<Clause>,
        cleanText: (String) -> String,
    ) {
        if (clusters.size < 2) return
        for (i in clusters.indices) {
            val text = cleanText(clauses[i].tokens.joinToString(separator = "") { it.token })
            val contentLen = countContentChars(text)
            if (contentLen >= MinClauseCharCount) continue
            val prev = if (i > 0) clusters[i - 1] else -1
            val next = if (i + 1 < clusters.size) clusters[i + 1] else -1
            if (prev >= 0 && prev == next) {
                clusters[i] = prev
            } else if (contentLen == 0 && prev >= 0) {
                clusters[i] = prev
            }
        }
    }

    /**
     * Splits a single punctuation-free group at token timestamps when a clear mid-clause speaker switch occurred.
     * Returns the original group untouched if no strong switch is present.
     */
    private fun splitUnpunctuatedGroup(
        group: TokenGroup,
        spans: List<LabeledSpeakerSpan>,
        cleanText: (String) -> String,
    ): List<TokenGroup> {
        val tokens = group.tokens
        if (tokens.size < MinFallbackSplitChars * 2) return listOf(group)

        val groupSpans = spans.filter { it.endMs > group.startMs && it.startMs < group.endMs }
        val distinct = groupSpans.mapTo(HashSet()) { it.clusterId }
        if (distinct.size <= 1) return listOf(group)

        // Check that at least two distinct speakers each hold a meaningful duration inside this group.
        val durByCluster = HashMap<Int, Long>()
        for (span in groupSpans) {
            val ov = overlapMs(group.startMs, group.endMs, span.startMs, span.endMs)
            if (ov > 0L) durByCluster[span.clusterId] = (durByCluster[span.clusterId] ?: 0L) + ov
        }
        val strongClusters = durByCluster.count { it.value >= MinFallbackSplitDurationMs }
        if (strongClusters < 2) return listOf(group)

        // Assign each token by its midpoint to the covering (or nearest) speaker span.
        val tokenClusters = IntArray(tokens.size) { idx ->
            val tok = tokens[idx]
            val mid = (tok.startMs + tok.endMs) / 2L
            clusterAtTime(mid, groupSpans) ?: group.clusterId
        }

        // Collapse into runs and absorb short < 3-content-char runs into neighbours to prevent choppy splits.
        val runs = ArrayList<TokenGroup>()
        for (i in tokens.indices) {
            val cid = tokenClusters[i]
            val tok = tokens[i]
            val prev = runs.lastOrNull()
            if (prev != null && prev.clusterId == cid) {
                prev.tokens += tok
                prev.endMs = maxOf(prev.endMs, tok.endMs)
            } else {
                runs += TokenGroup(cid, tok.startMs, tok.endMs, mutableListOf(tok))
            }
        }
        if (runs.size <= 1) return listOf(group)

        // Absorb tiny runs into their adjacent run.
        var changed = true
        while (changed && runs.size > 1) {
            changed = false
            for (i in runs.indices) {
                val run = runs[i]
                val text = cleanText(run.tokens.joinToString(separator = "") { it.token })
                val charCount = countContentChars(text)
                val durMs = run.endMs - run.startMs
                if (charCount < MinFallbackSplitChars || durMs < MinFallbackSplitDurationMs) {
                    val targetIdx = when {
                        i == 0 -> 1
                        i == runs.lastIndex -> i - 1
                        runs[i - 1].clusterId == runs[i + 1].clusterId -> i - 1
                        (runs[i - 1].endMs - runs[i - 1].startMs) >= (runs[i + 1].endMs - runs[i + 1].startMs) -> i - 1
                        else -> i + 1
                    }
                    if (targetIdx < i) {
                        runs[targetIdx].tokens.addAll(run.tokens)
                        runs[targetIdx].endMs = maxOf(runs[targetIdx].endMs, run.endMs)
                    } else {
                        val merged = ArrayList<TimedToken>(run.tokens.size + runs[targetIdx].tokens.size)
                        merged.addAll(run.tokens)
                        merged.addAll(runs[targetIdx].tokens)
                        runs[targetIdx] = TokenGroup(
                            clusterId = runs[targetIdx].clusterId,
                            startMs = minOf(run.startMs, runs[targetIdx].startMs),
                            endMs = maxOf(run.endMs, runs[targetIdx].endMs),
                            tokens = merged,
                        )
                    }
                    runs.removeAt(i)
                    // Re-merge neighbours if they now share the same clusterId.
                    if (i > 0 && i < runs.size && runs[i - 1].clusterId == runs[i].clusterId) {
                        runs[i - 1].tokens.addAll(runs[i].tokens)
                        runs[i - 1].endMs = maxOf(runs[i - 1].endMs, runs[i].endMs)
                        runs.removeAt(i)
                    }
                    changed = true
                    break
                }
            }
        }

        // Attach leading punctuation left on a split boundary back to the previous turn's end.
        for (i in 1 until runs.size) {
            val cur = runs[i]
            while (cur.tokens.isNotEmpty()) {
                val firstTrimmed = cur.tokens.first().token.trim()
                if (firstTrimmed.length == 1 && firstTrimmed[0] in ClauseEndChars) {
                    val punct = cur.tokens.removeAt(0)
                    runs[i - 1].tokens += punct
                    runs[i - 1].endMs = maxOf(runs[i - 1].endMs, punct.endMs)
                } else {
                    break
                }
            }
        }
        val cleanedRuns = runs.filter { it.tokens.isNotEmpty() }
        return if (cleanedRuns.size <= 1) listOf(group) else cleanedRuns
    }

    private fun dominantSpan(
        startMs: Long,
        endMs: Long,
        spans: List<LabeledSpeakerSpan>,
        minOverlapMs: Long = 1L,
    ): LabeledSpeakerSpan? {
        val durationByCluster = HashMap<Int, Long>()
        val sampleSpanByCluster = HashMap<Int, LabeledSpeakerSpan>()
        for (span in spans) {
            val ov = overlapMs(startMs, endMs, span.startMs, span.endMs)
            if (ov > 0L) {
                durationByCluster[span.clusterId] = (durationByCluster[span.clusterId] ?: 0L) + ov
                sampleSpanByCluster.putIfAbsent(span.clusterId, span)
            }
        }
        var bestId = -1
        var bestDur = 0L
        for ((cid, dur) in durationByCluster) {
            if (dur > bestDur) {
                bestDur = dur
                bestId = cid
            }
        }
        return if (bestId >= 0 && bestDur >= minOverlapMs) sampleSpanByCluster[bestId] else null
    }

    private fun clusterAtTime(timeMs: Long, spans: List<LabeledSpeakerSpan>): Int? {
        var nearestId: Int? = null
        var nearestDist = Long.MAX_VALUE
        for (span in spans) {
            if (timeMs in span.startMs..span.endMs) return span.clusterId
            val dist = if (timeMs < span.startMs) span.startMs - timeMs else timeMs - span.endMs
            if (dist < nearestDist) {
                nearestDist = dist
                nearestId = span.clusterId
            }
        }
        return nearestId
    }

    private fun makeAlignedCue(
        startMs: Long,
        endMs: Long,
        text: String,
        span: LabeledSpeakerSpan?,
    ): AlignedCue = if (span != null) {
        AlignedCue(
            cue = TranscriptCue(
                startMs = startMs,
                endMs = endMs,
                text = text,
                speakerId = span.speakerId,
                voiceTone = span.voiceTone,
            ),
            clusterId = span.clusterId,
        )
    } else {
        AlignedCue(
            cue = TranscriptCue(startMs = startMs, endMs = endMs, text = text),
            clusterId = null,
        )
    }

    private fun overlapMs(aStart: Long, aEnd: Long, bStart: Long, bEnd: Long): Long =
        (minOf(aEnd, bEnd) - maxOf(aStart, bStart)).coerceAtLeast(0L)

    private fun countContentChars(text: String): Int =
        text.count { !it.isWhitespace() && it !in ClauseEndChars }
}
