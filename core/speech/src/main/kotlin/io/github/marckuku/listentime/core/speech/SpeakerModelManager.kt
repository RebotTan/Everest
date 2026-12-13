package io.github.marckuku.listentime.core.speech

import android.content.Context
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.StateFlow

data class SpeakerModelPaths(
    val segmentation: File,
    val embedding: File,
)

/**
 * Manages the optional on-demand speaker-separation pack (~28.5 MB):
 * - Pyannote segmentation 3.0 (int8, ~1.5 MB) to split seamless narrator/dialogue turns without pauses.
 * - 3D-Speaker CAM++ zh-en advanced (~27 MB) to extract cross-episode voiceprint embeddings.
 */
class SpeakerModelManager(
    directory: File,
    scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) {
    constructor(context: Context, scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)) : this(
        directory = File(context.applicationContext.filesDir, "speech/models/speaker-diarization-v1"),
        scope = scope,
    )

    private val pack = OnDemandAssetPackManager(
        directory = directory,
        assets = Assets,
        scope = scope,
    )

    val state: StateFlow<ModelDownloadState> = pack.state

    val packSizeBytes: Long = pack.packSizeBytes

    fun isInstalled(): Boolean = pack.isInstalled()

    fun modelPaths(): SpeakerModelPaths? {
        if (!pack.isInstalled()) return null
        val dir = pack.directory
        return SpeakerModelPaths(
            segmentation = File(dir, SegmentationFile),
            embedding = File(dir, EmbeddingFile),
        )
    }

    fun startDownload() = pack.startDownload()

    fun cancelDownload() = pack.cancelDownload()

    fun deleteModel() = pack.deleteModel()

    companion object {
        private const val SegmentationFile = "pyannote-segmentation-3.0.int8.onnx"
        private const val EmbeddingFile = "3dspeaker-campplus-zh-en.onnx"

        private const val PyannoteMirror =
            "https://hf-mirror.com/csukuangfj/sherpa-onnx-pyannote-segmentation-3-0/resolve/main/model.int8.onnx"
        private const val PyannoteOrigin =
            "https://huggingface.co/csukuangfj/sherpa-onnx-pyannote-segmentation-3-0/resolve/main/model.int8.onnx"

        private const val EmbeddingMirror =
            "https://hf-mirror.com/csukuangfj/speaker-embedding-models/resolve/main/3dspeaker_speech_campplus_sv_zh_en_16k-common_advanced.onnx"
        private const val EmbeddingOrigin =
            "https://huggingface.co/csukuangfj/speaker-embedding-models/resolve/main/3dspeaker_speech_campplus_sv_zh_en_16k-common_advanced.onnx"

        private val Assets = listOf(
            OnDemandAssetPackManager.AssetSpec(
                fileName = SegmentationFile,
                mirrors = listOf(
                    OnDemandAssetPackManager.Mirror(
                        url = PyannoteMirror,
                        sizeBytes = 1_540_506L,
                        sha256 = "d582f4b4c6b48205de7e0643c57df0df5615a3c176189be3fc461e9d18827b5d",
                    ),
                    OnDemandAssetPackManager.Mirror(
                        url = PyannoteOrigin,
                        sizeBytes = 1_540_506L,
                        sha256 = "d582f4b4c6b48205de7e0643c57df0df5615a3c176189be3fc461e9d18827b5d",
                    ),
                ),
            ),
            OnDemandAssetPackManager.AssetSpec(
                fileName = EmbeddingFile,
                mirrors = listOf(
                    OnDemandAssetPackManager.Mirror(
                        url = EmbeddingMirror,
                        sizeBytes = 28_281_165L,
                        sha256 = "53cab20ba8f2eb2f6e2d89ecc18e88ef3222169b61b4419cbc13666744a4574b",
                    ),
                    OnDemandAssetPackManager.Mirror(
                        url = EmbeddingOrigin,
                        sizeBytes = 28_281_165L,
                        sha256 = "53cab20ba8f2eb2f6e2d89ecc18e88ef3222169b61b4419cbc13666744a4574b",
                    ),
                ),
            ),
        )
    }
}
