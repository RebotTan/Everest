package io.github.marckuku.listentime.ui.screens

import android.content.Context
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import io.github.marckuku.listentime.R
import io.github.marckuku.listentime.book.ReadAloudPhase
import io.github.marckuku.listentime.book.ReadAloudState
import io.github.marckuku.listentime.ui.components.pressable
import io.github.marckuku.listentime.ui.components.rememberAnimationsEnabled
import io.github.marckuku.listentime.ui.icons.XmIcons
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun NarrationBubble(
    state: ReadAloudState,
    cover: String?,
    palette: ReaderPalette,
    onToggle: () -> Unit,
    onStop: () -> Unit,
    onOpen: () -> Unit,
    bottomClearance: Dp = 0.dp,
) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("reader-bubble", Context.MODE_PRIVATE) }
    var right by remember { mutableStateOf(prefs.getBoolean("right", true)) }
    var heightFraction by remember { mutableFloatStateOf(prefs.getFloat("height", 0.92f)) }
    var expanded by remember { mutableStateOf(true) }
    var touch by remember { mutableIntStateOf(0) }
    var drag by remember { mutableStateOf<Offset?>(null) }
    val open by rememberUpdatedState(onOpen)
    val timeout = LocalAccessibilityManager.current?.calculateRecommendedTimeoutMillis(
        3000L, containsIcons = true, containsControls = true,
    ) ?: 3000L
    LaunchedEffect(expanded, touch, drag != null, timeout) {
        if (expanded && drag == null) {
            delay(timeout)
            expanded = false
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(12.dp)) {
        val alignment = if (right) Alignment.TopEnd else Alignment.TopStart
        val animated = rememberAnimationsEnabled()
        val accent = MaterialTheme.colorScheme.primary
        val border = Brush.verticalGradient(listOf(Color.White.copy(alpha = .52f), palette.text.copy(alpha = .09f)))
        val clearance by animateDpAsState(
            targetValue = bottomClearance,
            animationSpec = if (animated) MaterialTheme.motionScheme.fastSpatialSpec() else snap(),
            label = "bubbleClearance",
        )
        val available = (constraints.maxHeight - with(LocalDensity.current) { (52.dp + clearance).toPx() }).coerceAtLeast(1f)
        val width = constraints.maxWidth
        Surface(
            modifier = Modifier.align(alignment)
                .offset {
                    val delta = drag ?: Offset.Zero
                    IntOffset(delta.x.roundToInt(), (heightFraction * available + delta.y).coerceIn(0f, available).roundToInt())
                }
                .pointerInput(width, available, right) {
                    var startedAt = 0L
                    detectDragGestures(
                        onDragStart = { startedAt = android.os.SystemClock.uptimeMillis(); drag = Offset.Zero },
                        onDragCancel = { drag = null },
                        onDragEnd = {
                            val delta = drag ?: Offset.Zero
                            drag = null
                            if (delta.y < -48.dp.toPx() && abs(delta.x) < -delta.y / 2 &&
                                android.os.SystemClock.uptimeMillis() - startedAt < 280L
                            ) {
                                open()
                            } else {
                                right = (if (right) width - size.width / 2 else size.width / 2) + delta.x > width / 2
                                heightFraction = (heightFraction + delta.y / available).coerceIn(0f, 1f)
                                prefs.edit().putBoolean("right", right).putFloat("height", heightFraction).apply()
                                expanded = false
                            }
                        },
                    ) { change, amount ->
                        change.consume()
                        drag = (drag ?: Offset.Zero) + amount
                    }
                },
            shape = CircleShape,
            color = palette.chromeBackground.copy(alpha = .96f),
            contentColor = palette.text,
            border = BorderStroke(1.dp, border),
            shadowElevation = 5.dp,
        ) {
            Row(
                Modifier.then(if (animated) Modifier.animateContentSize(
                    animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(), alignment = alignment,
                ) else Modifier).padding(2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (expanded) BubbleToggle(state) { touch++; onToggle() }
                val label = stringResource(if (expanded) R.string.player_open else R.string.narration_expand)
                Box(
                    Modifier.size(48.dp).pressable(onClick = {
                        if (expanded) open() else expanded = true
                    }).semantics { contentDescription = label },
                    contentAlignment = Alignment.Center,
                ) {
                    if (cover.isNullOrBlank()) Icon(XmIcons.Filled.MenuBook, null)
                    else BookCover(state.bookName, cover, Modifier.size(40.dp).clip(CircleShape), elevation = 0.dp)
                    CircularProgressIndicator(
                        progress = { state.progress }, modifier = Modifier.size(46.dp), color = accent,
                        strokeWidth = 2.dp, trackColor = palette.text.copy(alpha = .13f),
                    )
                    if (!expanded && !state.isSpeaking) {
                        Icon(if (state.phase == ReadAloudPhase.Error) XmIcons.Outlined.Refresh else XmIcons.Filled.PlayArrow,
                            stringResource(if (state.phase == ReadAloudPhase.Error) R.string.book_tts_error else R.string.book_tts_paused),
                            Modifier.size(24.dp).background(Color.Black.copy(alpha = .64f), CircleShape).padding(3.dp), Color.White)
                    }
                }
                if (expanded) IconButton(onClick = onStop) {
                    Icon(XmIcons.Outlined.Close, stringResource(R.string.book_tts_stop))
                }
            }
        }
    }
}

@Composable
private fun BubbleToggle(state: ReadAloudState, onToggle: () -> Unit) {
    IconButton(onClick = onToggle) {
        when {
            state.phase == ReadAloudPhase.Error -> Icon(XmIcons.Outlined.Refresh, stringResource(R.string.action_retry))
            state.isSpeaking -> Icon(XmIcons.Filled.Pause, stringResource(R.string.book_tts_pause))
            else -> Icon(XmIcons.Filled.PlayArrow, stringResource(R.string.book_tts_resume))
        }
    }
}
