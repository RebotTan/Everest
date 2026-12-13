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
    val denoiser: File? = null,
)

/**
 * Manages the optional on-demand speaker-separation pack (~29 MB):
 * - Pyannote segmentation 3.0 (int8, ~1.5 MB) for long-window speaker turn segmentation.
 * - 3D-Speaker CAM++ zh-en advanced (~27 MB) for cross-episode voiceprint embeddings.
 * - GTCRN speech enhancement (~523 KB) to strip BGM/SFX strictly on the speaker-diarization path (ASR keeps raw audio).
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

    /** True when the two core diarization models are present (allows seamless incremental GTCRN upgrades). */
    fun hasCoreModels(): Boolean {
        val dir = pack.directory
        val seg = File(dir, SegmentationFile)
        val emb = File(dir, EmbeddingFile)
        return seg.isFile && seg.length() == SegmentationSizeBytes &&
            emb.isFile && emb.length() == EmbeddingSizeBytes
    }

    fun modelPaths(): SpeakerModelPaths? {
        if (!hasCoreModels()) return null
        val dir = pack.directory
        val denoiser = File(dir, DenoiserFile).takeIf { it.isFile && it.length() == DenoiserSizeBytes }
        return SpeakerModelPaths(
            segmentation = File(dir, SegmentationFile),
            embedding = File(dir, EmbeddingFile),
            denoiser = denoiser,
        )
    }

    /** Quietly fetches the tiny 523 KB GTCRN enhancer if the user already opted into and installed the core pack. */
    fun ensureDenoiserIfOptedIn() {
        if (hasCoreModels() && !isInstalled()) {
            pack.startDownload()
        }
    }

    fun startDownload() = pack.startDownload()

    fun cancelDownload() = pack.cancelDownload()

    fun deleteModel() = pack.deleteModel()

    companion object {
        private const val SegmentationFile = "pyannote-segmentation-3.0.int8.onnx"
        private const val EmbeddingFile = "3dspeaker-campplus-zh-en.onnx"
        private const val DenoiserFile = "gtcrn_simple.onnx"

        private const val SegmentationSizeBytes = 1_540_506L
        private const val EmbeddingSizeBytes = 28_281_165L
        private const val DenoiserSizeBytes = 535_638L

        private const val PyannoteMirror =
            "https://hf-mirror.com/csukuangfj/sherpa-onnx-pyannote-segmentation-3-0/resolve/main/model.int8.onnx"
        private const val PyannoteOrigin =
            "https://huggingface.co/csukuangfj/sherpa-onnx-pyannote-segmentation-3-0/resolve/main/model.int8.onnx"

        private const val EmbeddingMirror =
            "https://hf-mirror.com/csukuangfj/speaker-embedding-models/resolve/main/3dspeaker_speech_campplus_sv_zh_en_16k-common_advanced.onnx"
        private const val EmbeddingOrigin =
            "https://huggingface.co/csukuangfj/speaker-embedding-models/resolve/main/3dspeaker_speech_campplus_sv_zh_en_16k-common_advanced.onnx"

        private const val DenoiserMirror =
            "https://hf-mirror.com/csukuangfj/speech-enhancement-models/resolve/main/gtcrn_simple.onnx"
        private const val DenoiserOrigin =
            "https://huggingface.co/csukuangfj/speech-enhancement-models/resolve/main/gtcrn_simple.onnx"
        private const val DenoiserRelease =
            "https://github.com/k2-fsa/sherpa-onnx/releases/download/speech-enhancement-models/gtcrn_simple.onnx"

        private val Assets = listOf(
            OnDemandAssetPackManager.AssetSpec(
                fileName = SegmentationFile,
                mirrors = listOf(
                    OnDemandAssetPackManager.Mirror(
                        url = PyannoteMirror,
                        sizeBytes = SegmentationSizeBytes,
                        sha256 = "d582f4b4c6b48205de7e0643c57df0df5615a3c176189be3fc461e9d18827b5d",
                    ),
                    OnDemandAssetPackManager.Mirror(
                        url = PyannoteOrigin,
                        sizeBytes = SegmentationSizeBytes,
                        sha256 = "d582f4b4c6b48205de7e0643c57df0df5615a3c176189be3fc461e9d18827b5d",
                    ),
                ),
            ),
            OnDemandAssetPackManager.AssetSpec(
                fileName = EmbeddingFile,
                mirrors = listOf(
                    OnDemandAssetPackManager.Mirror(
                        url = EmbeddingMirror,
                        sizeBytes = EmbeddingSizeBytes,
                        sha256 = "53cab20ba8f2eb2f6e2d89ecc18e88ef3222169b61b4419cbc13666744a4574b",
                    ),
                    OnDemandAssetPackManager.Mirror(
                        url = EmbeddingOrigin,
                        sizeBytes = EmbeddingSizeBytes,
                        sha256 = "53cab20ba8f2eb2f6e2d89ecc18e88ef3222169b61b4419cbc13666744a4574b",
                    ),
                ),
            ),
            OnDemandAssetPackManager.AssetSpec(
                fileName = DenoiserFile,
                mirrors = listOf(
                    OnDemandAssetPackManager.Mirror(
                        url = DenoiserMirror,
                        sizeBytes = DenoiserSizeBytes,
                        sha256 = "e77603ac0c23dac3227dd2d7135b3a585cbee2679048aecfa886657d3ae1b534",
                    ),
                    OnDemandAssetPackManager.Mirror(
                        url = DenoiserOrigin,
                        sizeBytes = DenoiserSizeBytes,
                        sha256 = "e77603ac0c23dac3227dd2d7135b3a585cbee2679048aecfa886657d3ae1b534",
                    ),
                    OnDemandAssetPackManager.Mirror(
                        url = DenoiserRelease,
                        sizeBytes = DenoiserSizeBytes,
                        sha256 = "e77603ac0c23dac3227dd2d7135b3a585cbee2679048aecfa886657d3ae1b534",
                    ),
                ),
            ),
        )
    }
}
