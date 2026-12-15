package io.github.marckuku.listentime.ui.components

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.marckuku.listentime.R
import io.github.marckuku.listentime.library.LibraryToggle

/**
 * Shows [checkedLabel] as a soft neutral pill when the account has it, a tonal accent pill otherwise.
 * [compact] is the short form that sits beside a title; the default is a button of its own.
 */
@Composable
fun LibraryToggleButton(
    state: LibraryToggle,
    @StringRes checkedLabel: Int,
    @StringRes uncheckedLabel: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    val palette = rememberSettingsSplicedPalette()
    val scheme = MaterialTheme.colorScheme
    val enabled = state.on != null && !state.busy
    val checked = state.on == true
    val bg = when {
        !enabled -> palette.cardSurface.copy(alpha = 0.6f)
        checked -> palette.softSurface
        else -> scheme.primaryContainer
    }
    val fg = when {
        !enabled -> scheme.onSurfaceVariant.copy(alpha = 0.5f)
        checked -> scheme.onSurfaceVariant
        else -> scheme.onPrimaryContainer
    }
    val pad = if (compact) PaddingValues(horizontal = 14.dp, vertical = 6.dp) else PaddingValues(horizontal = 18.dp, vertical = 9.dp)
    val minHeight = if (compact) 32.dp else 40.dp
    Column(modifier, horizontalAlignment = Alignment.Start, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(
            modifier = Modifier
                .heightIn(min = minHeight)
                .clip(CircleShape)
                .background(bg)
                .pressable(onClick = onClick, enabled = enabled, role = Role.Button)
                .padding(pad),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = stringResource(if (checked) checkedLabel else uncheckedLabel),
                color = fg,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
            )
        }
        if (state.failed) {
            Text(stringResource(R.string.library_action_failed), style = MaterialTheme.typography.bodySmall, color = scheme.error)
        }
    }
}