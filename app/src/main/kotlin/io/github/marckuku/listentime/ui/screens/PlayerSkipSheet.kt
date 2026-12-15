package io.github.marckuku.listentime.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.marckuku.listentime.R
import io.github.marckuku.listentime.core.model.AlbumSkip
import io.github.marckuku.listentime.core.model.MaxSkipSeconds
import io.github.marckuku.listentime.core.model.XmlyException
import io.github.marckuku.listentime.ui.components.ApplyWhenSettled
import io.github.marckuku.listentime.ui.components.FloatingSheet
import io.github.marckuku.listentime.ui.components.FloatingSheetHeader
import io.github.marckuku.listentime.ui.components.SheetActions
import io.github.marckuku.listentime.ui.components.SheetPillAction
import io.github.marckuku.listentime.ui.components.Stepper
import io.github.marckuku.listentime.ui.components.animateUiColor
import io.github.marckuku.listentime.ui.components.formatDuration
import io.github.marckuku.listentime.ui.components.sheetRaisedSurfaceColor
import io.github.marckuku.listentime.ui.components.splicedItemShape
import io.github.marckuku.listentime.ui.components.tabular
import kotlinx.coroutines.CancellationException

private sealed interface Suggestion {
    data object Loading : Suggestion
    data object None : Suggestion
    data object SignIn : Suggestion
    data object Failed : Suggestion
    data class Found(val skip: AlbumSkip) : Suggestion
}

/**
 * Floating intro/outro skip sheet with visual timeline preview when duration is known, aligned steppers in spliced
 * cards, and optional server suggestion.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PlayerSkipSheet(
    skip: AlbumSkip,
    durationMs: Long,
    loadSuggestion: suspend () -> AlbumSkip?,
    onSkip: (AlbumSkip) -> Unit,
    onDismiss: () -> Unit,
) {
    var intro by remember(skip) { mutableIntStateOf(skip.introSeconds) }
    var outro by remember(skip) { mutableIntStateOf(skip.outroSeconds) }
    var attempt by remember { mutableIntStateOf(0) }
    var suggestion by remember { mutableStateOf<Suggestion>(Suggestion.Loading) }
    val sheet = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )

    LaunchedEffect(attempt) {
        suggestion = Suggestion.Loading
        suggestion = try {
            loadSuggestion()?.let { Suggestion.Found(it) } ?: Suggestion.None
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: XmlyException) {
            if (failure.code == "login_required") Suggestion.SignIn else Suggestion.Failed
        } catch (_: Exception) {
            Suggestion.Failed
        }
    }

    fun set(value: AlbumSkip) {
        intro = value.introSeconds
        outro = value.outroSeconds
        if (value != skip) onSkip(value)
    }
    ApplyWhenSettled(AlbumSkip(intro, outro)) { if (it != skip) onSkip(it) }

    FloatingSheet(
        onDismiss = onDismiss,
        sheetState = sheet,
        verticalSpacing = 12.dp,
    ) { dismiss ->
        val scheme = MaterialTheme.colorScheme
        FloatingSheetHeader(
            title = stringResource(R.string.player_skip_title),
            supporting = stringResource(R.string.player_skip_scope),
            onDismiss = dismiss,
        )

        if (durationMs > 0) {
            SkipTimelinePreview(durationMs = durationMs, introSec = intro, outroSec = outro)
        }

        when (val found = suggestion) {
            is Suggestion.Found -> if (!found.skip.isOff && found.skip != AlbumSkip(intro, outro)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(scheme.primaryContainer.copy(alpha = 0.55f))
                        .padding(start = 14.dp, top = 10.dp, end = 10.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        stringResource(R.string.player_skip_suggestion, found.skip.introSeconds, found.skip.outroSeconds),
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.bodySmall.tabular().copy(fontSize = 13.sp),
                        color = scheme.onPrimaryContainer,
                    )
                    SheetPillAction(
                        label = stringResource(R.string.player_skip_use),
                        containerColor = scheme.primary,
                        contentColor = scheme.onPrimary,
                        onClick = { set(found.skip) },
                    )
                }
            }
            Suggestion.SignIn -> Text(
                stringResource(R.string.player_skip_sign_in),
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
            )
            Suggestion.Failed -> Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.player_skip_suggestion_failed),
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
                TextButton(onClick = { attempt++ }) { Text(stringResource(R.string.action_retry)) }
            }
            Suggestion.Loading, Suggestion.None -> Unit
        }

        Column(verticalArrangement = Arrangement.spacedBy(2.5.dp)) {
            SkipSettingRow(R.string.player_skip_intro, intro, index = 0, total = 2) { intro = it }
            SkipSettingRow(R.string.player_skip_outro, outro, index = 1, total = 2) { outro = it }
        }

        if (durationMs > 0 && (intro + outro) * 1_000L >= durationMs) {
            Text(
                stringResource(R.string.player_skip_too_long),
                style = MaterialTheme.typography.bodySmall,
                color = scheme.error,
            )
        }

        SheetActions(
            secondary = stringResource(R.string.player_skip_reset),
            secondaryEnabled = intro != 0 || outro != 0,
            onSecondary = { set(AlbumSkip()) },
            primary = stringResource(R.string.player_done),
            onPrimary = dismiss,
        )
    }
}

@Composable
private fun SkipTimelinePreview(durationMs: Long, introSec: Int, outroSec: Int) {
    val scheme = MaterialTheme.colorScheme
    val totalSec = (durationMs / 1_000f).coerceAtLeast(1f)
    val tooLong = (introSec + outroSec) * 1_000L >= durationMs
    val introFrac = if (tooLong) 0f else (introSec / totalSec).coerceIn(0f, 1f)
    val outroFrac = if (tooLong) 0f else (outroSec / totalSec).coerceIn(0f, 1f - introFrac)
    val introColor = animateUiColor(if (introSec > 0) scheme.primary else scheme.onSurfaceVariant, "skipIntro")
    val outroColor = animateUiColor(if (outroSec > 0) scheme.primary else scheme.onSurfaceVariant, "skipOutro")
    val baseBarColor = animateUiColor(if (tooLong) scheme.errorContainer else scheme.primary, "skipBar")
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(sheetRaisedSurfaceColor())
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Canvas(Modifier.fillMaxWidth().height(8.dp)) {
            val r = CornerRadius(size.height / 2f, size.height / 2f)
            val skipColor = scheme.outlineVariant.copy(alpha = 0.65f)
            drawRoundRect(color = baseBarColor, cornerRadius = r)
            if (introFrac > 0f) {
                val w = (size.width * introFrac).coerceAtLeast(6.dp.toPx())
                drawRoundRect(color = skipColor, topLeft = Offset.Zero, size = Size(w, size.height), cornerRadius = r)
            }
            if (outroFrac > 0f) {
                val w = (size.width * outroFrac).coerceAtLeast(6.dp.toPx())
                drawRoundRect(color = skipColor, topLeft = Offset(size.width - w, 0f), size = Size(w, size.height), cornerRadius = r)
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(
                text = formatDuration(introSec.toDouble()),
                style = MaterialTheme.typography.labelSmall.tabular(),
                color = introColor,
            )
            Text(
                text = formatDuration(durationMs / 1_000.0),
                style = MaterialTheme.typography.labelSmall.tabular(),
                color = scheme.onSurfaceVariant,
            )
            Text(
                text = formatDuration(outroSec.toDouble()),
                style = MaterialTheme.typography.labelSmall.tabular(),
                color = outroColor,
            )
        }
    }
}

@Composable
private fun SkipSettingRow(label: Int, seconds: Int, index: Int, total: Int, onChange: (Int) -> Unit) {
    val name = stringResource(label)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(splicedItemShape(index, total))
            .background(sheetRaisedSurfaceColor())
            .padding(start = 14.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = name,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp),
            fontWeight = FontWeight.Medium,
        )
        Stepper(
            value = seconds,
            range = 0..MaxSkipSeconds,
            onValue = onChange,
            text = stringResource(R.string.player_skip_seconds, seconds),
            name = name,
        )
    }
}
