package io.github.marckuku.listentime.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.marckuku.listentime.R
import io.github.marckuku.listentime.book.BookReadAloudController
import io.github.marckuku.listentime.core.book.BookManager
import io.github.marckuku.listentime.core.book.model.TtsEngineType
import io.github.marckuku.listentime.ui.components.FloatingSheet
import io.github.marckuku.listentime.ui.components.FloatingSheetHeader
import io.github.marckuku.listentime.ui.components.XmSwitch
import io.github.marckuku.listentime.ui.components.quietClickable
import io.github.marckuku.listentime.ui.components.quietToggleable
import io.github.marckuku.listentime.ui.icons.XmIcons
import java.util.Locale
import kotlin.math.roundToInt

internal enum class NarrationTool { Contents, Manager, Speed, Timer, Reading, Purify }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NarrationToolSheet(
    bookManager: BookManager,
    readAloud: BookReadAloudController,
    onOpenEngineManager: () -> Unit,
    onPurify: () -> Unit,
    onDismiss: () -> Unit,
) {
    val settings by bookManager.readerSettings.collectAsStateWithLifecycle()
    val httpSources by bookManager.httpTtsSources.collectAsStateWithLifecycle()
    val purification by bookManager.replaceRules.state.collectAsStateWithLifecycle()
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
            title = stringResource(R.string.narration_options),
            onDismiss = dismiss,
        )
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
                        val resolvedHttpId = cur.ttsHttpSourceId
                            ?.takeIf { id -> httpSources.any { it.id == id } }
                            ?: httpSources.firstOrNull()?.id
                        cur.copy(
                            ttsEngineType = target,
                            ttsHttpSourceId = resolvedHttpId,
                        )
                    }
                    readAloud.applySettingsChanged(requeueAudio = true)
                }
            },
        )

        val currentVoiceTitle = if (effectiveEngineType == TtsEngineType.Http) {
            activeHttpSource?.name.orEmpty()
        } else {
            settings.ttsSystemVoiceName.ifBlank { stringResource(R.string.book_tts_system_default) }
        }
        val currentVoiceSubtitle = if (effectiveEngineType == TtsEngineType.Http) {
            stringResource(R.string.book_tts_current_http_summary, httpSources.size)
        } else {
            stringResource(R.string.book_tts_current_system_summary)
        }
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = colors.surfaceContainerHigh,
            modifier = Modifier
                .fillMaxWidth()
                .quietClickable(role = Role.Button, onClick = onOpenEngineManager),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(
                    imageVector = XmIcons.Outlined.RecordVoiceOver,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    tint = colors.primary,
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = currentVoiceTitle,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = currentVoiceSubtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Icon(
                    imageVector = XmIcons.Outlined.ChevronRight,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = colors.onSurfaceVariant,
                )
            }
        }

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

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .quietToggleable(settings.ttsFollowPage, role = Role.Switch) { checked ->
                    bookManager.updateReaderSettings { it.copy(ttsFollowPage = checked) }
                }
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.book_tts_follow_page),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            XmSwitch(
                checked = settings.ttsFollowPage,
                onCheckedChange = null,
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .quietToggleable(settings.ttsAutoNextChapter, role = Role.Switch) { checked ->
                    bookManager.updateReaderSettings { it.copy(ttsAutoNextChapter = checked) }
                }
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.book_tts_auto_next_chapter),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            XmSwitch(
                checked = settings.ttsAutoNextChapter,
                onCheckedChange = null,
            )
        }

        Spacer(Modifier.height(2.dp))
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = colors.surfaceContainerHigh,
            modifier = Modifier
                .fillMaxWidth()
                .quietClickable(role = Role.Button, onClick = onPurify),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(
                    imageVector = XmIcons.Outlined.AutoAwesome,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    tint = colors.primary,
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = stringResource(R.string.purify_title),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = stringResource(
                            R.string.purify_summary,
                            purification.rules.count { it.isEnabled },
                            purification.rules.size,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Icon(
                    imageVector = XmIcons.Outlined.ChevronRight,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = colors.onSurfaceVariant,
                )
            }
        }
    }
}
