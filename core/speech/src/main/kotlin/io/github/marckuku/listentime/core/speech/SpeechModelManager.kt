package io.github.marckuku.listentime.core.speech

import android.content.Context
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.StateFlow

data class SpeechModelPaths(
    val encoder: File,
    val decoder: File,
    val joiner: File,
    val tokens: File,
    val sileroVad: File,
)

/**
 * Manages the on-demand offline speech recognition pack (X-ASR Zipformer Transducer int8 + Silero VAD).
 *
 * Files are fetched on demand (China mirror primary, HuggingFace/GitHub fallback), verified by size and SHA-256,
 * and stored inside app-private storage so they can be removed cleanly at any time.
 */
class SpeechModelManager(
    directory: File,
    scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    legacyDirectories: List<File> = emptyList(),
) {
    constructor(context: Context, scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)) : this(
        directory = File(context.applicationContext.filesDir, "speech/models/x-asr-zipformer-int8"),
        scope = scope,
        legacyDirectories = listOf(
            File(context.applicationContext.filesDir, "speech/models/sense-voice-int8"),
            File(context.applicationContext.filesDir, "speech/models/speaker-diarization-v1"),
            File(context.applicationContext.filesDir, "speech/voices"),
        ),
    )

    private val pack = OnDemandAssetPackManager(
        directory = directory,
        assets = Assets,
        scope = scope,
        legacyDirectories = legacyDirectories,
    )

    val state: StateFlow<ModelDownloadState> = pack.state

    /** Total nominal size of the offline pack in bytes, for UI hints before downloading. */
    val packSizeBytes: Long = pack.packSizeBytes

    fun isInstalled(): Boolean = pack.isInstalled()

    fun modelPaths(): SpeechModelPaths? {
        if (!pack.isInstalled()) return null
        val dir = pack.directory
        return SpeechModelPaths(
            encoder = File(dir, EncoderFile),
            decoder = File(dir, DecoderFile),
            joiner = File(dir, JoinerFile),
            tokens = File(dir, TokensFile),
            sileroVad = File(dir, VadFile),
        )
    }

    fun startDownload() = pack.startDownload()

    fun cancelDownload() = pack.cancelDownload()

    fun deleteModel() = pack.deleteModel()

    companion object {
        private const val EncoderFile = "encoder-epoch-99-avg-1.int8.onnx"
        private const val DecoderFile = "decoder-epoch-99-avg-1.onnx"
        private const val JoinerFile = "joiner-epoch-99-avg-1.int8.onnx"
        private const val TokensFile = "tokens.txt"
        private const val VadFile = "silero_vad.onnx"

        private const val HfMirrorBase =
            "https://hf-mirror.com/csukuangfj2/sherpa-onnx-x-asr-zipformer-transducer-zh-en-punct-int8-2026-06-03/resolve/main"
        private const val HfOriginBase =
            "https://huggingface.co/csukuangfj2/sherpa-onnx-x-asr-zipformer-transducer-zh-en-punct-int8-2026-06-03/resolve/main"

        private fun xAsrAsset(fileName: String, sizeBytes: Long, sha256: String) =
            OnDemandAssetPackManager.AssetSpec(
                fileName = fileName,
                mirrors = listOf(
                    OnDemandAssetPackManager.Mirror("$HfMirrorBase/$fileName", sizeBytes, sha256),
                    OnDemandAssetPackManager.Mirror("$HfOriginBase/$fileName", sizeBytes, sha256),
                ),
            )

        private val Assets = listOf(
            xAsrAsset(
                fileName = TokensFile,
                sizeBytes = 58_806L,
                sha256 = "b818a60878b9aae978cbb8ad594acbd403d76d1af2e31ef4197c84e2dbdba27c",
            ),
            OnDemandAssetPackManager.AssetSpec(
                fileName = VadFile,
                mirrors = listOf(
                    OnDemandAssetPackManager.Mirror(
                        url = "https://modelscope.cn/models/manyeyes/silero-vad-onnx/resolve/master/silero_vad.onnx",
                        sizeBytes = 1_807_522L,
                        sha256 = "a35ebf52fd3ce5f1469b2a36158dba761bc47b973ea3382b3186ca15b1f5af28",
                    ),
                    OnDemandAssetPackManager.Mirror(
                        url = "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/silero_vad.onnx",
                        sizeBytes = 643_854L,
                        sha256 = "9e2449e1087496d8d4caba907f23e0bd3f78d91fa552479bb9c23ac09cbb1fd6",
                    ),
                ),
            ),
            xAsrAsset(
                fileName = JoinerFile,
                sizeBytes = 2_581_422L,
                sha256 = "aedb7fa697b2ab43f20499826fff7c997eea7d67db77be97769aeeeb726e63b3",
            ),
            xAsrAsset(
                fileName = DecoderFile,
                sizeBytes = 11_309_084L,
                sha256 = "a9fe7c320337e6f510809c028a8accf074d45f42aab852e2d29830babc41a3f9",
            ),
            xAsrAsset(
                fileName = EncoderFile,
                sizeBytes = 161_744_450L,
                sha256 = "fe0198b52626f2a1012ebb6d6a7259c5137c4c964f3a524135e353f4687b5d14",
            ),
        )
    }
}
