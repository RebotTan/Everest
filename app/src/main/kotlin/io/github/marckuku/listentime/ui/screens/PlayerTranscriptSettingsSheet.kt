package io.github.marckuku.listentime.ui.screens

import android.text.format.Formatter
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.marckuku.listentime.R
import io.github.marckuku.listentime.XmApplication
import io.github.marckuku.listentime.core.designsystem.XmAlertDialog
import io.github.marckuku.listentime.core.designsystem.XmLayout
import io.github.marckuku.listentime.core.designsystem.XmSheet
import io.github.marckuku.listentime.core.speech.AlbumGlossaryStore
import io.github.marckuku.listentime.core.speech.EpisodeTranscriptionState
import io.github.marckuku.listentime.core.speech.GlossaryEntry
import io.github.marckuku.listentime.core.speech.GlossaryPronoun
import io.github.marckuku.listentime.core.speech.ModelDownloadState
import io.github.marckuku.listentime.core.speech.ModelError
import io.github.marckuku.listentime.core.speech.TranscriptManager
import io.github.marckuku.listentime.core.speech.TranscriptRefineState
import io.github.marckuku.listentime.ui.components.FloatingSheet
import io.github.marckuku.listentime.ui.components.FloatingSheetHeader
import io.github.marckuku.listentime.ui.components.SettingsCard
import io.github.marckuku.listentime.ui.components.SettingsDivider
import io.github.marckuku.listentime.ui.components.SettingsPillButton
import io.github.marckuku.listentime.ui.components.SettingsRow
import io.github.marckuku.listentime.ui.components.SheetHeader
import io.github.marckuku.listentime.ui.components.SheetPresets
import io.github.marckuku.listentime.ui.components.XmTextField
import io.github.marckuku.listentime.ui.icons.XmIcons
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Top-right settings sheet for the transcript page: manages the current album's character/term glossary
 * (shared across every episode of the album) as well as on-device transcription actions and offline pack status.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PlayerTranscriptSettingsSheet(
    albumId: String,
    albumTitle: String,
    episodeTitle: String = "",
    albumIntro: String? = null,
    trackId: String,
    hasOfficialTranscript: Boolean,
    preferGenerated: Boolean,
    onPreferGenerated: (Boolean) -> Unit,
    preferRefined: Boolean = true,
    onPreferRefined: (Boolean) -> Unit = {},
    speech: TranscriptManager,
    onTranscribe: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    val glossaries by speech.glossaries.glossaries.collectAsStateWithLifecycle()
    val modelState by speech.models.state.collectAsStateWithLifecycle()
    val autoTranscribe by speech.autoTranscribe.collectAsStateWithLifecycle()
    val states by speech.states.collectAsStateWithLifecycle()
    val episodeState = states[trackId] ?: EpisodeTranscriptionState.Idle
    val refineStates by speech.refiningStates.collectAsStateWithLifecycle()
    val refineState = refineStates[trackId] ?: TranscriptRefineState.Idle
    val aiConfig = speech.aiSettings?.config?.collectAsStateWithLifecycle()?.value
    val aiReady = aiConfig?.isConfigured == true && speech.aiClient != null
    val entries = glossaries[albumId]?.entries.orEmpty()
    val context = LocalContext.current

    val isRunning = episodeState is EpisodeTranscriptionState.Running
    val waitingForAudio = (episodeState as? EpisodeTranscriptionState.Running)?.waitingForAudio == true
    val canRefineNow = !isRunning || waitingForAudio
    val isRefining = refineState is TranscriptRefineState.Running
    val hasGenerated = when (episodeState) {
        is EpisodeTranscriptionState.Ready -> episodeState.transcript.cues.isNotEmpty()
        is EpisodeTranscriptionState.Running -> episodeState.cues.isNotEmpty()
        else -> false
    }
    val hasRefined = when (episodeState) {
        is EpisodeTranscriptionState.Ready -> episodeState.transcript.refinedCues.isNotEmpty()
        is EpisodeTranscriptionState.Running -> episodeState.refinedCues.isNotEmpty()
        else -> false
    }

    FloatingSheet(
        onDismiss = onDismiss,
        sheetState = sheetState,
        scrollable = true,
        verticalSpacing = 14.dp,
    ) { dismiss ->
        FloatingSheetHeader(
            title = stringResource(R.string.player_transcript_settings),
            supporting = albumTitle.takeIf { it.isNotBlank() },
            onDismiss = dismiss,
        )

            val app = context.applicationContext as? XmApplication
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                AlbumGlossaryEditor(
                    albumId = albumId,
                    albumTitle = albumTitle,
                    entries = entries,
                    store = speech.glossaries,
                    onExtractFromAlbum = if (aiReady && albumId.isNotBlank()) ({
                        val richHtml = withContext(Dispatchers.IO) {
                            runCatching { app?.album?.introduction(albumId, app.accounts.primaryCredentials()) }.getOrNull()
                        }
                        speech.extractGlossaryFromAlbum(
                            albumId = albumId,
                            albumTitle = albumTitle,
                            albumIntro = albumIntro,
                            richIntroHtml = richHtml,
                        )
                    }) else null,
                    modifier = Modifier.padding(16.dp),
                )
            }

            if (hasOfficialTranscript && (hasGenerated || isRunning)) {
                SheetPresets(
                    options = listOf(false, true),
                    selected = preferGenerated,
                    label = { generated ->
                        stringResource(
                            if (generated) R.string.transcript_speech_use_generated else R.string.transcript_speech_use_official,
                        )
                    },
                    onSelect = onPreferGenerated,
                )
            }

            if (aiReady && hasRefined) {
                SheetPresets(
                    options = listOf(true, false),
                    selected = preferRefined,
                    label = { refined ->
                        stringResource(
                            if (refined) R.string.ai_asr_view_refined else R.string.ai_asr_view_raw,
                        )
                    },
                    onSelect = onPreferRefined,
                )
            }

            SettingsCard {
                if (isRunning) {
                    SettingsRow(
                        title = stringResource(R.string.transcript_speech_cancel),
                        icon = XmIcons.Outlined.Cancel,
                        onClick = { speech.cancel(trackId) },
                    )
                } else {
                    SettingsRow(
                        title = stringResource(
                            if (hasGenerated) R.string.transcript_speech_retry else R.string.transcript_speech_start,
                        ),
                        icon = XmIcons.Outlined.AutoAwesome,
                        onClick = {
                            onPreferGenerated(true)
                            if (modelState is ModelDownloadState.Ready) {
                                onTranscribe()
                                onDismiss()
                            } else if (modelState !is ModelDownloadState.Downloading) {
                                speech.models.startDownload()
                            }
                        },
                    )
                }

                if (hasGenerated && !isRunning) {
                    SettingsDivider()
                    SettingsRow(
                        title = stringResource(R.string.transcript_speech_delete),
                        icon = XmIcons.Outlined.Delete,
                        onClick = {
                            speech.deleteTranscript(trackId)
                            if (hasOfficialTranscript) onPreferGenerated(false)
                        },
                    )
                }

                SettingsDivider()
                SettingsRow(
                    title = stringResource(R.string.settings_speech_auto_transcribe),
                    icon = XmIcons.Outlined.Sync,
                    supporting = stringResource(R.string.settings_speech_auto_transcribe_hint),
                    role = Role.Switch,
                    onClick = { speech.setAutoTranscribe(!autoTranscribe) },
                    trailing = { Switch(checked = autoTranscribe, onCheckedChange = null) },
                )

                if (aiReady) {
                    val autoRefine = aiConfig.asrRefineAutoEnabled
                    val refineRunning = refineState as? TranscriptRefineState.Running
                    val refineFailed = refineState as? TranscriptRefineState.Failed
                    val refinedCueCount = when (episodeState) {
                        is EpisodeTranscriptionState.Ready -> episodeState.transcript.refinedCues.size
                        is EpisodeTranscriptionState.Running -> episodeState.refinedCues.size
                        else -> 0
                    }
                    val refineSupporting = when {
                        refineRunning != null && refineRunning.refinedCues > 0 && refineRunning.totalCues > 0 -> stringResource(
                            R.string.ai_asr_refining_progress,
                            refineRunning.refinedCues,
                            refineRunning.totalCues,
                        )
                        refineRunning != null -> stringResource(R.string.ai_asr_refining)
                        refineFailed != null -> refineFailed.message?.takeIf { it.isNotBlank() }?.let {
                            stringResource(R.string.ai_asr_refine_failed_detail, it)
                        } ?: stringResource(R.string.ai_asr_refine_failed)
                        refinedCueCount > 0 -> stringResource(R.string.ai_asr_refine_done, refinedCueCount)
                        else -> stringResource(R.string.ai_asr_refine_now_hint)
                    }
                    SettingsDivider()
                    SettingsRow(
                        title = stringResource(R.string.ai_asr_auto_title),
                        icon = XmIcons.Outlined.AutoAwesome,
                        supporting = stringResource(R.string.ai_asr_auto_hint),
                        role = Role.Switch,
                        onClick = {
                            val nextEnabled = !autoRefine
                            speech.aiSettings?.update { it.copy(asrRefineAutoEnabled = nextEnabled) }
                            if (nextEnabled && hasGenerated && !hasRefined && canRefineNow && !isRefining) {
                                onPreferGenerated(true)
                                onPreferRefined(true)
                                speech.refineEpisode(
                                    albumId = albumId,
                                    albumTitle = albumTitle,
                                    trackId = trackId,
                                    episodeTitle = episodeTitle,
                                    albumIntro = albumIntro,
                                    resetExisting = false,
                                )
                            }
                        },
                        trailing = { Switch(checked = autoRefine, onCheckedChange = null) },
                    )
                    if (hasGenerated && canRefineNow) {
                        SettingsDivider()
                        if (isRefining) {
                            SettingsRow(
                                title = stringResource(R.string.ai_asr_cancel_refine),
                                icon = XmIcons.Outlined.Cancel,
                                supporting = refineSupporting,
                                onClick = { speech.cancelRefine(trackId) },
                            )
                        } else {
                            SettingsRow(
                                title = stringResource(
                                    if (hasRefined) R.string.ai_asr_refine_again else R.string.ai_asr_refine_now,
                                ),
                                icon = XmIcons.Outlined.Refresh,
                                supporting = refineSupporting,
                                onClick = {
                                    onPreferGenerated(true)
                                    onPreferRefined(true)
                                    speech.refineEpisode(
                                        albumId = albumId,
                                        albumTitle = albumTitle,
                                        trackId = trackId,
                                        episodeTitle = episodeTitle,
                                        albumIntro = albumIntro,
                                        resetExisting = true,
                                    )
                                    onDismiss()
                                },
                            )
                        }
                    }
                }

                SettingsDivider()
                SpeechPackStatusRow(
                    modelState = modelState,
                    packSizeLabel = Formatter.formatShortFileSize(context, speech.models.packSizeBytes),
                    onDownload = { speech.models.startDownload() },
                    onCancel = { speech.models.cancelDownload() },
                    onDelete = { speech.deleteModel() },
                )
            }
    }
}

/**
 * Reusable editor for one album's proper-noun glossary, shared by the player's transcript settings sheet
 * and the global album glossaries screen inside audiobook settings.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AlbumGlossaryEditor(
    albumId: String,
    albumTitle: String,
    entries: List<GlossaryEntry>,
    store: AlbumGlossaryStore,
    onExtractFromAlbum: (suspend () -> Result<Int>)? = null,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val resources = LocalResources.current
    var input by remember(albumId) { mutableStateOf("") }
    var editingEntry by remember(albumId) { mutableStateOf<GlossaryEntry?>(null) }
    var extracting by remember(albumId) { mutableStateOf(false) }
    var extractNotice by remember(albumId) { mutableStateOf<Pair<String, Boolean>?>(null) }

    fun submit() {
        if (input.isBlank()) return
        store.addTerms(albumId, albumTitle, input)
        input = ""
    }

    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                stringResource(R.string.transcript_glossary_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            if (onExtractFromAlbum != null) {
                if (extracting) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = stringResource(R.string.ai_glossary_extracting),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                } else {
                    SettingsPillButton(
                        label = stringResource(R.string.ai_glossary_extract_action),
                        onClick = {
                            if (extracting) return@SettingsPillButton
                            extracting = true
                            extractNotice = null
                            scope.launch {
                                val res = onExtractFromAlbum()
                                extracting = false
                                extractNotice = res.fold(
                                    onSuccess = { added ->
                                        val msg = if (added > 0) {
                                            resources.getString(R.string.ai_glossary_extract_done, added)
                                        } else {
                                            resources.getString(R.string.ai_glossary_extract_empty)
                                        }
                                        msg to false
                                    },
                                    onFailure = { err ->
                                        val detail = err.message?.trim()?.take(80).orEmpty().ifBlank { "error" }
                                        resources.getString(R.string.ai_glossary_extract_failed, detail) to true
                                    },
                                )
                            }
                        },
                    )
                }
            }
            if (entries.isNotEmpty()) {
                TextButton(
                    onClick = { store.clearAlbum(albumId) },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                ) {
                    Text(stringResource(R.string.transcript_glossary_clear_album))
                }
            }
        }

        extractNotice?.let { (message, isError) ->
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
            )
        }

        Text(
            stringResource(R.string.transcript_glossary_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            XmTextField(
                value = input,
                onValueChange = { input = it },
                modifier = Modifier.weight(1f),
                placeholder = stringResource(R.string.transcript_glossary_input_placeholder),
                imeAction = ImeAction.Done,
                onImeAction = ::submit,
            )
            Button(
                onClick = ::submit,
                enabled = input.isNotBlank(),
                shape = MaterialTheme.shapes.large,
                modifier = Modifier.heightIn(min = 52.dp),
                contentPadding = PaddingValues(horizontal = 18.dp),
            ) {
                Text(stringResource(R.string.transcript_glossary_add))
            }
        }

        if (entries.isEmpty()) {
            Text(
                stringResource(R.string.transcript_glossary_empty),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp),
            )
        } else {
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                entries.forEach { entry ->
                    val isTwoChar = entry.term.length == 2
                    val strictActive = entry.strict && isTwoChar
                    val pronounLabel = pronounShortLabel(entry.pronoun)
                    val labelText = buildString {
                        append(entry.term)
                        if (pronounLabel != null) {
                            append(" · ")
                            append(pronounLabel)
                        }
                        if (strictActive) {
                            append(" · ")
                            append(stringResource(R.string.transcript_glossary_strict_label))
                        }
                    }
                    InputChip(
                        selected = strictActive || entry.pronoun != GlossaryPronoun.None,
                        onClick = { editingEntry = entry },
                        shape = MaterialTheme.shapes.medium,
                        colors = InputChipDefaults.inputChipColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                        ),
                        border = null,
                        label = { Text(labelText) },
                        trailingIcon = {
                            IconButton(
                                onClick = { store.removeTerm(albumId, entry.term) },
                                modifier = Modifier.size(18.dp),
                            ) {
                                Icon(
                                    XmIcons.Outlined.Close,
                                    contentDescription = stringResource(R.string.transcript_glossary_remove_term, entry.term),
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        },
                    )
                }
            }
            Text(
                stringResource(R.string.transcript_glossary_strict_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    val selectedEntry = editingEntry
    if (selectedEntry != null) {
        GlossaryTermOptionsDialog(
            entry = selectedEntry,
            onDismiss = { editingEntry = null },
            onDelete = {
                store.removeTerm(albumId, selectedEntry.term)
                editingEntry = null
            },
            onSave = { strict, pronoun ->
                store.updateEntry(albumId, albumTitle, selectedEntry.term, strict, pronoun)
                editingEntry = null
            },
        )
    }
}

@Composable
private fun GlossaryTermOptionsDialog(
    entry: GlossaryEntry,
    onDismiss: () -> Unit,
    onDelete: () -> Unit,
    onSave: (strict: Boolean, pronoun: GlossaryPronoun) -> Unit,
) {
    var pronoun by remember(entry) { mutableStateOf(entry.pronoun) }
    var strict by remember(entry) { mutableStateOf(entry.strict) }
    val isTwoChar = entry.term.length == 2

    XmAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(entry.term) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    stringResource(R.string.transcript_glossary_pronoun_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                SheetPresets(
                    options = GlossaryPronoun.entries,
                    selected = pronoun,
                    label = { option -> stringResource(pronounOptionString(option)) },
                    onSelect = { pronoun = it },
                )
                Text(
                    stringResource(R.string.transcript_glossary_pronoun_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (isTwoChar) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable { strict = !strict }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                stringResource(R.string.transcript_glossary_strict_toggle),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            Text(
                                stringResource(R.string.transcript_glossary_strict_toggle_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(checked = strict, onCheckedChange = { strict = it })
                    }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDelete) {
                Text(stringResource(R.string.downloads_delete))
            }
        },
        confirmButton = {
            Button(onClick = { onSave(if (isTwoChar) strict else false, pronoun) }) {
                Text(stringResource(R.string.transcript_glossary_save))
            }
        },
    )
}

@Composable
private fun pronounShortLabel(pronoun: GlossaryPronoun): String? = when (pronoun) {
    GlossaryPronoun.None -> null
    GlossaryPronoun.He -> stringResource(R.string.transcript_glossary_pronoun_he)
    GlossaryPronoun.She -> stringResource(R.string.transcript_glossary_pronoun_she)
    GlossaryPronoun.It -> stringResource(R.string.transcript_glossary_pronoun_it)
}

private fun pronounOptionString(pronoun: GlossaryPronoun): Int = when (pronoun) {
    GlossaryPronoun.None -> R.string.transcript_glossary_pronoun_none
    GlossaryPronoun.He -> R.string.transcript_glossary_pronoun_he
    GlossaryPronoun.She -> R.string.transcript_glossary_pronoun_she
    GlossaryPronoun.It -> R.string.transcript_glossary_pronoun_it
}

@Composable
internal fun SpeechPackStatusRow(
    modelState: ModelDownloadState,
    packSizeLabel: String,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
    onDelete: () -> Unit,
) {
    val context = LocalContext.current
    Column(Modifier.fillMaxWidth()) {
        when (modelState) {
            ModelDownloadState.NotInstalled -> SettingsRow(
                title = stringResource(R.string.settings_speech_pack),
                icon = XmIcons.Outlined.Download,
                supporting = stringResource(R.string.settings_speech_pack_not_installed, packSizeLabel),
                onClick = onDownload,
            )
            is ModelDownloadState.Downloading -> {
                val pct = (modelState.progress * 100f).toInt().coerceIn(0, 100)
                SettingsRow(
                    title = stringResource(R.string.settings_speech_pack),
                    icon = XmIcons.Outlined.Downloading,
                    supporting = stringResource(
                        R.string.transcript_speech_downloading,
                        Formatter.formatShortFileSize(context, modelState.downloadedBytes),
                        Formatter.formatShortFileSize(context, modelState.totalBytes),
                    ),
                    trailing = {
                        TextButton(onClick = onCancel) {
                            Text(stringResource(R.string.action_cancel))
                        }
                    },
                    onClick = onCancel,
                )
                LinearProgressIndicator(
                    progress = { modelState.progress },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    stringResource(R.string.settings_speech_pack_downloading, pct),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 8.dp),
                )
            }
            is ModelDownloadState.Ready -> SettingsRow(
                title = stringResource(R.string.settings_speech_pack),
                icon = XmIcons.Outlined.DownloadDone,
                supporting = stringResource(
                    R.string.settings_speech_pack_ready,
                    Formatter.formatShortFileSize(context, modelState.sizeBytes),
                ),
                trailing = {
                    TextButton(onClick = onDelete) {
                        Text(stringResource(R.string.settings_speech_pack_delete))
                    }
                },
            )
            is ModelDownloadState.Failed -> SettingsRow(
                title = stringResource(R.string.settings_speech_pack),
                icon = XmIcons.Outlined.ErrorOutline,
                supporting = stringResource(modelErrorString(modelState.error)),
                onClick = onDownload,
            )
        }
    }
}

internal fun modelErrorString(error: ModelError): Int = when (error) {
    ModelError.Network -> R.string.transcript_speech_download_failed_network
    ModelError.Storage -> R.string.transcript_speech_download_failed_storage
    ModelError.Checksum -> R.string.transcript_speech_download_failed_checksum
    ModelError.Unknown -> R.string.transcript_speech_download_failed_unknown
}
