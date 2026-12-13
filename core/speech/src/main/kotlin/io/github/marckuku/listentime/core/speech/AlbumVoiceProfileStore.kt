package io.github.marckuku.listentime.core.speech

import android.content.Context
import java.io.File
import kotlin.math.sqrt
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** One tracked voice cluster persisted at the album level so narrator & recurring actors stay consistent across episodes. */
@Serializable
internal data class VoiceCluster(
    val id: Int,
    val centroid: List<Float>,
    val totalDurationMs: Long,
    val sampleCount: Int,
    val pitchSamples: List<Float> = emptyList(),
)

/** Per-album voice profile storing the dominant narrator voiceprint and recurring character clusters. */
@Serializable
internal data class AlbumVoiceProfile(
    val albumId: String,
    val narratorClusterId: Int? = null,
    val nextClusterId: Int = 1,
    val clusters: List<VoiceCluster> = emptyList(),
    val updatedAtMs: Long = 0L,
)

internal data class VoiceAssignment(
    val speakerId: Int,
    val voiceTone: VoiceTone,
    val clusterId: Int?,
    val narratorChanged: Boolean,
)

/**
 * Online voice tracker tuned specifically for multi-cast audiobooks where one narrator dominates (~60–80% of runtime)
 * and character dialogue comes from distinct voice actors.
 *
 * Key behaviours:
 * - Automatically locks the longest-speaking cluster as the narrator once enough speech has been observed, and reuses
 *   that narrator voiceprint from the very first line of subsequent episodes in the same album.
 * - Keeps short segments (< 750 ms) or unvoiced noise conservative (treated as narrator) rather than flashing false bars.
 * - Uses a slightly more forgiving match threshold for the locked narrator to absorb dramatic narration shifts.
 * - Re-evaluates earlier cues in the current pass whenever the narrator locks or updates during a cold start.
 */
internal class AlbumVoiceTracker(initial: AlbumVoiceProfile) {
    private val albumId: String = initial.albumId
    private var narratorClusterId: Int? = initial.narratorClusterId
    private var nextClusterId: Int = initial.nextClusterId.coerceAtLeast(1)
    private val clusters = initial.clusters.mapTo(ArrayList()) { cluster ->
        MutableCluster(
            id = cluster.id,
            centroid = normalize(cluster.centroid.toFloatArray()),
            totalDurationMs = cluster.totalDurationMs,
            sampleCount = cluster.sampleCount,
            pitchSamples = cluster.pitchSamples.toMutableList(),
        )
    }

    private class MutableCluster(
        val id: Int,
        var centroid: FloatArray,
        var totalDurationMs: Long,
        var sampleCount: Int,
        val pitchSamples: MutableList<Float>,
    )

    fun assign(
        embedding: FloatArray?,
        durationMs: Long,
        pitchHz: Float?,
    ): VoiceAssignment = assignWithAnchor(embedding, durationMs, pitchHz, anchoredClusterId = null)

    /**
     * Assigns a window speaker track to an album-level voice cluster. When [anchoredClusterId] is supplied from the
     * previous window's 4 s overlap region, matching that cluster uses a gentler threshold so recurring voices stay
     * visually continuous across window seams.
     */
    fun assignWithAnchor(
        embedding: FloatArray?,
        durationMs: Long,
        pitchHz: Float?,
        anchoredClusterId: Int? = null,
    ): VoiceAssignment {
        if (embedding == null || embedding.isEmpty() || durationMs < MinClassifyDurationMs) {
            if (anchoredClusterId != null) {
                val anchored = clusters.firstOrNull { it.id == anchoredClusterId }
                if (anchored != null) {
                    anchored.totalDurationMs += durationMs.coerceAtLeast(0L)
                    val (speakerId, tone) = roleForCluster(anchored.id)
                    return VoiceAssignment(speakerId, tone, anchored.id, narratorChanged = false)
                }
            }
            return VoiceAssignment(speakerId = 0, voiceTone = VoiceTone.Narrator, clusterId = null, narratorChanged = false)
        }
        val normalized = normalize(embedding)
        if (!isUnitVector(normalized)) {
            return VoiceAssignment(speakerId = 0, voiceTone = VoiceTone.Narrator, clusterId = null, narratorChanged = false)
        }

        val previousNarrator = effectiveNarratorClusterId()
        val matched = findBestCluster(normalized, anchoredClusterId)
        val activeCluster = if (matched != null) {
            updateCluster(matched, normalized, durationMs, pitchHz)
            matched
        } else {
            createCluster(normalized, durationMs, pitchHz)
        }

        updateNarratorLock()
        val narratorChanged = effectiveNarratorClusterId() != previousNarrator
        val (speakerId, tone) = roleForCluster(activeCluster.id)
        return VoiceAssignment(
            speakerId = speakerId,
            voiceTone = tone,
            clusterId = activeCluster.id,
            narratorChanged = narratorChanged,
        )
    }

    fun roleForCluster(clusterId: Int?): Pair<Int, VoiceTone> {
        if (clusterId == null) return 0 to VoiceTone.Narrator
        val activeNarrator = effectiveNarratorClusterId() ?: return 0 to VoiceTone.Narrator
        if (clusterId == activeNarrator) return 0 to VoiceTone.Narrator
        val cluster = clusters.firstOrNull { it.id == clusterId } ?: return 0 to VoiceTone.Narrator
        return cluster.id to PitchEstimator.classifyTone(cluster.pitchSamples)
    }

    /**
     * Returns the locked album narrator when established, or provisionally uses the longest-speaking cluster as soon
     * as >= 2 distinct voices exist so dialogue-heavy episodes immediately render speaker bars without suppressing
     * single-narrator solo books.
     */
    private fun effectiveNarratorClusterId(): Int? {
        val locked = narratorClusterId
        if (locked != null && clusters.any { it.id == locked }) return locked
        if (clusters.size < 2) return null
        return clusters.maxByOrNull { it.totalDurationMs }?.id
    }

    fun snapshot(nowMs: Long = System.currentTimeMillis()): AlbumVoiceProfile = AlbumVoiceProfile(
        albumId = albumId,
        narratorClusterId = narratorClusterId,
        nextClusterId = nextClusterId,
        clusters = clusters.map { c ->
            VoiceCluster(
                id = c.id,
                centroid = c.centroid.toList(),
                totalDurationMs = c.totalDurationMs,
                sampleCount = c.sampleCount,
                pitchSamples = c.pitchSamples.toList(),
            )
        },
        updatedAtMs = nowMs,
    )

    private fun findBestCluster(vector: FloatArray, anchoredClusterId: Int? = null): MutableCluster? {
        var bestCluster: MutableCluster? = null
        var bestScore = Float.NEGATIVE_INFINITY
        for (cluster in clusters) {
            if (cluster.centroid.size != vector.size) continue
            val sim = dot(vector, cluster.centroid)
            val threshold = when (cluster.id) {
                anchoredClusterId -> AnchorMatchThreshold
                narratorClusterId -> NarratorMatchThreshold
                else -> CharacterMatchThreshold
            }
            if (sim >= threshold && sim > bestScore) {
                bestScore = sim
                bestCluster = cluster
            }
        }
        return bestCluster
    }

    private fun updateCluster(
        cluster: MutableCluster,
        vector: FloatArray,
        durationMs: Long,
        pitchHz: Float?,
    ) {
        val weight = minOf(cluster.sampleCount, MaxCentroidWeight).toFloat()
        val blended = FloatArray(vector.size) { i ->
            (cluster.centroid[i] * weight + vector[i]) / (weight + 1f)
        }
        cluster.centroid = normalize(blended)
        cluster.totalDurationMs += durationMs
        cluster.sampleCount += 1
        if (pitchHz != null) {
            if (cluster.pitchSamples.size >= MaxPitchSamples) {
                cluster.pitchSamples.removeAt(0)
            }
            cluster.pitchSamples += pitchHz
        }
    }

    private fun createCluster(
        vector: FloatArray,
        durationMs: Long,
        pitchHz: Float?,
    ): MutableCluster {
        if (clusters.size >= MaxClustersPerAlbum) {
            val victim = clusters
                .filter { it.id != narratorClusterId }
                .minByOrNull { it.totalDurationMs }
            if (victim != null) clusters.remove(victim)
        }
        val created = MutableCluster(
            id = nextClusterId++,
            centroid = vector.copyOf(),
            totalDurationMs = durationMs,
            sampleCount = 1,
            pitchSamples = if (pitchHz != null) mutableListOf(pitchHz) else mutableListOf(),
        )
        clusters += created
        return created
    }

    private fun updateNarratorLock() {
        if (clusters.isEmpty()) return
        val totalAllMs = clusters.sumOf { it.totalDurationMs }
        val sorted = clusters.sortedByDescending { it.totalDurationMs }
        val top = sorted.first()
        val second = sorted.getOrNull(1)

        val currentNarrator = narratorClusterId?.let { id -> clusters.firstOrNull { it.id == id } }
        if (currentNarrator == null) {
            val hasEnoughEvidence = totalAllMs >= NarratorMinTotalMs && top.totalDurationMs >= NarratorMinClusterMs
            val leadsCleanly = top.totalDurationMs >= (totalAllMs * NarratorMinShare).toLong() &&
                (second == null || top.totalDurationMs >= (second.totalDurationMs * NarratorLeadRatio).toLong())
            if (hasEnoughEvidence && leadsCleanly) {
                narratorClusterId = top.id
            }
        } else if (top.id != currentNarrator.id) {
            // Allow correction if a cold-start episode opened with a long character monologue before the narrator appeared.
            val clearlyOvertaken = top.totalDurationMs >= NarratorOverrideMinMs &&
                top.totalDurationMs >= (currentNarrator.totalDurationMs * NarratorOverrideRatio).toLong()
            if (clearlyOvertaken) {
                narratorClusterId = top.id
            }
        }
    }

    companion object {
        const val MinClassifyDurationMs = 650L
        private const val AnchorMatchThreshold = 0.46f
        private const val NarratorMatchThreshold = 0.56f
        private const val CharacterMatchThreshold = 0.54f
        private const val MaxCentroidWeight = 40
        private const val MaxPitchSamples = 16
        private const val MaxClustersPerAlbum = 16
        private const val NarratorMinTotalMs = 8_000L
        private const val NarratorMinClusterMs = 4_000L
        private const val NarratorMinShare = 0.38f
        private const val NarratorLeadRatio = 1.20f
        private const val NarratorOverrideMinMs = 16_000L
        private const val NarratorOverrideRatio = 1.50f

        internal fun normalize(raw: FloatArray): FloatArray {
            var sumSq = 0.0
            for (v in raw) sumSq += (v * v).toDouble()
            val norm = sqrt(sumSq).toFloat()
            if (norm <= 1e-8f) return FloatArray(raw.size)
            return FloatArray(raw.size) { i -> raw[i] / norm }
        }

        private fun isUnitVector(vector: FloatArray): Boolean {
            var sumSq = 0.0
            for (v in vector) sumSq += (v * v).toDouble()
            return sumSq > 0.5
        }

        private fun dot(a: FloatArray, b: FloatArray): Float {
            var sum = 0.0
            for (i in a.indices) sum += (a[i] * b[i]).toDouble()
            return sum.toFloat()
        }
    }
}

/**
 * Local LRU store of per-album voice profiles (`filesDir/speech/voices/<albumId>.json`), kept tiny (~4–8 KB each).
 */
internal class AlbumVoiceProfileStore(
    private val directory: File,
    private val maxAlbums: Int = MaxAlbums,
) {
    constructor(context: Context) : this(File(context.applicationContext.filesDir, "speech/voices"))

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val lock = Any()

    fun read(albumId: String): AlbumVoiceProfile = synchronized(lock) {
        val file = fileFor(albumId)
        if (!file.exists()) return AlbumVoiceProfile(albumId = albumId)
        val parsed = runCatching { json.decodeFromString<AlbumVoiceProfile>(file.readText()) }.getOrNull()
        if (parsed != null) {
            runCatching { file.setLastModified(System.currentTimeMillis()) }
            parsed
        } else {
            AlbumVoiceProfile(albumId = albumId)
        }
    }

    fun save(profile: AlbumVoiceProfile) {
        if (profile.clusters.isEmpty()) return
        synchronized(lock) {
            runCatching {
                directory.mkdirs()
                val target = fileFor(profile.albumId)
                val temp = File(directory, "${target.name}.tmp")
                val payload = json.encodeToString(AlbumVoiceProfile.serializer(), profile)
                temp.writeText(payload)
                if (!temp.renameTo(target)) {
                    target.writeText(payload)
                    temp.delete()
                }
                evictLocked(keepFileName = target.name)
            }
        }
    }

    fun clearAll() = synchronized(lock) {
        directory.listFiles()?.forEach { it.delete() }
    }

    private fun evictLocked(keepFileName: String) {
        val files = directory.listFiles()
            ?.filter { it.isFile && it.name.endsWith(".json") }
            ?: return
        if (files.size <= maxAlbums) return
        val excess = files.size - maxAlbums
        files
            .filter { it.name != keepFileName }
            .sortedBy { it.lastModified() }
            .take(excess)
            .forEach { it.delete() }
    }

    private fun fileFor(albumId: String): File {
        val safe = albumId.replace(Regex("[^A-Za-z0-9_-]"), "_").ifBlank { "unknown" }
        return File(directory, "$safe.json")
    }

    companion object {
        private const val MaxAlbums = 120
    }
}
