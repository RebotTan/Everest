package io.github.marckuku.listentime.ui.components

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.marckuku.listentime.R
import io.github.marckuku.listentime.ui.DockGap
import io.github.marckuku.listentime.ui.DockMargin
import io.github.marckuku.listentime.ui.icons.XmIcons

/** Room a list leaves at its end while [SelectionToolbar] shows, so the last row stays above it. */
internal val SelectionToolbarSpace = 112.dp

/**
 * The actions on what is selected, floating at the bottom of the page in reach of the thumb. The top bar keeps only
 * ✕, the count and 全选.
 */
@Composable
internal fun BoxScope.SelectionToolbar(visible: Boolean, modifier: Modifier = Modifier, actions: @Composable () -> Unit) {
    val motion = MaterialTheme.motionScheme
    val animated = rememberAnimationsEnabled()
    AnimatedVisibility(
        visible = visible,
        modifier = modifier.align(Alignment.BottomCenter).padding(horizontal = DockMargin)
            .padding(bottom = LocalDockHeight.current + DockGap),
        enter = if (!animated) EnterTransition.None else slideInVertically(motion.defaultSpatialSpec()) { it } + fadeIn(motion.defaultEffectsSpec()),
        exit = if (!animated) ExitTransition.None else slideOutVertically(motion.fastSpatialSpec()) { it } + fadeOut(motion.fastEffectsSpec()),
    ) {
        FlowRow(
            Modifier.frostedDock(36.dp).padding(horizontal = 6.dp, vertical = 5.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(2.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) { actions() }
    }
}

@Composable
internal fun ToolbarAction(
    @StringRes label: Int,
    icon: ImageVector,
    enabled: Boolean,
    inlineLabel: Boolean = false,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val destructive = icon == XmIcons.Outlined.Delete || label == R.string.downloads_cancel ||
        label == R.string.listen_unsubscribe || label == R.string.listen_unfavorite
    val tint = when {
        !enabled -> scheme.onSurface.copy(alpha = 0.38f)
        destructive -> scheme.error
        else -> scheme.primary
    }
    val target = Modifier
        .quietClickable(enabled = enabled, role = Role.Button, onClick = onClick)
        .heightIn(min = 48.dp)
    if (inlineLabel) {
        Row(
            target.padding(horizontal = 18.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(icon, null, Modifier.size(21.dp), tint = tint)
            Text(stringResource(label), style = MaterialTheme.typography.labelLarge, color = tint, maxLines = 1,
                overflow = TextOverflow.Ellipsis)
        }
    } else {
        Column(
            target.widthIn(min = 68.dp).padding(horizontal = 10.dp, vertical = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
        ) {
            Icon(icon, null, Modifier.size(21.dp), tint = tint)
            Text(stringResource(label), style = MaterialTheme.typography.labelMedium,
                color = if (enabled && !destructive) scheme.onSurface else tint, maxLines = 1,
                overflow = TextOverflow.Ellipsis)
        }
    }
}
