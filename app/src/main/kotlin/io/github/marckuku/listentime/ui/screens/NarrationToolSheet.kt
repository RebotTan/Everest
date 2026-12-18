package io.github.marckuku.listentime.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.marckuku.listentime.R
import io.github.marckuku.listentime.book.BookReadAloudController
import io.github.marckuku.listentime.core.book.BookManager
import io.github.marckuku.listentime.core.book.model.TtsEngineType
import io.github.marckuku.listentime.ui.components.FloatingSheet
import io.github.marckuku.listentime.ui.components.FloatingSheetHeader
import io.github.marckuku.listentime.ui.components.SettingsTone
import io.github.marckuku.listentime.ui.components.SettingsToneBadge
import io.github.marckuku.listentime.ui.components.XmSwitch
import io.github.marckuku.listentime.ui.components.quietClickable
import io.github.marckuku.listentime.ui.components.quietToggleable
import io.github.marckuku.listentime.ui.components.sheetRaisedSurfaceColor
import io.github.marckuku.listentime.ui.components.splicedItemShape
import io.github.marckuku.listentime.ui.icons.XmIcons

internal enum class NarrationTool { Contents, Manager, Speed, Timer, Reading, Purify, Cast }

/**
 * Unified narration settings sheet shared by both the Playing and Text pages of [NarrationPlayer].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NarrationToolSheet(
    bookManager: BookManager,
    readAloud: BookReadAloudController,
    onVoices: () -> Unit,
    onPurify: () -> Unit,
    onCast: (() -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    val settings by bookManager.readerSettings.collectAsStateWithLifecycle()
    val httpTtsSources by bookManager.httpTtsSources.collectAsStateWithLifecycle()
    val purification by bookManager.replaceRules.state.collectAsStateWithLifecycle()
    val aiConfig = bookManager.aiSettings?.config?.collectAsStateWithLifecycle()?.value
    val aiConfigured = onCast != null && aiConfig?.isConfigured == true
    val pool by bookManager.multiRoleStore.voicePool.collectAsStateWithLifecycle()
    val cardBg = sheetRaisedSurfaceColor()

    val activeHttpTts = httpTtsSources.firstOrNull { it.id == settings.ttsHttpSourceId }
        ?: httpTtsSources.firstOrNull()
    val ttsSummary = if (settings.ttsEngineType == TtsEngineType.Http && activeHttpTts != null) {
        val spk = activeHttpTts.activeSpeaker()
        val displayName = if (spk != null) "${activeHttpTts.name} · ${spk.speakerName}" else activeHttpTts.name
        stringResource(R.string.book_tts_summary_http, displayName, settings.ttsSpeechRate)
    } else {
        stringResource(R.string.book_tts_summary_system, settings.ttsSpeechRate)
    }

    FloatingSheet(
        onDismiss = onDismiss,
        scrollable = true,
        verticalSpacing = 12.dp,
    ) { dismiss ->
        FloatingSheetHeader(
            title = stringResource(R.string.narration_options),
            onDismiss = dismiss,
        )

        val toggleCount = if (aiConfigured) 3 else 2
        Column(verticalArrangement = Arrangement.spacedBy(2.5.dp)) {
            NarrationSwitchRow(
                shape = splicedItemShape(0, toggleCount),
                cardBg = cardBg,
                icon = XmIcons.Outlined.MenuBook,
                tone = SettingsTone.Book,
                title = stringResource(R.string.book_tts_follow_page),
                checked = settings.ttsFollowPage,
                onCheckedChange = { checked ->
                    bookManager.updateReaderSettings { it.copy(ttsFollowPage = checked) }
                },
            )
            NarrationSwitchRow(
                shape = splicedItemShape(1, toggleCount),
                cardBg = cardBg,
                icon = XmIcons.Filled.SkipNext,
                tone = SettingsTone.Neutral,
                title = stringResource(R.string.book_tts_auto_next_chapter),
                checked = settings.ttsAutoNextChapter,
                onCheckedChange = { checked ->
                    bookManager.updateReaderSettings { it.copy(ttsAutoNextChapter = checked) }
                },
            )
            if (aiConfigured) {
                val multiRoleEnabled = aiConfig?.multiRoleEnabled == true
                NarrationSwitchRow(
                    shape = splicedItemShape(2, toggleCount),
                    cardBg = cardBg,
                    icon = XmIcons.Outlined.RecordVoiceOver,
                    tone = SettingsTone.Listen,
                    title = stringResource(R.string.ai_multi_role_title),
                    supporting = stringResource(R.string.ai_multi_role_hint),
                    checked = multiRoleEnabled,
                    onCheckedChange = { checked ->
                        bookManager.aiSettings?.update { it.copy(multiRoleEnabled = checked) }
                        readAloud.refreshMultiRoleBindings(requeue = true)
                    },
                )
            }
        }

        val entryCount = if (aiConfigured) 3 else 2
        var entryIdx = 0
        Column(verticalArrangement = Arrangement.spacedBy(2.5.dp)) {
            NarrationEntryRow(
                shape = splicedItemShape(entryIdx++, entryCount),
                cardBg = cardBg,
                icon = XmIcons.Outlined.Headphones,
                tone = SettingsTone.Listen,
                title = stringResource(R.string.book_tts_settings_title),
                supporting = ttsSummary,
                onClick = onVoices,
            )
            if (aiConfigured && onCast != null) {
                NarrationEntryRow(
                    shape = splicedItemShape(entryIdx++, entryCount),
                    cardBg = cardBg,
                    icon = XmIcons.Outlined.RecordVoiceOver,
                    tone = SettingsTone.Amber,
                    title = stringResource(R.string.ai_cast_title),
                    supporting = voicePoolSummaryText(pool),
                    onClick = onCast,
                )
            }
            NarrationEntryRow(
                shape = splicedItemShape(entryIdx, entryCount),
                cardBg = cardBg,
                icon = XmIcons.Outlined.AutoAwesome,
                tone = SettingsTone.Book,
                title = stringResource(R.string.purify_title),
                supporting = stringResource(
                    R.string.purify_summary,
                    purification.rules.count { it.isEnabled },
                    purification.rules.size,
                ),
                onClick = onPurify,
            )
        }
    }
}

@Composable
private fun NarrationSwitchRow(
    shape: Shape,
    cardBg: androidx.compose.ui.graphics.Color,
    icon: ImageVector,
    tone: SettingsTone,
    title: String,
    supporting: String? = null,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = shape,
        color = cardBg,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .quietToggleable(checked, role = Role.Switch, onValueChange = onCheckedChange)
                .heightIn(min = 56.dp)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SettingsToneBadge(icon = icon, tone = tone)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!supporting.isNullOrBlank()) {
                    Text(
                        text = supporting,
                        fontSize = 12.5.sp,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            XmSwitch(checked = checked, onCheckedChange = null)
        }
    }
}

@Composable
private fun NarrationEntryRow(
    shape: Shape,
    cardBg: androidx.compose.ui.graphics.Color,
    icon: ImageVector,
    tone: SettingsTone,
    title: String,
    supporting: String,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = shape,
        color = cardBg,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .quietClickable(role = Role.Button, onClick = onClick)
                .heightIn(min = 58.dp)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SettingsToneBadge(icon = icon, tone = tone)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = supporting,
                    fontSize = 12.5.sp,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(
                imageVector = XmIcons.Outlined.ChevronRight,
                contentDescription = null,
                tint = colors.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}
