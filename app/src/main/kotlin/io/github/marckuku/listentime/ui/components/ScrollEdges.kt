package io.github.marckuku.listentime.ui.components

import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp

/** Fade only the edges with more content. Keep artwork visible behind the player's text. */
@Composable
internal fun Modifier.softScrollEdges(state: ScrollableState, overArtwork: Boolean = false): Modifier {
    val surface = MaterialTheme.colorScheme.surface
    val dock = if (overArtwork) 0.dp else LocalDockHeight.current
    val layer = if (overArtwork) graphicsLayer {
        compositingStrategy = if (state.canScrollBackward || state.canScrollForward) {
            CompositingStrategy.Offscreen
        } else CompositingStrategy.Auto
    } else this
    return layer.drawWithCache {
        val depth = minOf((if (overArtwork) 32.dp else 18.dp).toPx(), size.height * 0.12f)
        val bottomDepth = depth + minOf(dock.toPx(), size.height * 0.24f)
        val bottomStart = size.height - bottomDepth
        val outer = if (overArtwork) Color.Transparent else surface
        val inner = if (overArtwork) Color.Black else surface.copy(alpha = 0f)
        val blend = if (overArtwork) BlendMode.DstIn else BlendMode.SrcOver
        val top = Brush.verticalGradient(listOf(outer, inner), endY = depth)
        val bottom = Brush.verticalGradient(listOf(inner, outer), startY = bottomStart, endY = size.height)
        onDrawWithContent {
            drawContent()
            if (depth > 0f && state.canScrollBackward) {
                drawRect(top, size = Size(size.width, depth), blendMode = blend)
            }
            if (depth > 0f && state.canScrollForward) {
                drawRect(bottom, topLeft = Offset(0f, bottomStart), size = Size(size.width, bottomDepth), blendMode = blend)
            }
        }
    }
}
