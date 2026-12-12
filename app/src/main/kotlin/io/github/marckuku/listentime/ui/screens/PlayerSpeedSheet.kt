package io.github.marckuku.listentime.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.marckuku.listentime.core.designsystem.XmSheet
import io.github.marckuku.listentime.ui.icons.XmIcons
import io.github.marckuku.listentime.R
import io.github.marckuku.listentime.core.designsystem.XmLayout
import io.github.marckuku.listentime.core.media.PlaybackMaxSpeed
import io.github.marckuku.listentime.core.media.PlaybackMinSpeed
import io.github.marckuku.listentime.ui.components.ApplyWhenSettled
import io.github.marckuku.listentime.ui.components.SheetHeader
import io.github.marckuku.listentime.ui.components.SheetPresets
import io.github.marckuku.listentime.ui.components.Stepper
import kotlin.math.roundToInt

/** The common speeds, in hundredths, one tap away under the stepper. */
private val SpeedPresets = listOf(80, 100, 120, 125, 150)
private const val NormalHundredths = 100
private const val SpeedStep = 5

private fun hundredths(speed: Float) = (speed * 100).roundToInt()

private fun hundredthsLabel(hundredths: Int): String {
    val whole = hundredths / 100
    val frac = hundredths % 100
    return when {
        frac == 0 -> whole.toString()
        frac % 10 == 0 -> "$whole.${frac / 10}"
        else -> "$whole.${frac.toString().padStart(2, '0')}"
    }
}

/** 1.0 reads as 1, 1.2 as 1.2, 1.25 as 1.25. */
internal fun speedLabel(value: Float) = hundredthsLabel(hundredths(value))

/**
 * The speed in 0.05× steps from 0.5× to 3×, with the common speeds one tap away. Holding − or + runs through the
 * speeds, and the one it stops on applies a moment later, so the meter is not resampled at every step. The sheet stays
 * open while you listen.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PlayerSpeedSheet(
    speed: Float,
    onSpeed: (Float) -> Unit,
    onDismiss: () -> Unit,
    /** What the speed applies to; null hides the note. */
    @androidx.annotation.StringRes scope: Int? = R.string.player_speed_scope,
) {
    var shown by remember(speed) { mutableIntStateOf(hundredths(speed)) }
    val sheet = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    fun commit(value: Int) {
        if (value != hundredths(speed)) onSpeed(value / 100f)
    }
    ApplyWhenSettled(shown, ::commit)

    XmSheet(
        onDismissRequest = onDismiss,
        sheetState = sheet,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        contentWindowInsets = { WindowInsets.safeDrawing },
    ) {
        Column(
            Modifier.fillMaxWidth()
                .padding(start = XmLayout.PagePadding, end = XmLayout.PagePadding, bottom = XmLayout.ItemGap),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            val name = stringResource(R.string.player_speed)
            SheetHeader(name) {
                if (shown != NormalHundredths) IconButton(onClick = {
                    shown = NormalHundredths
                    commit(NormalHundredths)
                }) {
                    Icon(XmIcons.Outlined.RestartAlt, stringResource(R.string.player_speed_reset))
                }
            }
            Stepper(
                value = shown,
                range = hundredths(PlaybackMinSpeed)..hundredths(PlaybackMaxSpeed),
                onValue = { shown = it },
                text = stringResource(R.string.player_speed_value, hundredthsLabel(shown)),
                name = name,
                modifier = Modifier.align(Alignment.CenterHorizontally),
                step = SpeedStep,
                large = true,
            )
            SheetPresets(
                options = SpeedPresets,
                selected = shown,
                label = { stringResource(R.string.player_speed_value, hundredthsLabel(it)) },
                onSelect = {
                    shown = it
                    commit(it)
                },
            )
            if (scope != null) Text(
                stringResource(scope),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

    }
}