package io.github.marckuku.listentime.ui

import androidx.annotation.StringRes
import androidx.compose.ui.graphics.vector.ImageVector
import io.github.marckuku.listentime.R
import io.github.marckuku.listentime.ui.icons.XmIcons

enum class Destination(
    @StringRes val label: Int,
    val icon: ImageVector,
    val selectedIcon: ImageVector,
) {
    Discover(R.string.tab_discover, XmIcons.Outlined.Headphones, XmIcons.Filled.Headphones),
    Library(R.string.tab_library, XmIcons.Outlined.History, XmIcons.Filled.History),
    Me(R.string.tab_me, XmIcons.Outlined.Person, XmIcons.Filled.Person),
}
