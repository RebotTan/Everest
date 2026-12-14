@file:OptIn(ExperimentalMaterial3Api::class)

package io.github.marckuku.listentime.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.marckuku.listentime.R
import io.github.marckuku.listentime.book.BookReadAloudController
import io.github.marckuku.listentime.book.ReadAloudPhase
import io.github.marckuku.listentime.book.ReadAloudSleepMode
import io.github.marckuku.listentime.book.ReadAloudState
import io.github.marckuku.listentime.core.book.BookManager
import io.github.marckuku.listentime.core.book.model.TtsEngineType
import io.github.marckuku.listentime.ui.components.SheetPillAction
import io.github.marckuku.listentime.ui.icons.XmIcons
import java.util.Locale
import kotlin.math.roundToInt

private enum class SleepOption { Off, Min15, Min30, Min60, Chapter }

/**
 * Unobtrusive corner capsule shown inside the reader while read-aloud is active for this book.
 * Tapping the play/pause button toggles immediately; tapping the pill body opens [BookReadAloudSheet].
 */
@Composable
internal fun ReaderReadAloudPill(
    state: ReadAloudState,
    palette: ReaderPalette,
    onTogglePlayPause: () -> Unit,
    onOpenControls: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = MaterialTheme.colorScheme.primary
    Surface(
        shape = CircleShape,
        color = palette.chromeBackground.copy(alpha = 0.94f),
        shadowElevation = 4.dp,
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier
                .clickable(onClick = onOpenControls)
                .padding(start = 6.dp, end = 12.dp, top = 5.dp, bottom = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.14f))
                    .clickable(onClick = onTogglePlayPause),
                contentAlignment = Alignment.Center,
            ) {
                if (state.phase == ReadAloudPhase.Loading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = accent,
                    )
                } else {
                    Icon(
                        imageVector = if (state.isSpeaking) XmIcons.Filled.Pause else XmIcons.Filled.PlayArrow,
                        contentDescription = stringResource(
                            if (state.isSpeaking) R.string.book_tts_pause else R.string.book_tts_resume,
                        ),
                        tint = accent,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            val label = when {
                state.phase == ReadAloudPhase.Error -> stringResource(R.string.book_tts_error)
                state.sleepMode == ReadAloudSleepMode.Minutes && state.sleepRemainingMs > 0L -> {
                    val mins = ((state.sleepRemainingMs + 59_999L) / 60_000L).toInt().coerceAtLeast(1)
                    stringResource(R.string.book_tts_sleep_minutes, mins)
                }
                state.phase == ReadAloudPhase.Paused -> stringResource(R.string.book_tts_paused)
                else -> stringResource(R.string.book_tts_title)
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (state.phase == ReadAloudPhase.Error) MaterialTheme.colorScheme.error else palette.text,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Material 3 read-aloud control drawer matching [BookReaderSettingsSheet]'s layered card design.
 */
@Composable
internal fun BookReadAloudSheet(
    bookManager: BookManager,
    readAloud: BookReadAloudController,
    onOpenEngineManager: () -> Unit,
    onDismiss: () -> Unit,
) {
    val state by readAloud.state.collectAsStateWithLifecycle()
    val settings by bookManager.readerSettings.collectAsStateWithLifecycle()
    val httpSources by bookManager.httpTtsSources.collectAsStateWithLifecycle()
    val colors = MaterialTheme.colorScheme

    val activeHttpSource = httpSources.firstOrNull { it.id == settings.ttsHttpSourceId } ?: httpSources.firstOrNull()
    val effectiveEngineType = if (settings.ttsEngineType == TtsEngineType.Http && activeHttpSource != null) {
        TtsEngineType.Http
    } else {
        TtsEngineType.System
    }

    BookPanelSheet(
        onDismiss = onDismiss,
        scrollable = true,
    ) {
        BookCompactHeader(
            title = stringResource(R.string.book_tts_title),
            supporting = state.chapterTitle.takeIf { it.isNotBlank() } ?: state.bookName.takeIf { it.isNotBlank() },
            action = {
                SheetPillAction(
                    label = stringResource(R.string.book_tts_stop),
                    onClick = {
                        readAloud.stop()
                        onDismiss()
                    },
                    containerColor = colors.errorContainer.copy(alpha = 0.72f),
                    contentColor = colors.error,
                )
            },
        )

        // Card 1: Playback transport + voice engine & management
        BookPanelCard(contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)) {
            if (state.phase == ReadAloudPhase.Error && !state.errorMessage.isNullOrBlank()) {
                Text(
                    text = state.errorMessage.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.error,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = readAloud::previousChapter) {
                    Icon(
                        XmIcons.Filled.SkipPrevious,
                        contentDescription = stringResource(R.string.book_reader_prev_chapter),
                        tint = colors.onSurface,
                    )
                }
                IconButton(onClick = readAloud::previousParagraph) {
                    Icon(
                        XmIcons.Filled.KeyboardArrowUp,
                        contentDescription = stringResource(R.string.book_tts_prev_para),
                        tint = colors.onSurface,
                    )
                }
                FilledIconButton(
                    onClick = readAloud::togglePlayPause,
                    modifier = Modifier.size(50.dp),
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = colors.primary,
                        contentColor = colors.onPrimary,
                    ),
                ) {
                    if (state.phase == ReadAloudPhase.Loading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(22.dp),
                            strokeWidth = 2.4.dp,
                            color = colors.onPrimary,
                        )
                    } else {
                        Icon(
                            imageVector = if (state.isSpeaking) XmIcons.Filled.Pause else XmIcons.Filled.PlayArrow,
                            contentDescription = stringResource(
                                if (state.isSpeaking) R.string.book_tts_pause else R.string.book_tts_resume,
                            ),
                            modifier = Modifier.size(26.dp),
                        )
                    }
                }
                IconButton(onClick = readAloud::nextParagraph) {
                    Icon(
                        XmIcons.Filled.KeyboardArrowDown,
                        contentDescription = stringResource(R.string.book_tts_next_para),
                        tint = colors.onSurface,
                    )
                }
                IconButton(onClick = readAloud::nextChapter) {
                    Icon(
                        XmIcons.Filled.SkipNext,
                        contentDescription = stringResource(R.string.book_reader_next_chapter),
                        tint = colors.onSurface,
                    )
                }
            }

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 10.dp),
                thickness = 0.5.dp,
                color = colors.outlineVariant.copy(alpha = 0.35f),
            )

            BookChoiceTiles(
                options = listOf(TtsEngineType.System, TtsEngineType.Http),
                selected = effectiveEngineType,
                label = {
                    when (it) {
                        TtsEngineType.System -> stringResource(R.string.book_tts_engine_system)
                        TtsEngineType.Http -> stringResource(R.string.book_tts_engine_http)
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
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onOpenEngineManager)
                    .heightIn(min = 42.dp)
                    .padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.book_tts_manage_engines),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = currentVoiceLabel,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Icon(
                    XmIcons.Outlined.ChevronRight,
                    contentDescription = null,
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        }

        // Card 2: Speech rate & pitch
        BookPanelCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.book_tts_speed),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    text = String.format(Locale.US, "%.1f×", settings.ttsSpeechRate),
                    style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                    color = colors.primary,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            ReaderSlider(
                label = stringResource(R.string.book_tts_speed),
                value = settings.ttsSpeechRate.coerceIn(0.5f, 3.0f),
                onValueChange = { raw ->
                    val snapped = (raw * 10f).roundToInt() / 10f
                    bookManager.updateReaderSettings { it.copy(ttsSpeechRate = snapped) }
                },
                onValueChangeFinished = { readAloud.applySettingsChanged(requeueAudio = true) },
                valueRange = 0.5f..3.0f,
            )
            val quickRates = listOf(0.8f, 1.0f, 1.2f, 1.5f, 2.0f)
            BookChoiceTiles(
                options = quickRates,
                selected = quickRates.firstOrNull { kotlin.math.abs(it - settings.ttsSpeechRate) < 0.05f } ?: -1f,
                label = { String.format(Locale.US, "%.1f×", it) },
                onSelect = { rate ->
                    bookManager.updateReaderSettings { it.copy(ttsSpeechRate = rate) }
                    readAloud.applySettingsChanged(requeueAudio = true)
                },
            )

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

        // Card 3: Sleep timer & reader sync switches
        BookPanelCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.book_tts_sleep_timer),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium,
                )
                if (state.sleepMode == ReadAloudSleepMode.Minutes && state.sleepRemainingMs > 0L) {
                    val totalSec = (state.sleepRemainingMs / 1000L).toInt().coerceAtLeast(0)
                    Text(
                        text = String.format(Locale.US, "%02d:%02d", totalSec / 60, totalSec % 60),
                        style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                        color = colors.primary,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            val activeSleep = when (state.sleepMode) {
                ReadAloudSleepMode.Off -> SleepOption.Off
                ReadAloudSleepMode.EndOfChapter -> SleepOption.Chapter
                ReadAloudSleepMode.Minutes -> {
                    val mins = ((state.sleepRemainingMs + 59_999L) / 60_000L).toInt()
                    when {
                        mins <= 15 -> SleepOption.Min15
                        mins <= 30 -> SleepOption.Min30
                        else -> SleepOption.Min60
                    }
                }
            }
            BookChoiceTiles(
                options = SleepOption.entries,
                selected = activeSleep,
                label = {
                    when (it) {
                        SleepOption.Off -> stringResource(R.string.book_tts_sleep_off)
                        SleepOption.Min15 -> stringResource(R.string.book_tts_sleep_minutes, 15)
                        SleepOption.Min30 -> stringResource(R.string.book_tts_sleep_minutes, 30)
                        SleepOption.Min60 -> stringResource(R.string.book_tts_sleep_minutes, 60)
                        SleepOption.Chapter -> stringResource(R.string.book_tts_sleep_chapter)
                    }
                },
                onSelect = { opt ->
                    when (opt) {
                        SleepOption.Off -> readAloud.setSleepTimer(ReadAloudSleepMode.Off)
                        SleepOption.Min15 -> readAloud.setSleepTimer(ReadAloudSleepMode.Minutes, 15)
                        SleepOption.Min30 -> readAloud.setSleepTimer(ReadAloudSleepMode.Minutes, 30)
                        SleepOption.Min60 -> readAloud.setSleepTimer(ReadAloudSleepMode.Minutes, 60)
                        SleepOption.Chapter -> readAloud.setSleepTimer(ReadAloudSleepMode.EndOfChapter)
                    }
                },
            )
            HorizontalDivider(
                modifier = Modifier.padding(top = 10.dp, bottom = 6.dp),
                thickness = 0.5.dp,
                color = colors.outlineVariant.copy(alpha = 0.35f),
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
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
