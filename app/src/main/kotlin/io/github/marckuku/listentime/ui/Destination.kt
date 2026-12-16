package io.github.marckuku.listentime.ui

import androidx.annotation.StringRes
import androidx.compose.ui.graphics.vector.ImageVector
import io.github.marckuku.listentime.settings.ContentModules
import io.github.marckuku.listentime.settings.ContentPreference
import io.github.marckuku.listentime.ui.icons.XmIcons
import io.github.marckuku.listentime.R

enum class Destination(
    @StringRes val label: Int,
    val icon: ImageVector,
    val selectedIcon: ImageVector,
) {
    Discover(R.string.tab_discover, XmIcons.Outlined.Headphones, XmIcons.Filled.Headphones),
    Music(R.string.tab_music, XmIcons.Outlined.MusicNote, XmIcons.Filled.MusicNote),
    Book(R.string.tab_book, XmIcons.Outlined.MenuBook, XmIcons.Filled.MenuBook),
    Library(R.string.tab_library, XmIcons.Outlined.History, XmIcons.Filled.History),
    Me(R.string.tab_me, XmIcons.Outlined.Person, XmIcons.Filled.Person),
}

val ContentPreference.destination: Destination
    get() = when (this) {
        ContentPreference.Listen -> Destination.Discover
        ContentPreference.Music -> Destination.Music
        ContentPreference.Book -> Destination.Book
    }

fun tabs(modules: ContentModules): List<Destination> = buildList {
    add(modules.first.destination)
    ContentPreference.entries.filter { it in modules.enabled && it != modules.first }.forEach { add(it.destination) }
    add(Destination.Library)
    add(Destination.Me)
}
