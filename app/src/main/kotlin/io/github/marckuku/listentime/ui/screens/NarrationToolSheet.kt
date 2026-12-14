package io.github.marckuku.listentime.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.marckuku.listentime.R
import io.github.marckuku.listentime.book.BookReadAloudController
import io.github.marckuku.listentime.ui.components.FloatingSheet
import io.github.marckuku.listentime.ui.components.FloatingSheetHeader
import io.github.marckuku.listentime.core.book.BookManager
import io.github.marckuku.listentime.core.book.model.TtsEngineType
import io.github.marckuku.listentime.ui.icons.XmIcons
import java.util.Locale
import kotlin.math.roundToInt

internal enum class NarrationTool { Contents, Voice, Manager, Speed, Timer, Reading, More }

@Composable
internal fun NarrationMoreSheet(
    controller: BookReadAloudController,
    canSeek: Boolean,
    onTool: (NarrationTool) -> Unit,
    onDismiss: () -> Unit,
) {
    PlayerMoreSheet(onDismiss) { choose ->
        MoreRow(XmIcons.Outlined.Tune, R.string.narration_options, { choose { onTool(NarrationTool.Reading) } })
        MoreRow(XmIcons.Outlined.RecordVoiceOver, R.string.book_tts_manage_engines, { choose { onTool(NarrationTool.Manager) } })
        MoreRow(XmIcons.Filled.Replay, R.string.player_go_to_start, { choose(controller::restartChapter) },
            enabled = canSeek, chevron = false)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NarrationToolSheet(
    tool: NarrationTool,
    bookManager: BookManager,
    readAloud: BookReadAloudController,
    onOpenEngineManager: () -> Unit,
    onDismiss: () -> Unit,
) {
    val settings by bookManager.readerSettings.collectAsStateWithLifecycle()
    val httpSources by bookManager.httpTtsSources.collectAsStateWithLifecycle()
    val colors = MaterialTheme.colorScheme

    val activeHttpSource = httpSources.firstOrNull { it.id == settings.ttsHttpSourceId } ?: httpSources.firstOrNull()
    val effectiveEngineType = if (settings.ttsEngineType == TtsEngineType.Http && activeHttpSource != null) {
        TtsEngineType.Http
    } else {
        TtsEngineType.System
    }

    FloatingSheet(
        onDismiss = onDismiss,
        scrollable = true,
    ) { dismiss ->
        FloatingSheetHeader(
            title = stringResource(if (tool == NarrationTool.Voice) R.string.narration_voice else R.string.narration_options),
            onDismiss = dismiss,
        )
        if (tool == NarrationTool.Voice) {
            BookChoiceTiles(
                options = listOf(TtsEngineType.System, TtsEngineType.Http),
                selected = effectiveEngineType,
                label = {
                    when (it) {
                        TtsEngineType.System -> stringResource(R.string.book_tts_engine_system)
                        TtsEngineType.Http -> stringResource(R.string.narration_network_voice)
                    }
                },
                icon = {
                    when (it) {
                        TtsEngineType.System -> XmIcons.Outlined.Smartphone
                        TtsEngineType.Http -> XmIcons.Outlined.Language
                    }
                },
                onSelect = { target ->
                    if (target == TtsEngineType.Http && httpSources.isEmpty()) {
                        onOpenEngineManager()
                    } else {
                        bookManager.updateReaderSettings { cur ->
                            cur.copy(
                                ttsEngineType = target,
                                ttsHttpSourceId = cur.ttsHttpSourceId ?: httpSources.firstOrNull()?.id,
                            )
                        }
                        readAloud.applySettingsChanged(requeueAudio = true)
                    }
                },
            )

            val currentVoiceLabel = when (effectiveEngineType) {
                TtsEngineType.Http -> activeHttpSource?.name ?: stringResource(R.string.book_tts_http_empty)
                TtsEngineType.System -> settings.ttsSystemVoiceName.ifBlank {
                    settings.ttsSystemEnginePkg.ifBlank { stringResource(R.string.book_tts_system_default) }
                }
            }
            HorizontalDivider(
                modifier = Modifier.padding(top = 10.dp, bottom = 6.dp),
                thickness = 0.5.dp,
                color = colors.outlineVariant.copy(alpha = 0.35f),
            )
            MoreRow(XmIcons.Outlined.RecordVoiceOver, R.string.book_tts_manage_engines, onOpenEngineManager,
                supporting = currentVoiceLabel)

            if (effectiveEngineType == TtsEngineType.System) {
                HorizontalDivider(
                    modifier = Modifier.padding(vertical = 10.dp),
                    thickness = 0.5.dp,
                    color = colors.outlineVariant.copy(alpha = 0.35f),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.book_tts_pitch),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Medium,
                    )
                    Text(
                        text = String.format(Locale.US, "%.1f", settings.ttsPitch),
                        style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                        color = colors.primary,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                ReaderSlider(
                    label = stringResource(R.string.book_tts_pitch),
                    value = settings.ttsPitch.coerceIn(0.5f, 2.0f),
                    onValueChange = { raw ->
                        val snapped = (raw * 10f).roundToInt() / 10f
                        bookManager.updateReaderSettings { it.copy(ttsPitch = snapped) }
                    },
                    onValueChangeFinished = { readAloud.applySettingsChanged(requeueAudio = true) },
                    valueRange = 0.5f..2.0f,
                )
            }
        }

        if (tool == NarrationTool.Reading) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .heightIn(min = 48.dp)
                    .clickable(role = Role.Switch) {
                        bookManager.updateReaderSettings { it.copy(ttsFollowPage = !it.ttsFollowPage) }
                    }
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.book_tts_follow_page),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f),
                )
                Switch(
                    checked = settings.ttsFollowPage,
                    onCheckedChange = { checked ->
                        bookManager.updateReaderSettings { it.copy(ttsFollowPage = checked) }
                    },
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .heightIn(min = 48.dp)
                    .clickable(role = Role.Switch) {
                        bookManager.updateReaderSettings { it.copy(ttsAutoNextChapter = !it.ttsAutoNextChapter) }
                    }
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.book_tts_auto_next_chapter),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f),
                )
                Switch(
                    checked = settings.ttsAutoNextChapter,
                    onCheckedChange = { checked ->
                        bookManager.updateReaderSettings { it.copy(ttsAutoNextChapter = checked) }
                    },
                )
            }
        }
    }
}
