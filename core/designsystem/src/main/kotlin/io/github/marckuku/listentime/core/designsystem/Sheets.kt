package io.github.marckuku.listentime.core.designsystem

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.contentColorFor
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties

private val FloatingSheetMaxWidth = 480.dp
private val FloatingSheetShape = RoundedCornerShape(28.dp)

/**
 * A modal bottom sheet whose text follows the size picked in 设置.
 *
 * When [floating] is true, the sheet renders as a static Liquid Glass inset card (8 dp horizontal margin, rounded on
 * all four corners, soft diffused shadow, 1 px specular top rim, sitting cleanly above the bottom safe area) without
 * a redundant drag handle bar while keeping [ModalBottomSheet]'s scrim, swipe-to-dismiss, and predictive back gestures.
 */
@Composable
@ExperimentalMaterial3Api
fun XmSheet(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    sheetState: SheetState = rememberBottomSheetState(initialValue = SheetValue.Hidden),
    sheetMaxWidth: Dp = BottomSheetDefaults.SheetMaxWidth,
    sheetGesturesEnabled: Boolean = true,
    shape: Shape = BottomSheetDefaults.ExpandedShape,
    containerColor: Color = BottomSheetDefaults.ContainerColor,
    contentColor: Color = contentColorFor(containerColor),
    tonalElevation: Dp = 0.dp,
    scrimColor: Color = BottomSheetDefaults.ScrimColor,
    dragHandle: @Composable (() -> Unit)? = { BottomSheetDefaults.DragHandle() },
    contentWindowInsets: @Composable () -> WindowInsets = { BottomSheetDefaults.modalWindowInsets },
    properties: ModalBottomSheetProperties = ModalBottomSheetProperties(),
    floating: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val resolvedMaxWidth = if (floating && sheetMaxWidth == BottomSheetDefaults.SheetMaxWidth) {
        FloatingSheetMaxWidth
    } else {
        sheetMaxWidth
    }
    XmSheetWindow {
        ModalBottomSheet(
            onDismissRequest = onDismissRequest,
            modifier = modifier,
            sheetState = sheetState,
            sheetMaxWidth = resolvedMaxWidth,
            sheetGesturesEnabled = sheetGesturesEnabled,
            shape = if (floating) RectangleShape else shape,
            containerColor = if (floating) Color.Transparent else containerColor,
            contentColor = contentColor,
            tonalElevation = if (floating) 0.dp else tonalElevation,
            scrimColor = scrimColor,
            dragHandle = if (floating) null else dragHandle,
            contentWindowInsets = if (floating) ({ WindowInsets(0, 0, 0, 0) }) else contentWindowInsets,
            properties = properties,
        ) {
            XmSheetTextScale {
                if (floating) {
                    val scheme = MaterialTheme.colorScheme
                    val isDark = scheme.surface.luminance() < 0.5f
                    val topRim = if (isDark) Color.White.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.94f)
                    val borderStroke = BorderStroke(
                        0.5.dp,
                        if (isDark) Color.Black.copy(alpha = 0.45f) else scheme.outlineVariant.copy(alpha = 0.45f),
                    )
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .windowInsetsPadding(
                                contentWindowInsets().only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom),
                            )
                            .padding(horizontal = 8.dp)
                            .padding(bottom = 10.dp),
                        shape = FloatingSheetShape,
                        color = containerColor,
                        contentColor = contentColor,
                        tonalElevation = tonalElevation,
                        shadowElevation = 16.dp,
                        border = borderStroke,
                    ) {
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .drawWithContent {
                                    drawContent()
                                    val inset = 24.dp.toPx().coerceAtMost(size.width / 4f)
                                    val y = 0.75.dp.toPx()
                                    drawLine(
                                        color = topRim,
                                        start = Offset(inset, y),
                                        end = Offset(size.width - inset, y),
                                        strokeWidth = 1.dp.toPx(),
                                    )
                                },
                        ) {
                            content()
                        }
                    }
                } else {
                    content()
                }
            }
        }
    }
}

/**
 * An alert dialog whose text follows the size picked in 设置, for the same reason [XmSheet] exists. Every part of the
 * dialog is drawn in its own window, so each one is wrapped rather than the dialog as a whole.
 */
@Composable
fun XmAlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: @Composable (() -> Unit)? = null,
    icon: @Composable (() -> Unit)? = null,
    title: @Composable (() -> Unit)? = null,
    text: @Composable (() -> Unit)? = null,
    shape: Shape = AlertDialogDefaults.shape,
    containerColor: Color = AlertDialogDefaults.containerColor,
    iconContentColor: Color = AlertDialogDefaults.iconContentColor,
    titleContentColor: Color = AlertDialogDefaults.titleContentColor,
    textContentColor: Color = AlertDialogDefaults.textContentColor,
    tonalElevation: Dp = AlertDialogDefaults.TonalElevation,
    properties: DialogProperties = DialogProperties(),
) {
    AlertDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = { XmSheetTextScale(confirmButton) },
        modifier = modifier,
        dismissButton = dismissButton?.let { button -> { XmSheetTextScale(button) } },
        icon = icon?.let { slot -> { XmSheetTextScale(slot) } },
        title = title?.let { slot -> { XmSheetTextScale(slot) } },
        text = text?.let { slot -> { XmSheetTextScale(slot) } },
        shape = shape,
        containerColor = containerColor,
        iconContentColor = iconContentColor,
        titleContentColor = titleContentColor,
        textContentColor = textContentColor,
        tonalElevation = tonalElevation,
        properties = properties,
    )
}
