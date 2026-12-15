@file:OptIn(ExperimentalMaterial3Api::class)

package io.github.marckuku.listentime.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SheetValue
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.marckuku.listentime.R
import io.github.marckuku.listentime.core.designsystem.XmAlertDialog
import io.github.marckuku.listentime.core.designsystem.XmLayout
import io.github.marckuku.listentime.core.plugin.InstallResult
import io.github.marckuku.listentime.core.plugin.InstalledPlugin
import io.github.marckuku.listentime.core.plugin.PluginErrorReason
import io.github.marckuku.listentime.core.plugin.PluginSubscription
import io.github.marckuku.listentime.core.plugin.linkName
import io.github.marckuku.listentime.music.InstallJob
import io.github.marckuku.listentime.music.PluginEvent
import io.github.marckuku.listentime.music.PluginsViewModel
import io.github.marckuku.listentime.music.failureText
import io.github.marckuku.listentime.music.installMessage
import io.github.marckuku.listentime.music.installSummary
import io.github.marckuku.listentime.ui.components.EmptyState
import io.github.marckuku.listentime.ui.components.FloatingSheet
import io.github.marckuku.listentime.ui.components.FloatingSheetHeader
import io.github.marckuku.listentime.ui.components.ListSkeleton
import io.github.marckuku.listentime.ui.components.MediaHairlineDivider
import io.github.marckuku.listentime.ui.components.SettingsChoiceDialog
import io.github.marckuku.listentime.ui.components.SettingsChoiceOption
import io.github.marckuku.listentime.ui.components.SettingsPillButton
import io.github.marckuku.listentime.ui.components.SettingsTone
import io.github.marckuku.listentime.ui.components.SettingsToneBadge
import io.github.marckuku.listentime.ui.components.ToolbarAction
import io.github.marckuku.listentime.ui.components.XmMenu
import io.github.marckuku.listentime.ui.components.XmMenuItem
import io.github.marckuku.listentime.ui.components.XmSwap
import io.github.marckuku.listentime.ui.components.XmSwitch
import io.github.marckuku.listentime.ui.components.XmTextField
import io.github.marckuku.listentime.ui.components.animateUiColor
import io.github.marckuku.listentime.ui.components.quietClickable
import io.github.marckuku.listentime.ui.components.rememberSettingsSplicedPalette
import io.github.marckuku.listentime.ui.components.sheetRaisedSurfaceColor
import io.github.marckuku.listentime.ui.components.splicedItemShape
import io.github.marckuku.listentime.ui.components.tabular
import io.github.marckuku.listentime.ui.icons.XmIcons

private val PluginRowHeight = 64.dp

/** What the top bar is showing; a change swaps its title, navigation icon and actions together. */
private enum class BarMode { Normal, Selecting, Sorting }

/** 我的 → 插件: pure canvas with M3E spliced cards, custom tactile switches, and unified FloatingSheet workflows. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PluginsScreen(viewModel: PluginsViewModel, onBack: () -> Unit) {
    val plugins by viewModel.plugins.collectAsStateWithLifecycle()
    val subscriptions by viewModel.subscriptions.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val resources = LocalResources.current
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            val text = when (event) {
                is PluginEvent.Results -> installMessage(resources, event.results)
                PluginEvent.LinkCopied -> resources.getString(R.string.plugin_link_copied)
            }
            if (text != null) snackbar.showSnackbar(text)
        }
    }
    val pickFiles = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) viewModel.installFiles(uris)
    }

    var sorting by rememberSaveable { mutableStateOf(false) }
    var order by remember { mutableStateOf<List<String>>(emptyList()) }
    var showInstall by rememberSaveable { mutableStateOf(false) }
    var showLink by rememberSaveable { mutableStateOf(false) }
    var showSubscriptions by rememberSaveable { mutableStateOf(false) }
    var showMore by remember { mutableStateOf(false) }
    var selecting by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf(emptySet<String>()) }
    var confirmUninstall by remember { mutableStateOf(false) }
    var menuFor by rememberSaveable { mutableStateOf<String?>(null) }
    var variablesFor by rememberSaveable { mutableStateOf<String?>(null) }
    var alternativeFor by rememberSaveable { mutableStateOf<String?>(null) }
    var aboutFor by rememberSaveable { mutableStateOf<String?>(null) }
    var uninstallFor by rememberSaveable { mutableStateOf<String?>(null) }
    val list = plugins.orEmpty()
    fun find(platform: String?) = list.firstOrNull { it.platform == platform }
    val job = viewModel.job
    val jobSheet = job != null && !viewModel.hidden && (!job.running || job.total > 1)
    val mode = when {
        selecting -> BarMode.Selecting
        sorting -> BarMode.Sorting
        else -> BarMode.Normal
    }
    val stopSelecting = { selecting = false; selected = emptySet() }
    BackHandler(enabled = selecting, onBack = stopSelecting)
    LaunchedEffect(list) {
        val names = list.mapTo(HashSet()) { it.platform }
        selected = selected.filterTo(HashSet()) { it in names }
        if (list.isEmpty()) selecting = false
    }

    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val scheme = MaterialTheme.colorScheme
    Scaffold(
        containerColor = scheme.surface,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = scheme.surface),
                title = {
                    XmSwap(mode, contentAlignment = Alignment.CenterStart) { shown ->
                        Text(
                            when (shown) {
                                BarMode.Selecting -> stringResource(R.string.history_selected, selected.size)
                                BarMode.Sorting -> stringResource(R.string.plugin_sort)
                                BarMode.Normal -> stringResource(R.string.plugins_title)
                            },
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = { if (selecting) stopSelecting() else if (sorting) sorting = false else onBack() }) {
                        XmSwap(mode == BarMode.Normal) { normal ->
                            Icon(if (normal) XmIcons.Outlined.ArrowBack else XmIcons.Outlined.Close, stringResource(R.string.action_back))
                        }
                    }
                },
                actions = {
                    XmSwap(mode, contentAlignment = Alignment.CenterEnd) { shown ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            when (shown) {
                                BarMode.Selecting -> {
                                    val all = list.isNotEmpty() && selected.size == list.size
                                    val tint = animateUiColor(if (all) scheme.primary else LocalContentColor.current, "selectAll")
                                    IconButton(onClick = { selected = if (all) emptySet() else list.mapTo(HashSet()) { it.platform } }) {
                                        Icon(XmIcons.Outlined.DoneAll, stringResource(R.string.history_select_all), tint = tint)
                                    }
                                }
                                BarMode.Sorting -> SettingsPillButton(
                                    label = stringResource(R.string.plugin_done),
                                    primary = true,
                                    onClick = { viewModel.reorder(order); sorting = false },
                                    modifier = Modifier.padding(end = 8.dp),
                                )
                                BarMode.Normal -> {
                                    IconButton(onClick = { showInstall = true }, enabled = !viewModel.busy) {
                                        Icon(XmIcons.Outlined.Add, stringResource(R.string.plugin_install))
                                    }
                                    IconButton(onClick = viewModel::updateAll, enabled = !viewModel.busy && list.any { it.info.srcUrl != null }) {
                                        Icon(XmIcons.Outlined.Refresh, stringResource(R.string.plugin_update_all))
                                    }
                                    Box {
                                        IconButton(onClick = { showMore = true }) { Icon(XmIcons.Outlined.MoreVert, stringResource(R.string.plugin_more)) }
                                        XmMenu(showMore, onDismissRequest = { showMore = false }) {
                                            XmMenuItem(
                                                stringResource(R.string.history_select),
                                                { showMore = false; selecting = true },
                                                0, 3, enabled = list.isNotEmpty(),
                                            )
                                            XmMenuItem(
                                                stringResource(R.string.plugin_sort),
                                                { showMore = false; order = list.map { it.platform }; sorting = true },
                                                1, 3, enabled = list.size > 1,
                                            )
                                            XmMenuItem(stringResource(R.string.plugin_subscriptions), { showMore = false; showSubscriptions = true }, 2, 3)
                                        }
                                    }
                                }
                            }
                        }
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = XmLayout.ContentWidth).fillMaxSize()) {
                if (viewModel.busy && !jobSheet) {
                    LinearProgressIndicator(Modifier.fillMaxWidth().height(2.dp))
                } else {
                    Spacer(Modifier.height(2.dp))
                }
                when {
                    plugins == null -> ListSkeleton(Modifier.weight(1f))
                    list.isEmpty() -> PluginsEmpty(Modifier.weight(1f)) { showInstall = true }
                    sorting -> SortList(order.mapNotNull(::find), navBottom) { order = it }
                    else -> Column(
                        Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = XmLayout.PagePadding, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(2.5.dp),
                    ) {
                        list.forEachIndexed { index, plugin ->
                            key(plugin.platform) {
                                PluginRow(
                                    plugin = plugin,
                                    shape = splicedItemShape(index, list.size),
                                    selecting = selecting,
                                    selected = plugin.platform in selected,
                                    onOpen = { menuFor = plugin.platform },
                                    onSelect = { on -> selected = if (on) selected + plugin.platform else selected - plugin.platform },
                                    onLongClick = if (sorting || selecting) null else ({ selecting = true; selected = setOf(plugin.platform) }),
                                    onToggle = { viewModel.setEnabled(plugin.platform, it) },
                                )
                            }
                        }
                        val gap by animateDpAsState(
                            if (selecting) SelectionToolbarSpace else 20.dp + navBottom,
                            MaterialTheme.motionScheme.defaultSpatialSpec(),
                            label = "toolbarGap",
                        )
                        Spacer(Modifier.height(gap))
                    }
                }
            }
            val motion = MaterialTheme.motionScheme
            AnimatedVisibility(
                visible = selecting,
                modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding()
                    .padding(bottom = FloatingToolbarDefaults.ScreenOffset),
                enter = slideInVertically(motion.defaultSpatialSpec()) { it } + fadeIn(motion.defaultEffectsSpec()),
                exit = slideOutVertically(motion.fastSpatialSpec()) { it } + fadeOut(motion.fastEffectsSpec()),
            ) {
                val chosen = list.filter { it.platform in selected }
                SelectionToolbar(
                    canEnable = chosen.any { it.meta.disabled },
                    canDisable = chosen.any { !it.meta.disabled },
                    canUpdate = !viewModel.busy && chosen.any { it.info.srcUrl != null },
                    canUninstall = !viewModel.busy && chosen.isNotEmpty(),
                    onEnable = { viewModel.setEnabled(selected, true); stopSelecting() },
                    onDisable = { viewModel.setEnabled(selected, false); stopSelecting() },
                    onUpdate = { viewModel.update(selected); stopSelecting() },
                    onUninstall = { confirmUninstall = true },
                )
            }
        }
    }

    if (jobSheet && job != null) InstallJobSheet(job, onDismiss = viewModel::dismissJob)
    if (showInstall) InstallSheet(
        onDismiss = { showInstall = false },
        onFile = { showInstall = false; pickFiles.launch(arrayOf("*/*")) },
        onLink = { showInstall = false; showLink = true },
    )
    if (showLink) LinkDialog(R.string.plugin_from_link, R.string.plugin_install, { showLink = false }) {
        showLink = false
        viewModel.installLink(it)
    }
    find(menuFor)?.let { plugin ->
        PluginMenu(
            plugin,
            onDismiss = { menuFor = null },
            onSettings = { menuFor = null; variablesFor = plugin.platform },
            onAlternative = { menuFor = null; alternativeFor = plugin.platform },
            onUpdate = { menuFor = null; viewModel.update(plugin.platform) },
            onAbout = { menuFor = null; aboutFor = plugin.platform },
            onCopy = {
                menuFor = null
                plugin.info.srcUrl?.let { url ->
                    context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText(plugin.platform, url))
                    viewModel.linkCopied()
                }
            },
            onUninstall = { menuFor = null; uninstallFor = plugin.platform },
            busy = viewModel.busy,
        )
    }
    find(variablesFor)?.let { plugin ->
        VariablesDialog(plugin, { variablesFor = null }) { values ->
            variablesFor = null
            viewModel.setVariables(plugin.platform, values)
        }
    }
    find(alternativeFor)?.let { plugin ->
        AlternativeSheet(
            plugin,
            list.filter { it.platform != plugin.platform && it.info.usable && "getMediaSource" in it.info.methods },
            onDismiss = { alternativeFor = null },
        ) {
            alternativeFor = null
            viewModel.setAlternative(plugin.platform, it)
        }
    }
    find(aboutFor)?.let { plugin ->
        XmAlertDialog(
            onDismissRequest = { aboutFor = null },
            title = { Text(plugin.platform) },
            text = { Text(plugin.info.description.orEmpty()) },
            confirmButton = { TextButton(onClick = { aboutFor = null }) { Text(stringResource(R.string.action_close)) } },
        )
    }
    find(uninstallFor)?.let { plugin ->
        XmAlertDialog(
            onDismissRequest = { uninstallFor = null },
            title = { Text(stringResource(R.string.plugin_uninstall_title, plugin.platform)) },
            confirmButton = {
                TextButton(onClick = { uninstallFor = null; viewModel.uninstall(plugin.platform) }) {
                    Text(stringResource(R.string.plugin_uninstall), color = scheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { uninstallFor = null }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
    if (confirmUninstall) {
        val count = selected.size
        XmAlertDialog(
            onDismissRequest = { confirmUninstall = false },
            title = { Text(pluralStringResource(R.plurals.plugin_uninstall_count, count, count)) },
            confirmButton = {
                TextButton(onClick = { confirmUninstall = false; viewModel.uninstall(selected); stopSelecting() }) {
                    Text(stringResource(R.string.plugin_uninstall), color = scheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { confirmUninstall = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
    if (showSubscriptions) SubscriptionsSheet(
        subscriptions,
        busy = viewModel.busy,
        onDismiss = { showSubscriptions = false },
        onChange = viewModel::setSubscriptions,
        onUpdate = { showSubscriptions = false; viewModel.updateSubscriptions() },
    )
}

@Composable
private fun PluginsEmpty(modifier: Modifier = Modifier, onInstall: () -> Unit) {
    EmptyState(
        text = stringResource(R.string.plugins_empty),
        modifier = modifier,
        icon = XmIcons.Outlined.Extension,
        actionLabel = stringResource(R.string.plugin_install),
        onAction = onInstall,
    )
}

/** A plugin spliced card row: neutral surface, 36dp tone badge, clean metadata, and [XmSwitch] or selection check box. */
@Composable
private fun PluginRow(
    plugin: InstalledPlugin,
    shape: Shape,
    selecting: Boolean,
    selected: Boolean,
    onOpen: () -> Unit,
    onSelect: (Boolean) -> Unit,
    onLongClick: (() -> Unit)?,
    onToggle: (Boolean) -> Unit,
) {
    val palette = rememberSettingsSplicedPalette()
    val scheme = MaterialTheme.colorScheme
    val error = plugin.info.error ?: if (plugin.info.usable) null else PluginErrorReason.CannotParse
    val rowBg = animateUiColor(
        if (selecting && selected) scheme.primaryContainer.copy(alpha = 0.55f) else palette.cardSurface,
        "pluginCardBg",
    )
    val tone = when {
        error != null -> SettingsTone.Danger
        !plugin.meta.disabled -> SettingsTone.Music
        else -> SettingsTone.Neutral
    }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = shape,
        color = rowBg,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .quietClickable(
                    role = if (selecting) Role.Checkbox else Role.Button,
                    onClick = if (selecting) ({ onSelect(!selected) }) else onOpen,
                    onLongClick = onLongClick,
                )
                .heightIn(min = PluginRowHeight)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SettingsToneBadge(icon = XmIcons.Outlined.Extension, tone = tone)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    plugin.platform,
                    fontSize = 15.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.Medium,
                    color = scheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (error != null) {
                    Text(
                        stringResource(errorText(error)),
                        fontSize = 12.5.sp,
                        lineHeight = 17.sp,
                        color = scheme.error,
                        maxLines = 1,
                    )
                } else {
                    pluginMeta(plugin)?.let {
                        Text(
                            it,
                            fontSize = 12.5.sp,
                            lineHeight = 17.sp,
                            color = scheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            XmSwap(selecting) { picking ->
                when {
                    picking -> Checkbox(checked = selected, onCheckedChange = null)
                    error == null -> XmSwitch(checked = !plugin.meta.disabled, onCheckedChange = onToggle)
                }
            }
        }
    }
}

private val SelectionToolbarSpace = 112.dp

/** What can be done to the selected plugins at once, floating above the list. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SelectionToolbar(
    canEnable: Boolean,
    canDisable: Boolean,
    canUpdate: Boolean,
    canUninstall: Boolean,
    onEnable: () -> Unit,
    onDisable: () -> Unit,
    onUpdate: () -> Unit,
    onUninstall: () -> Unit,
) {
    HorizontalFloatingToolbar(expanded = true, colors = FloatingToolbarDefaults.vibrantFloatingToolbarColors()) {
        ToolbarAction(R.string.plugin_enable, XmIcons.Outlined.ToggleOn, canEnable, onEnable)
        ToolbarAction(R.string.plugin_disable, XmIcons.Outlined.ToggleOff, canDisable, onDisable)
        ToolbarAction(R.string.plugin_update, XmIcons.Outlined.Refresh, canUpdate, onUpdate)
        ToolbarAction(R.string.plugin_uninstall, XmIcons.Outlined.Delete, canUninstall, onUninstall)
    }
}

/** Version and author, the one quiet line under a plugin's name. */
@Composable
private fun pluginMeta(plugin: InstalledPlugin): String? = listOfNotNull(
    plugin.info.version?.takeIf { it.isNotBlank() }?.let { stringResource(R.string.plugin_version, it) },
    plugin.info.author?.takeIf { it.isNotBlank() },
).joinToString(" · ").ifEmpty { null }

@StringRes
private fun errorText(reason: PluginErrorReason) = when (reason) {
    PluginErrorReason.CannotParse -> R.string.plugin_error_parse
    PluginErrorReason.VersionNotMatch -> R.string.plugin_error_version
}

/** Rows that move under the finger once their handle is dragged; the new order is kept until 完成. */
@Composable
private fun SortList(plugins: List<InstalledPlugin>, navBottom: androidx.compose.ui.unit.Dp, onOrder: (List<String>) -> Unit) {
    val rowPx = with(LocalDensity.current) { PluginRowHeight.toPx() }
    val haptics = LocalHapticFeedback.current
    val palette = rememberSettingsSplicedPalette()
    var dragging by remember { mutableStateOf<String?>(null) }
    var offset by remember { mutableFloatStateOf(0f) }
    val current by rememberUpdatedState(plugins)
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = XmLayout.PagePadding, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(2.5.dp),
    ) {
        plugins.forEachIndexed { index, plugin ->
            key(plugin.platform) {
                val active = dragging == plugin.platform
                Surface(
                    color = if (active) palette.raisedSurface else palette.cardSurface,
                    shape = splicedItemShape(index, plugins.size),
                    modifier = Modifier
                        .zIndex(if (active) 1f else 0f)
                        .graphicsLayer { translationY = if (active) offset else 0f }
                        .then(if (active) Modifier.shadow(6.dp, splicedItemShape(index, plugins.size)) else Modifier),
                ) {
                    Row(
                        Modifier.fillMaxWidth().height(PluginRowHeight).padding(start = 14.dp, end = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        SettingsToneBadge(icon = XmIcons.Outlined.Extension, tone = SettingsTone.Neutral)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                plugin.platform,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            pluginMeta(plugin)?.let {
                                Text(it, fontSize = 12.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                            }
                        }
                        Box(
                            Modifier.size(48.dp).pointerInput(plugin.platform) {
                                detectVerticalDragGestures(
                                    onDragStart = { dragging = plugin.platform; offset = 0f; haptics.performHapticFeedback(HapticFeedbackType.LongPress) },
                                    onDragEnd = { dragging = null; offset = 0f },
                                    onDragCancel = { dragging = null; offset = 0f },
                                ) { change, amount ->
                                    change.consume()
                                    offset += amount
                                    val names = current.map { it.platform }
                                    val at = names.indexOf(plugin.platform)
                                    val target = when {
                                        offset > rowPx / 2 && at < names.lastIndex -> at + 1
                                        offset < -rowPx / 2 && at > 0 -> at - 1
                                        else -> at
                                    }
                                    if (target != at) {
                                        offset -= (target - at) * rowPx
                                        onOrder(names.toMutableList().apply { add(target, removeAt(at)) })
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                }
                            },
                            contentAlignment = Alignment.Center,
                        ) { Icon(XmIcons.Outlined.DragHandle, stringResource(R.string.plugin_sort)) }
                    }
                }
            }
        }
        Spacer(Modifier.height(20.dp + navBottom))
    }
}

@Composable
private fun InstallSheet(onDismiss: () -> Unit, onFile: () -> Unit, onLink: () -> Unit) {
    FloatingSheet(onDismiss = onDismiss, verticalSpacing = 12.dp) { dismiss ->
        FloatingSheetHeader(title = stringResource(R.string.plugin_install), onDismiss = dismiss)
        Surface(shape = RoundedCornerShape(18.dp), color = sheetRaisedSurfaceColor()) {
            Column(Modifier.fillMaxWidth()) {
                SheetActionRow(R.string.plugin_from_file, XmIcons.Outlined.FileOpen) { dismiss(); onFile() }
                MediaHairlineDivider(startIndent = 48.dp, endIndent = 14.dp)
                SheetActionRow(R.string.plugin_from_link, XmIcons.Outlined.Language) { dismiss(); onLink() }
            }
        }
    }
}

@Composable
private fun PluginMenu(
    plugin: InstalledPlugin,
    onDismiss: () -> Unit,
    onSettings: () -> Unit,
    onAlternative: () -> Unit,
    onUpdate: () -> Unit,
    onAbout: () -> Unit,
    onCopy: () -> Unit,
    onUninstall: () -> Unit,
    busy: Boolean,
) {
    val usable = plugin.info.usable
    val actions = buildList {
        if (usable && plugin.info.variables.isNotEmpty()) add(Triple(R.string.plugin_settings, XmIcons.Outlined.Tune, true to onSettings))
        if (usable && "getMediaSource" in plugin.info.methods) add(Triple(R.string.plugin_alternative, XmIcons.Outlined.SwapVert, true to onAlternative))
        if (plugin.info.srcUrl != null) {
            add(Triple(R.string.plugin_update, XmIcons.Outlined.Refresh, (!busy) to onUpdate))
            add(Triple(R.string.plugin_copy_link, XmIcons.Outlined.Language, true to onCopy))
        }
        if (!plugin.info.description.isNullOrBlank()) add(Triple(R.string.plugin_about, XmIcons.Outlined.AutoAwesome, true to onAbout))
        add(Triple(R.string.plugin_uninstall, XmIcons.Outlined.Delete, true to onUninstall))
    }
    FloatingSheet(onDismiss = onDismiss, verticalSpacing = 12.dp) { dismiss ->
        FloatingSheetHeader(
            title = plugin.platform,
            supporting = pluginMeta(plugin),
            onDismiss = dismiss,
        )
        Surface(shape = RoundedCornerShape(18.dp), color = sheetRaisedSurfaceColor()) {
            Column(Modifier.fillMaxWidth()) {
                actions.forEachIndexed { index, (labelRes, icon, pair) ->
                    if (index > 0) MediaHairlineDivider(startIndent = 48.dp, endIndent = 14.dp)
                    val (enabled, action) = pair
                    SheetActionRow(
                        label = labelRes,
                        icon = icon,
                        enabled = enabled,
                        danger = labelRes == R.string.plugin_uninstall,
                        onClick = action,
                    )
                }
            }
        }
    }
}

@Composable
private fun SheetActionRow(
    @StringRes label: Int,
    icon: ImageVector,
    enabled: Boolean = true,
    danger: Boolean = false,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val fg = when {
        !enabled -> scheme.onSurfaceVariant.copy(alpha = 0.38f)
        danger -> scheme.error
        else -> scheme.onSurface
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .quietClickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .heightIn(min = 50.dp)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp), tint = if (danger || !enabled) fg else scheme.onSurfaceVariant)
        Text(
            stringResource(label),
            style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp),
            fontWeight = FontWeight.Medium,
            color = fg,
        )
    }
}

/** Progress of a batch with a bar and the plugin it is at, then what each one came to, failures first. */
@Composable
private fun InstallJobSheet(job: InstallJob, onDismiss: () -> Unit) {
    val running by rememberUpdatedState(job.running)
    val state = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        confirmValueChange = { it != SheetValue.Hidden || !running },
    )
    val resources = LocalContext.current.resources
    val scheme = MaterialTheme.colorScheme
    FloatingSheet(
        onDismiss = onDismiss,
        sheetState = state,
        verticalSpacing = 12.dp,
    ) { dismiss ->
        val results = job.results
        if (results == null) {
            FloatingSheetHeader(
                title = stringResource(if (job.update) R.string.plugin_updating else R.string.plugin_installing),
                onDismiss = null,
                action = {
                    Text(
                        stringResource(R.string.plugin_progress, (job.done + 1).coerceAtMost(job.total), job.total),
                        style = MaterialTheme.typography.labelLarge.tabular(),
                        color = scheme.onSurfaceVariant,
                    )
                },
            )
            val progress by animateFloatAsState(
                job.done.toFloat() / job.total.coerceAtLeast(1),
                MaterialTheme.motionScheme.defaultEffectsSpec(),
                label = "installProgress",
            )
            LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth().height(4.dp))
            Text(
                job.current?.let(::linkName).orEmpty(),
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        } else {
            FloatingSheetHeader(title = installSummary(resources, results), onDismiss = dismiss)
            Surface(shape = RoundedCornerShape(18.dp), color = sheetRaisedSurfaceColor()) {
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 360.dp)) {
                    val sorted = results.sortedBy { it !is InstallResult.Failed }
                    items(sorted.size) { index ->
                        if (index > 0) MediaHairlineDivider(startIndent = 14.dp, endIndent = 14.dp)
                        InstallResultRow(sorted[index], job.update)
                    }
                }
            }
            Button(
                onClick = dismiss,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
            ) { Text(stringResource(R.string.plugin_done)) }
        }
    }
}

@Composable
private fun InstallResultRow(result: InstallResult, update: Boolean) {
    val failed = result is InstallResult.Failed
    val scheme = MaterialTheme.colorScheme
    val name = when (result) {
        is InstallResult.Installed -> result.platform
        is InstallResult.AlreadyInstalled -> result.platform
        is InstallResult.Failed -> linkName(result.source)
    }
    val detail = when (result) {
        is InstallResult.Installed -> result.version?.let { stringResource(R.string.plugin_version, it) }
        is InstallResult.AlreadyInstalled -> stringResource(if (update) R.string.plugin_result_latest else R.string.plugin_result_already)
        is InstallResult.Failed -> stringResource(failureText(result.reason))
    }
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (failed) {
            Icon(XmIcons.Outlined.ErrorOutline, contentDescription = null, modifier = Modifier.size(20.dp), tint = scheme.error)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(name, fontSize = 14.5.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (detail != null) {
                Text(
                    detail,
                    fontSize = 12.sp,
                    color = if (failed) scheme.error else scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** Starts empty: the user brings their own link. */
@Composable
private fun LinkDialog(@StringRes title: Int, @StringRes confirm: Int, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    XmAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(title)) },
        text = {
            XmTextField(
                text, { text = it }, Modifier.fillMaxWidth().focusRequester(focus),
                placeholder = stringResource(R.string.plugin_link_hint),
                leadingIcon = XmIcons.Outlined.Link,
                keyboardType = KeyboardType.Uri,
                imeAction = ImeAction.Done,
                onImeAction = { if (text.isNotBlank()) onConfirm(text.trim()) },
            )
            LaunchedEffect(Unit) { focus.requestFocus() }
        },
        confirmButton = { TextButton(onClick = { onConfirm(text.trim()) }, enabled = text.isNotBlank()) { Text(stringResource(confirm)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

/** One field per user variable the plugin declares, filled with what was saved. */
@Composable
private fun VariablesDialog(plugin: InstalledPlugin, onDismiss: () -> Unit, onSave: (Map<String, String>) -> Unit) {
    val values = remember(plugin.platform) {
        mutableStateMapOf<String, String>().apply { plugin.info.variables.forEach { put(it.key, plugin.meta.variables[it.key].orEmpty()) } }
    }
    XmAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.plugin_settings)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                plugin.info.variables.forEach { variable ->
                    XmTextField(
                        values[variable.key].orEmpty(), { values[variable.key] = it }, Modifier.fillMaxWidth(),
                        label = variable.name?.takeIf { it.isNotBlank() } ?: variable.key,
                        placeholder = variable.hint?.takeIf { it.isNotBlank() },
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(values.toMap().filterValues { it.isNotEmpty() }) }) { Text(stringResource(R.string.plugin_save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

@Composable
private fun AlternativeSheet(plugin: InstalledPlugin, candidates: List<InstalledPlugin>, onDismiss: () -> Unit, onPick: (String?) -> Unit) {
    val noneLabel = stringResource(R.string.plugin_alternative_none)
    SettingsChoiceDialog(
        title = stringResource(R.string.plugin_alternative),
        options = (listOf<String?>(null) + candidates.map { it.platform }).map { name ->
            SettingsChoiceOption(value = name, label = name ?: noneLabel)
        },
        selected = plugin.meta.alternative,
        onSelect = onPick,
        onDismiss = onDismiss,
    )
}

@Composable
private fun SubscriptionsSheet(
    subscriptions: List<PluginSubscription>,
    busy: Boolean,
    onDismiss: () -> Unit,
    onChange: (List<PluginSubscription>) -> Unit,
    onUpdate: () -> Unit,
) {
    var adding by rememberSaveable { mutableStateOf(false) }
    val scheme = MaterialTheme.colorScheme
    FloatingSheet(onDismiss = onDismiss, verticalSpacing = 12.dp) { dismiss ->
        FloatingSheetHeader(
            title = stringResource(R.string.plugin_subscriptions),
            onDismiss = dismiss,
            action = {
                SettingsPillButton(
                    label = stringResource(R.string.subscription_add),
                    neutral = true,
                    onClick = { adding = true },
                )
            },
        )
        if (subscriptions.isEmpty()) {
            Box(Modifier.fillMaxWidth().padding(vertical = 20.dp), contentAlignment = Alignment.Center) {
                Text(stringResource(R.string.subscription_empty), color = scheme.onSurfaceVariant)
            }
        } else {
            Surface(shape = RoundedCornerShape(18.dp), color = sheetRaisedSurfaceColor()) {
                Column(Modifier.fillMaxWidth()) {
                    subscriptions.forEachIndexed { index, subscription ->
                        if (index > 0) MediaHairlineDivider(startIndent = 14.dp, endIndent = 14.dp)
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    subscription.name.ifBlank { subscription.url },
                                    fontSize = 14.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (subscription.name.isNotBlank()) {
                                    Text(
                                        subscription.url,
                                        fontSize = 12.sp,
                                        color = scheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            IconButton(onClick = { onChange(subscriptions - subscription) }) {
                                Icon(XmIcons.Outlined.Delete, stringResource(R.string.plugin_uninstall), tint = scheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
            Button(
                onClick = onUpdate,
                enabled = !busy,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
            ) { Text(stringResource(R.string.subscription_update)) }
        }
    }
    if (adding) SubscriptionDialog({ adding = false }) { added ->
        adding = false
        onChange(subscriptions + added)
    }
}

@Composable
private fun SubscriptionDialog(onDismiss: () -> Unit, onAdd: (PluginSubscription) -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    var url by rememberSaveable { mutableStateOf("") }
    XmAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.subscription_add)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                XmTextField(name, { name = it }, Modifier.fillMaxWidth(), label = stringResource(R.string.subscription_name), imeAction = ImeAction.Next)
                XmTextField(
                    url, { url = it }, Modifier.fillMaxWidth(),
                    label = stringResource(R.string.plugin_link_hint), leadingIcon = XmIcons.Outlined.Link, keyboardType = KeyboardType.Uri,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onAdd(PluginSubscription(name.trim(), url.trim())) }, enabled = url.isNotBlank()) {
                Text(stringResource(R.string.plugin_save))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}
