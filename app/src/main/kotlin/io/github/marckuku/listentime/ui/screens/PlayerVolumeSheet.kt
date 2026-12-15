package io.github.marckuku.listentime.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.marckuku.listentime.R
import io.github.marckuku.listentime.ui.components.ApplyWhenSettled
import io.github.marckuku.listentime.ui.components.FloatingSheet
import io.github.marckuku.listentime.ui.components.FloatingSheetHeader
import io.github.marckuku.listentime.ui.components.HoldStepPill
import io.github.marckuku.listentime.ui.components.SettingsTone
import io.github.marckuku.listentime.ui.components.SettingsToneBadge
import io.github.marckuku.listentime.ui.components.SheetPillAction
import io.github.marckuku.listentime.ui.components.XmSwitch
import io.github.marckuku.listentime.ui.components.animateUiColor
import io.github.marckuku.listentime.ui.components.animateUiFloat
import io.github.marckuku.listentime.ui.components.pressable
import io.github.marckuku.listentime.ui.components.quietToggleable
import io.github.marckuku.listentime.ui.components.sheetRaisedSurfaceColor
import io.github.marckuku.listentime.ui.components.tabular
import io.github.marckuku.listentime.ui.icons.XmIcons
import kotlin.math.roundToInt

/** The common levels, in percent, one tap away under the tuner card. */
private val VolumePresets = listOf(25, 50, 75, 100)
private const val VolumeStep = 5
private const val FullVolume = 100
private const val MutedAlpha = 0.42f

/** 0.8 reads as 80. */
internal fun volumePercent(volume: Float) = (volume * 100).roundToInt()

/**
 * The album's volume in 5% steps inside a floating v4.0 tuner card matching speed/sleep sheets,
 * with common presets and a clean M3E switch for global album mute.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PlayerVolumeSheet(
    volume: Float,
    muted: Boolean,
    onVolume: (Float) -> Unit,
    onMuted: (Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    var shown by remember(volume) { mutableIntStateOf(volumePercent(volume)) }
    val sheet = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    fun commit(value: Int) {
        if (value != volumePercent(volume)) onVolume(value / 100f)
    }
    ApplyWhenSettled(shown, ::commit)

    FloatingSheet(
        onDismiss = onDismiss,
        sheetState = sheet,
        verticalSpacing = 12.dp,
    ) { dismiss ->
        val name = stringResource(R.string.player_volume)
        val scheme = MaterialTheme.colorScheme
        FloatingSheetHeader(
            title = name,
            supporting = stringResource(R.string.player_volume_scope),
            action = {
                if (shown != FullVolume) {
                    SheetPillAction(
                        label = stringResource(R.string.player_volume_reset),
                        icon = XmIcons.Outlined.RestartAlt,
                        containerColor = sheetRaisedSurfaceColor(),
                        contentColor = scheme.onSurface,
                        onClick = {
                            shown = FullVolume
                            commit(FullVolume)
                        },
                    )
                }
            },
            onDismiss = dismiss,
        )

        val mutedAlpha = animateUiFloat(if (muted) MutedAlpha else 1f, "volMutedAlpha")
        val valueColor = animateUiColor(if (muted) scheme.onSurfaceVariant else scheme.primary, "volValueColor")
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = sheetRaisedSurfaceColor(),
            modifier = Modifier.fillMaxWidth().alpha(mutedAlpha),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    HoldStepPill(
                        enabled = shown > 0,
                        onStep = { shown = (shown - VolumeStep).coerceAtLeast(0) },
                        description = stringResource(R.string.stepper_decrease, name),
                        modifier = Modifier.defaultMinSize(minWidth = 64.dp, minHeight = 40.dp),
                    ) {
                        Icon(XmIcons.Filled.Remove, contentDescription = null)
                    }
                    Text(
                        text = stringResource(R.string.player_volume_value, shown),
                        style = MaterialTheme.typography.headlineMedium.tabular().copy(fontSize = 32.sp, lineHeight = 38.sp),
                        fontWeight = FontWeight.SemiBold,
                        color = valueColor,
                    )
                    HoldStepPill(
                        enabled = shown < FullVolume,
                        onStep = { shown = (shown + VolumeStep).coerceAtMost(FullVolume) },
                        description = stringResource(R.string.stepper_increase, name),
                        modifier = Modifier.defaultMinSize(minWidth = 64.dp, minHeight = 40.dp),
                    ) {
                        Icon(XmIcons.Outlined.Add, contentDescription = null)
                    }
                }
                Slider(
                    value = shown.toFloat(),
                    onValueChange = { raw ->
                        shown = ((raw / VolumeStep).roundToInt() * VolumeStep).coerceIn(0, FullVolume)
                    },
                    onValueChangeFinished = { commit(shown) },
                    valueRange = 0f..FullVolume.toFloat(),
                    steps = FullVolume / VolumeStep - 1,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().alpha(mutedAlpha),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            VolumePresets.forEach { preset ->
                val active = shown == preset
                val label = stringResource(R.string.player_volume_value, preset)
                val tileBg = animateUiColor(if (active) scheme.primaryContainer else sheetRaisedSurfaceColor(), "volTileBg")
                val tileFg = animateUiColor(if (active) scheme.onPrimaryContainer else scheme.onSurface, "volTileFg")
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 42.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(tileBg)
                        .pressable(
                            onClick = {
                                shown = preset
                                commit(preset)
                            },
                            role = Role.Button,
                            onClickLabel = label,
                        )
                        .padding(horizontal = 6.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge.tabular(),
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                        color = tileFg,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(sheetRaisedSurfaceColor())
                .quietToggleable(value = muted, role = Role.Switch, onValueChange = onMuted)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SettingsToneBadge(
                icon = if (muted) XmIcons.Outlined.VolumeOff else XmIcons.Outlined.VolumeUp,
                tone = if (muted) SettingsTone.Danger else SettingsTone.Listen,
            )
            Text(
                text = stringResource(R.string.player_volume_mute),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp),
                fontWeight = FontWeight.Medium,
            )
            XmSwitch(checked = muted, onCheckedChange = null)
        }
    }
}
