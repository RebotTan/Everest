package io.github.marckuku.listentime.ui.components

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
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
import androidx.compose.ui.unit.sp
import io.github.marckuku.listentime.R
import io.github.marckuku.listentime.library.LibraryToggle
import io.github.marckuku.listentime.ui.icons.XmIcons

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
    val bg = animateUiColor(
        when {
            !enabled -> palette.cardSurface.copy(alpha = 0.6f)
            checked -> palette.softSurface
            else -> scheme.primary
        },
        "libToggleBg",
    )
    val fg = animateUiColor(
        when {
            !enabled -> scheme.onSurfaceVariant.copy(alpha = 0.5f)
            checked -> scheme.onSurfaceVariant
            else -> scheme.onPrimary
        },
        "libToggleFg",
    )
    val pad = if (compact) PaddingValues(horizontal = 13.dp, vertical = 6.dp) else PaddingValues(horizontal = 18.dp, vertical = 9.dp)
    val minHeight = if (compact) 34.dp else 40.dp
    Column(modifier, horizontalAlignment = Alignment.Start, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier
                .heightIn(min = minHeight)
                .clip(CircleShape)
                .background(bg)
                .pressable(onClick = onClick, enabled = enabled, role = Role.Button)
                .padding(pad),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (state.busy) {
                CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 1.8.dp, color = fg)
            } else {
                Icon(
                    imageVector = if (checked) XmIcons.Outlined.Check else XmIcons.Outlined.Add,
                    contentDescription = null,
                    modifier = Modifier.size(15.dp),
                    tint = fg,
                )
            }
            Text(
                text = stringResource(if (checked) checkedLabel else uncheckedLabel),
                color = fg,
                style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp),
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
        }
        if (state.failed) {
            Text(stringResource(R.string.library_action_failed), style = MaterialTheme.typography.bodySmall, color = scheme.error)
        }
    }
}