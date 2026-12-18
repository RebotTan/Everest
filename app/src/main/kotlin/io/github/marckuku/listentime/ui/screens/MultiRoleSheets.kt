@file:OptIn(ExperimentalMaterial3Api::class)

package io.github.marckuku.listentime.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.marckuku.listentime.R
import io.github.marckuku.listentime.book.BookReadAloudController
import io.github.marckuku.listentime.book.SystemTtsVoiceInfo
import io.github.marckuku.listentime.core.book.BookManager
import io.github.marckuku.listentime.core.book.model.HttpTtsSource
import io.github.marckuku.listentime.core.book.model.TtsEngineType
import io.github.marckuku.listentime.core.book.narration.BookCharacter
import io.github.marckuku.listentime.core.book.narration.ExtraVoiceMode
import io.github.marckuku.listentime.core.book.narration.RoleGender
import io.github.marckuku.listentime.core.book.narration.RoleTier
import io.github.marckuku.listentime.core.book.narration.VoicePoolConfig
import io.github.marckuku.listentime.core.book.narration.VoiceRef
import io.github.marckuku.listentime.ui.components.FloatingSheet
import io.github.marckuku.listentime.ui.components.FloatingSheetHeader
import io.github.marckuku.listentime.ui.components.LocalAppSnackbar
import io.github.marckuku.listentime.ui.components.SettingsPillButton
import io.github.marckuku.listentime.ui.components.SettingsRadioDot
import io.github.marckuku.listentime.ui.components.SettingsTone
import io.github.marckuku.listentime.ui.components.SettingsToneBadge
import io.github.marckuku.listentime.ui.components.SheetPresets
import io.github.marckuku.listentime.ui.components.XmSwitch
import io.github.marckuku.listentime.ui.components.XmTextField
import io.github.marckuku.listentime.ui.components.quietClickable
import io.github.marckuku.listentime.ui.components.quietToggleable
import io.github.marckuku.listentime.ui.components.sheetRaisedSurfaceColor
import io.github.marckuku.listentime.ui.components.splicedItemShape
import io.github.marckuku.listentime.ui.icons.XmIcons
import kotlinx.coroutines.launch

@Composable
internal fun voicePoolSummaryText(pool: VoicePoolConfig): String {
    val count = pool.configuredCount
    val mode = stringResource(
        if (pool.extraVoiceMode == ExtraVoiceMode.Unified) R.string.ai_voice_extra_unified_short
        else R.string.ai_voice_extra_split_short,
    )
    return if (count == 0) {
        stringResource(R.string.ai_voice_pool_empty_summary, mode)
    } else {
        stringResource(R.string.ai_voice_pool_summary, count, mode)
    }
}

private enum class PoolSlot { Narrator, MaleMain, FemaleMain, MaleExtra, FemaleExtra, UnifiedExtra }

/**
 * Per-book character cast sheet opened from [NarrationPlayer] (正文 top-right action or options).
 * Lets the listener toggle multi-role mode, switch any character between Main and Extra (龙套),
 * or pin a specific voice to a character.
 */
@Composable
internal fun BookCastSheet(
    bookManager: BookManager,
    readAloud: BookReadAloudController,
    onOpenVoicePool: () -> Unit,
    onDismiss: () -> Unit,
) {
    val bookKey = readAloud.currentBookKey
    val bookName = readAloud.currentBook?.name.orEmpty()
    val aiConfig = bookManager.aiSettings?.config?.collectAsStateWithLifecycle()?.value
    val multiRoleEnabled = aiConfig?.multiRoleEnabled == true
    val casts by bookManager.multiRoleStore.casts.collectAsStateWithLifecycle()
    val pool by bookManager.multiRoleStore.voicePool.collectAsStateWithLifecycle()
    val cast = casts[bookKey]
    val characters = cast?.characters.orEmpty()
    val mains = remember(characters) { characters.filter { it.tier == RoleTier.Main } }
    val extras = remember(characters) { characters.filter { it.tier == RoleTier.Extra } }
    val cardBg = sheetRaisedSurfaceColor()
    val colors = MaterialTheme.colorScheme

    var pickingVoiceFor by remember { mutableStateOf<BookCharacter?>(null) }
    val targetChar = pickingVoiceFor
    if (targetChar != null) {
        VoicePickerSheet(
            title = targetChar.name,
            bookManager = bookManager,
            readAloud = readAloud,
            multiSelect = false,
            selectedKeys = listOfNotNull(targetChar.pinnedVoice?.storageKey).toSet(),
            allowClear = targetChar.pinnedVoice != null,
            onConfirm = { picked ->
                bookManager.multiRoleStore.pinCharacterVoice(bookKey, bookName, targetChar.name, picked.firstOrNull())
                readAloud.refreshMultiRoleBindings(requeue = true)
                pickingVoiceFor = null
            },
            onDismiss = { pickingVoiceFor = null },
        )
        return
    }

    FloatingSheet(
        onDismiss = onDismiss,
        scrollable = true,
        verticalSpacing = 12.dp,
    ) { dismiss ->
        FloatingSheetHeader(
            title = stringResource(R.string.ai_cast_title),
            onDismiss = dismiss,
            action = {
                SettingsPillButton(
                    label = stringResource(R.string.ai_voice_pool_short),
                    onClick = onOpenVoicePool,
                )
            },
        )

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = splicedItemShape(0, 1),
            color = cardBg,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .quietToggleable(value = multiRoleEnabled, role = Role.Switch) { checked ->
                        bookManager.aiSettings?.update { it.copy(multiRoleEnabled = checked) }
                        readAloud.refreshMultiRoleBindings(requeue = true)
                    }
                    .heightIn(min = 58.dp)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                SettingsToneBadge(icon = XmIcons.Outlined.RecordVoiceOver, tone = SettingsTone.Listen)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = stringResource(R.string.ai_multi_role_title),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        color = colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = stringResource(R.string.ai_multi_role_hint),
                        fontSize = 12.5.sp,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                XmSwitch(checked = multiRoleEnabled, onCheckedChange = null)
            }
        }

        if (characters.isEmpty()) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = cardBg,
            ) {
                Text(
                    text = stringResource(R.string.ai_cast_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp),
                )
            }
        } else {
            if (mains.isNotEmpty()) {
                Text(
                    text = stringResource(R.string.ai_cast_main_section, mains.size),
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(start = 6.dp),
                )
                Column(verticalArrangement = Arrangement.spacedBy(2.5.dp)) {
                    mains.forEachIndexed { idx, c ->
                        val resolved = bookManager.multiRoleStore.resolveVoiceForSegment(
                            kind = io.github.marckuku.listentime.core.book.narration.SegmentKind.Dialogue,
                            speakerName = c.name,
                            bookKey = bookKey,
                            pool = pool,
                        )
                        val voiceLabel = resolved?.label?.ifBlank { stringResource(R.string.ai_voice_follow_default) }
                            ?: stringResource(R.string.ai_voice_follow_default)
                        val sub = if (c.lockedByUser) {
                            stringResource(R.string.ai_cast_voice_locked, voiceLabel)
                        } else {
                            voiceLabel
                        }
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = splicedItemShape(idx, mains.size),
                            color = cardBg,
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .quietClickable { pickingVoiceFor = c }
                                    .heightIn(min = 58.dp)
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                SettingsToneBadge(
                                    icon = XmIcons.Outlined.Person,
                                    tone = if (c.gender == RoleGender.Female) SettingsTone.Amber else SettingsTone.Listen,
                                )
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = c.name,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = colors.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = sub,
                                        fontSize = 12.5.sp,
                                        color = colors.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                SettingsPillButton(
                                    label = stringResource(R.string.ai_cast_mark_extra),
                                    neutral = true,
                                    onClick = {
                                        bookManager.multiRoleStore.setCharacterTier(bookKey, bookName, c.name, RoleTier.Extra)
                                        readAloud.refreshMultiRoleBindings(requeue = true)
                                    },
                                )
                            }
                        }
                    }
                }
            }

            if (extras.isNotEmpty()) {
                val extraHeaderSuffix = stringResource(
                    if (pool.extraVoiceMode == ExtraVoiceMode.Unified) R.string.ai_voice_extra_unified_short
                    else R.string.ai_voice_extra_split_short,
                )
                Text(
                    text = stringResource(R.string.ai_cast_extra_section, extras.size, extraHeaderSuffix),
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(start = 6.dp),
                )
                Column(verticalArrangement = Arrangement.spacedBy(2.5.dp)) {
                    extras.forEachIndexed { idx, c ->
                        val resolved = bookManager.multiRoleStore.resolveExtraVoice(c.gender, pool)
                        val voiceLabel = resolved?.label?.ifBlank { stringResource(R.string.ai_voice_follow_default) }
                            ?: stringResource(R.string.ai_voice_follow_default)
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = splicedItemShape(idx, extras.size),
                            color = cardBg,
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 58.dp)
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                SettingsToneBadge(icon = XmIcons.Outlined.Person, tone = SettingsTone.Neutral)
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = c.name,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = colors.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = voiceLabel,
                                        fontSize = 12.5.sp,
                                        color = colors.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                SettingsPillButton(
                                    label = stringResource(R.string.ai_cast_mark_main),
                                    onClick = {
                                        bookManager.multiRoleStore.setCharacterTier(bookKey, bookName, c.name, RoleTier.Main)
                                        readAloud.refreshMultiRoleBindings(requeue = true)
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Global voice pool configuration sheet: narrator, male/female main voice pools, and extra voice strategy
 * (Split by Male/Female by default, or Unified single extra voice).
 */
@Composable
internal fun VoicePoolSheet(
    bookManager: BookManager,
    readAloud: BookReadAloudController,
    onBack: (() -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    val pool by bookManager.multiRoleStore.voicePool.collectAsStateWithLifecycle()
    val cardBg = sheetRaisedSurfaceColor()
    val colors = MaterialTheme.colorScheme
    var editingSlot by remember { mutableStateOf<PoolSlot?>(null) }

    val slot = editingSlot
    if (slot != null) {
        val (titleRes, multi, keys, allowClear) = when (slot) {
            PoolSlot.Narrator -> Quad(R.string.ai_voice_slot_narrator, false, listOfNotNull(pool.narrator?.storageKey).toSet(), pool.narrator != null)
            PoolSlot.MaleMain -> Quad(R.string.ai_voice_slot_male_main, true, pool.maleMainVoices.map { it.storageKey }.toSet(), pool.maleMainVoices.isNotEmpty())
            PoolSlot.FemaleMain -> Quad(R.string.ai_voice_slot_female_main, true, pool.femaleMainVoices.map { it.storageKey }.toSet(), pool.femaleMainVoices.isNotEmpty())
            PoolSlot.MaleExtra -> Quad(R.string.ai_voice_slot_male_extra, false, listOfNotNull(pool.maleExtraVoice?.storageKey).toSet(), pool.maleExtraVoice != null)
            PoolSlot.FemaleExtra -> Quad(R.string.ai_voice_slot_female_extra, false, listOfNotNull(pool.femaleExtraVoice?.storageKey).toSet(), pool.femaleExtraVoice != null)
            PoolSlot.UnifiedExtra -> Quad(R.string.ai_voice_slot_unified_extra, false, listOfNotNull(pool.unifiedExtraVoice?.storageKey).toSet(), pool.unifiedExtraVoice != null)
        }
        VoicePickerSheet(
            title = stringResource(titleRes),
            bookManager = bookManager,
            readAloud = readAloud,
            multiSelect = multi,
            selectedKeys = keys,
            allowClear = allowClear,
            onConfirm = { picked ->
                bookManager.multiRoleStore.updateVoicePool { cur ->
                    when (slot) {
                        PoolSlot.Narrator -> cur.copy(narrator = picked.firstOrNull())
                        PoolSlot.MaleMain -> cur.copy(maleMainVoices = picked)
                        PoolSlot.FemaleMain -> cur.copy(femaleMainVoices = picked)
                        PoolSlot.MaleExtra -> cur.copy(maleExtraVoice = picked.firstOrNull())
                        PoolSlot.FemaleExtra -> cur.copy(femaleExtraVoice = picked.firstOrNull())
                        PoolSlot.UnifiedExtra -> cur.copy(unifiedExtraVoice = picked.firstOrNull())
                    }
                }
                readAloud.refreshMultiRoleBindings(requeue = true)
                editingSlot = null
            },
            onDismiss = { editingSlot = null },
        )
        return
    }

    FloatingSheet(
        onDismiss = onDismiss,
        scrollable = true,
        verticalSpacing = 12.dp,
    ) { dismiss ->
        FloatingSheetHeader(
            title = stringResource(R.string.ai_voice_pool_title),
            onDismiss = onBack ?: dismiss,
        )

        Column(verticalArrangement = Arrangement.spacedBy(2.5.dp)) {
            VoiceSlotRow(
                shape = splicedItemShape(0, 3),
                cardBg = cardBg,
                icon = XmIcons.Outlined.GraphicEq,
                tone = SettingsTone.Listen,
                title = stringResource(R.string.ai_voice_slot_narrator),
                supporting = pool.narrator?.label?.ifBlank { stringResource(R.string.ai_voice_follow_default) }
                    ?: stringResource(R.string.ai_voice_follow_default),
                onClick = { editingSlot = PoolSlot.Narrator },
            )
            VoiceSlotRow(
                shape = splicedItemShape(1, 3),
                cardBg = cardBg,
                icon = XmIcons.Outlined.Person,
                tone = SettingsTone.Book,
                title = stringResource(R.string.ai_voice_slot_male_main),
                supporting = if (pool.maleMainVoices.isEmpty()) stringResource(R.string.ai_field_unset)
                else pool.maleMainVoices.joinToString(" · ") { it.label },
                onClick = { editingSlot = PoolSlot.MaleMain },
            )
            VoiceSlotRow(
                shape = splicedItemShape(2, 3),
                cardBg = cardBg,
                icon = XmIcons.Outlined.Person,
                tone = SettingsTone.Amber,
                title = stringResource(R.string.ai_voice_slot_female_main),
                supporting = if (pool.femaleMainVoices.isEmpty()) stringResource(R.string.ai_field_unset)
                else pool.femaleMainVoices.joinToString(" · ") { it.label },
                onClick = { editingSlot = PoolSlot.FemaleMain },
            )
        }

        Text(
            text = stringResource(R.string.ai_voice_extra_section),
            fontSize = 12.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = colors.onSurfaceVariant,
            modifier = Modifier.padding(start = 6.dp, top = 4.dp),
        )

        SheetPresets(
            options = listOf(ExtraVoiceMode.SplitByGender, ExtraVoiceMode.Unified),
            selected = pool.extraVoiceMode,
            label = { mode ->
                stringResource(
                    if (mode == ExtraVoiceMode.SplitByGender) R.string.ai_voice_extra_split
                    else R.string.ai_voice_extra_unified,
                )
            },
            onSelect = { mode ->
                bookManager.multiRoleStore.updateVoicePool { it.copy(extraVoiceMode = mode) }
                readAloud.refreshMultiRoleBindings(requeue = true)
            },
        )

        Column(verticalArrangement = Arrangement.spacedBy(2.5.dp)) {
            if (pool.extraVoiceMode == ExtraVoiceMode.Unified) {
                VoiceSlotRow(
                    shape = splicedItemShape(0, 1),
                    cardBg = cardBg,
                    icon = XmIcons.Outlined.RecordVoiceOver,
                    tone = SettingsTone.Neutral,
                    title = stringResource(R.string.ai_voice_slot_unified_extra),
                    supporting = pool.unifiedExtraVoice?.label?.ifBlank { stringResource(R.string.ai_voice_follow_default) }
                        ?: stringResource(R.string.ai_voice_follow_default),
                    onClick = { editingSlot = PoolSlot.UnifiedExtra },
                )
            } else {
                VoiceSlotRow(
                    shape = splicedItemShape(0, 2),
                    cardBg = cardBg,
                    icon = XmIcons.Outlined.Person,
                    tone = SettingsTone.Neutral,
                    title = stringResource(R.string.ai_voice_slot_male_extra),
                    supporting = pool.maleExtraVoice?.label?.ifBlank { stringResource(R.string.ai_voice_follow_default) }
                        ?: stringResource(R.string.ai_voice_follow_default),
                    onClick = { editingSlot = PoolSlot.MaleExtra },
                )
                VoiceSlotRow(
                    shape = splicedItemShape(1, 2),
                    cardBg = cardBg,
                    icon = XmIcons.Outlined.Person,
                    tone = SettingsTone.Neutral,
                    title = stringResource(R.string.ai_voice_slot_female_extra),
                    supporting = pool.femaleExtraVoice?.label?.ifBlank { stringResource(R.string.ai_voice_follow_default) }
                        ?: stringResource(R.string.ai_voice_follow_default),
                    onClick = { editingSlot = PoolSlot.FemaleExtra },
                )
            }
        }
    }
}

/**
 * Reassigns the speaker of a single dialogue utterance tapped in [NarrationText].
 */
@Composable
internal fun ReassignSpeakerSheet(
    bookManager: BookManager,
    readAloud: BookReadAloudController,
    utteranceIndex: Int,
    currentSpeaker: String,
    onDismiss: () -> Unit,
) {
    val bookKey = readAloud.currentBookKey
    val casts by bookManager.multiRoleStore.casts.collectAsStateWithLifecycle()
    val pool by bookManager.multiRoleStore.voicePool.collectAsStateWithLifecycle()
    val characters = casts[bookKey]?.characters.orEmpty()
    val cardBg = sheetRaisedSurfaceColor()
    val colors = MaterialTheme.colorScheme
    var newName by remember { mutableStateOf("") }

    FloatingSheet(
        onDismiss = onDismiss,
        scrollable = true,
        verticalSpacing = 12.dp,
    ) { dismiss ->
        FloatingSheetHeader(
            title = stringResource(R.string.ai_cast_reassign_title),
            onDismiss = dismiss,
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            XmTextField(
                value = newName,
                onValueChange = { newName = it },
                modifier = Modifier.weight(1f),
                placeholder = stringResource(R.string.ai_cast_new_name_placeholder),
                maxLines = 1,
                imeAction = ImeAction.Done,
                onImeAction = {
                    val trimmed = newName.trim()
                    if (trimmed.isNotEmpty()) {
                        readAloud.reassignUtteranceSpeaker(utteranceIndex, trimmed)
                        dismiss()
                    }
                },
            )
            SettingsPillButton(
                label = stringResource(R.string.action_confirm),
                primary = true,
                enabled = newName.isNotBlank(),
                onClick = {
                    val trimmed = newName.trim()
                    if (trimmed.isNotEmpty()) {
                        readAloud.reassignUtteranceSpeaker(utteranceIndex, trimmed)
                        dismiss()
                    }
                },
            )
        }

        if (characters.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(2.5.dp)) {
                characters.forEachIndexed { idx, c ->
                    val selected = c.name == currentSpeaker
                    val resolved = bookManager.multiRoleStore.resolveVoiceForSegment(
                        kind = io.github.marckuku.listentime.core.book.narration.SegmentKind.Dialogue,
                        speakerName = c.name,
                        bookKey = bookKey,
                        pool = pool,
                    )
                    val voiceLabel = resolved?.label?.ifBlank { stringResource(R.string.ai_voice_follow_default) }
                        ?: stringResource(R.string.ai_voice_follow_default)
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = splicedItemShape(idx, characters.size),
                        color = cardBg,
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .quietClickable {
                                    readAloud.reassignUtteranceSpeaker(utteranceIndex, c.name)
                                    dismiss()
                                }
                                .heightIn(min = 56.dp)
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            SettingsToneBadge(
                                icon = XmIcons.Outlined.Person,
                                tone = when {
                                    c.tier == RoleTier.Extra -> SettingsTone.Neutral
                                    c.gender == RoleGender.Female -> SettingsTone.Amber
                                    else -> SettingsTone.Listen
                                },
                            )
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = if (c.tier == RoleTier.Extra) {
                                        stringResource(R.string.ai_cast_extra_chip, c.name)
                                    } else {
                                        c.name
                                    },
                                    fontSize = 15.sp,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                    color = if (selected) colors.primary else colors.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = voiceLabel,
                                    fontSize = 12.5.sp,
                                    color = colors.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (selected) {
                                Icon(
                                    imageVector = XmIcons.Outlined.Check,
                                    contentDescription = null,
                                    tint = colors.primary,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

@Composable
private fun VoiceSlotRow(
    shape: androidx.compose.ui.graphics.Shape,
    cardBg: androidx.compose.ui.graphics.Color,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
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
                .quietClickable(onClick = onClick)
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

/**
 * Unified picker listing all available HTTP TTS voices (expanding multi-speaker catalogs) and System TTS voices,
 * with live audition preview.
 */
@Composable
private fun VoicePickerSheet(
    title: String,
    bookManager: BookManager,
    readAloud: BookReadAloudController,
    multiSelect: Boolean,
    selectedKeys: Set<String>,
    allowClear: Boolean,
    onConfirm: (List<VoiceRef>) -> Unit,
    onDismiss: () -> Unit,
) {
    val httpSources by bookManager.httpTtsSources.collectAsStateWithLifecycle()
    val readerSettings by bookManager.readerSettings.collectAsStateWithLifecycle()
    val resources = LocalResources.current
    val snackbar = LocalAppSnackbar.current
    val scope = rememberCoroutineScope()
    val cardBg = sheetRaisedSurfaceColor()
    val colors = MaterialTheme.colorScheme

    var systemVoices by remember { mutableStateOf<List<SystemTtsVoiceInfo>>(emptyList()) }
    var query by remember { mutableStateOf("") }
    var chosen by remember(selectedKeys) { mutableStateOf(selectedKeys) }
    var testingKey by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(readerSettings.ttsSystemEnginePkg) {
        systemVoices = readAloud.querySystemVoices(readerSettings.ttsSystemEnginePkg)
    }
    DisposableEffect(Unit) {
        onDispose { readAloud.stopPreview() }
    }

    val allCandidates = remember(httpSources, systemVoices, readerSettings.ttsSystemEnginePkg) {
        buildList {
            for (src in httpSources) {
                if (src.hasSpeakers()) {
                    for (sp in src.speakers) {
                        add(
                            VoiceRef(
                                engineType = TtsEngineType.Http,
                                httpSourceId = src.id,
                                httpToneId = sp.toneID,
                                label = "${src.name} · ${sp.speakerName}",
                            ),
                        )
                    }
                } else {
                    add(
                        VoiceRef(
                            engineType = TtsEngineType.Http,
                            httpSourceId = src.id,
                            label = src.name,
                        ),
                    )
                }
            }
            for (sv in systemVoices) {
                add(
                    VoiceRef(
                        engineType = TtsEngineType.System,
                        systemEnginePkg = readerSettings.ttsSystemEnginePkg,
                        systemVoiceName = sv.name,
                        label = sv.displayName,
                    ),
                )
            }
        }
    }

    val visible = remember(allCandidates, query) {
        val q = query.trim()
        if (q.isEmpty()) allCandidates else allCandidates.filter { it.label.contains(q, ignoreCase = true) }
    }

    FloatingSheet(
        onDismiss = onDismiss,
        verticalSpacing = 10.dp,
    ) { dismiss ->
        FloatingSheetHeader(
            title = title,
            onDismiss = dismiss,
            action = {
                if (allowClear) {
                    SettingsPillButton(
                        label = stringResource(R.string.ai_voice_clear_slot),
                        neutral = true,
                        onClick = { onConfirm(emptyList()) },
                    )
                }
                if (multiSelect) {
                    SettingsPillButton(
                        label = stringResource(R.string.action_confirm),
                        primary = true,
                        onClick = {
                            val map = allCandidates.associateBy { it.storageKey }
                            onConfirm(chosen.mapNotNull { map[it] })
                        },
                    )
                }
            },
        )

        if (allCandidates.size >= 8) {
            XmTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = stringResource(R.string.book_tts_http_search),
                leadingIcon = XmIcons.Outlined.Search,
                maxLines = 1,
                imeAction = ImeAction.Search,
            )
        }

        if (visible.isEmpty()) {
            Text(
                text = stringResource(R.string.ai_voice_picker_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 16.dp),
            )
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 380.dp),
                verticalArrangement = Arrangement.spacedBy(2.5.dp),
            ) {
                itemsIndexed(visible, key = { _, item -> item.storageKey }) { idx, ref ->
                    val isSelected = ref.storageKey in chosen
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = splicedItemShape(idx, visible.size),
                        color = cardBg,
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .quietClickable {
                                    if (multiSelect) {
                                        chosen = if (isSelected) chosen - ref.storageKey else chosen + ref.storageKey
                                    } else {
                                        onConfirm(listOf(ref))
                                    }
                                }
                                .heightIn(min = 54.dp)
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = ref.label,
                                    fontSize = 14.5.sp,
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                    color = if (isSelected) colors.primary else colors.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = stringResource(
                                        if (ref.engineType == TtsEngineType.Http) R.string.narration_network_voice
                                        else R.string.book_tts_engine_system,
                                    ),
                                    fontSize = 12.sp,
                                    color = colors.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (testingKey == ref.storageKey) {
                                Box(Modifier.size(32.dp), contentAlignment = Alignment.Center) {
                                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                                }
                            } else {
                                SettingsPillButton(
                                    label = stringResource(R.string.book_tts_preview),
                                    neutral = true,
                                    enabled = testingKey == null,
                                    onClick = {
                                        scope.launch {
                                            testingKey = ref.storageKey
                                            val sample = resources.getString(R.string.book_tts_preview_sample)
                                            val res = if (ref.engineType == TtsEngineType.Http) {
                                                val src: HttpTtsSource? = ref.httpSourceId?.let { bookManager.httpTtsStore.get(it) }
                                                val sp = src?.speakers?.firstOrNull { it.toneID == ref.httpToneId }
                                                if (src != null) readAloud.previewHttpTts(src, sample, sp)
                                                else Result.failure(IllegalStateException("Missing TTS source"))
                                            } else {
                                                readAloud.previewSystemTts(sample, ref.systemEnginePkg, ref.systemVoiceName)
                                            }
                                            testingKey = null
                                            if (res.isFailure) {
                                                snackbar?.showSnackbar(resources.getString(R.string.book_tts_preview_failed))
                                            }
                                        }
                                    },
                                )
                            }
                            if (multiSelect) {
                                Checkbox(checked = isSelected, onCheckedChange = null)
                            } else {
                                SettingsRadioDot(selected = isSelected)
                            }
                        }
                    }
                }
            }
        }
    }
}
