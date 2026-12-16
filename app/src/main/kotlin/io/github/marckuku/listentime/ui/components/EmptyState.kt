package io.github.marckuku.listentime.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.marckuku.listentime.core.designsystem.XmLayout

/**
 * What a page shows when it has nothing to list, or when loading failed: an optional soft badge, one line, and at most
 * one primary action (with an optional secondary action when two starting paths are genuinely peer).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EmptyState(
    text: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    detail: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    secondaryActionLabel: String? = null,
    onSecondaryAction: (() -> Unit)? = null,
    inList: Boolean = false,
) {
    val dockHeight = LocalDockHeight.current
    val viewport = if (!inList && dockHeight > 0.dp) {
        Modifier.padding(bottom = dockHeight).verticalScroll(rememberScrollState())
    } else Modifier
    Column(
        modifier.fillMaxSize().then(viewport).padding(XmLayout.FormPadding),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(XmLayout.ItemGap, Alignment.CenterVertically),
    ) {
        if (icon != null) {
            Box(
                Modifier.size(BadgeSize).clip(MaterialTheme.shapes.extraLarge)
                    .background(MaterialTheme.colorScheme.surfaceContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, contentDescription = null, Modifier.size(BadgeIconSize), tint = MaterialTheme.colorScheme.primary)
            }
        }
        Text(
            text, style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
        )
        if (detail != null) {
            Text(
                detail, style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
            )
        }
        val hasPrimary = actionLabel != null && onAction != null
        val hasSecondary = secondaryActionLabel != null && onSecondaryAction != null
        if (hasPrimary && hasSecondary) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(onClick = onAction) { Text(actionLabel) }
                FilledTonalButton(onClick = onSecondaryAction) { Text(secondaryActionLabel) }
            }
        } else if (hasPrimary) {
            FilledTonalButton(onClick = onAction) { Text(actionLabel) }
        }
    }
}

private val BadgeSize = 72.dp
private val BadgeIconSize = 36.dp
