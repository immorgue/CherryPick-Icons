package com.cosmod.launcherglass.ui

import android.content.res.Configuration
import android.graphics.drawable.Drawable
import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.cosmod.launcherglass.R
import io.github.suqi8.coui.kmp.basic.*
import io.github.suqi8.coui.kmp.blur.LayerBackdrop
import io.github.suqi8.coui.kmp.blur.ViewBlurStyle
import io.github.suqi8.coui.kmp.blur.blur
import io.github.suqi8.coui.kmp.blur.couiViewBlur
import io.github.suqi8.coui.kmp.blur.drawBackdrop
import io.github.suqi8.coui.kmp.blur.layerBackdrop
import io.github.suqi8.coui.kmp.blur.rememberLayerBackdrop
import io.github.suqi8.coui.kmp.effect.LocalMaterialBackdrop
import io.github.suqi8.coui.kmp.effect.MaterialBackdropProvider
import io.github.suqi8.coui.kmp.layout.DialogButtonBar
import io.github.suqi8.coui.kmp.layout.DialogButtonBarAction
import io.github.suqi8.coui.kmp.overlay.OverlayDialog
import io.github.suqi8.coui.kmp.theme.COUITheme
import io.github.suqi8.coui.kmp.theme.darkColorScheme
import io.github.suqi8.coui.kmp.theme.lightColorScheme
import java.util.Locale
import kotlin.math.roundToInt

internal data class LauncherApp(val packageName: String, val label: String, val icon: Drawable?)
internal enum class IconListDialog { Reset, Preset }

internal class AppIconListState {
    var editing by mutableStateOf(false)
    var searching by mutableStateOf(false)
    var query by mutableStateOf("")
    var selected by mutableStateOf(emptySet<String>())
    var apps by mutableStateOf<List<LauncherApp>?>(null)
    var failed by mutableStateOf(false)
    var configured by mutableStateOf(emptySet<String>())
    var dialog by mutableStateOf<IconListDialog?>(null)
    var scroll = LazyListState()
    var editorSource: Rect? = null

    fun setSearch(open: Boolean) {
        searching = open
        if (!open) query = ""
    }

    fun setEdit(open: Boolean) {
        editing = open
        selected = emptySet()
    }
}

@Composable
internal fun AppIconList(state: AppIconListState, edgeToEdge: Boolean, presetIsDefault: Boolean,
    onBack: () -> Unit, onOpen: (LauncherApp) -> Unit, onReset: (Set<String>) -> Unit,
    onApplyPreset: () -> Unit) {
    val dark = LocalConfiguration.current.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
    val backdrop = rememberLayerBackdrop()
    val toolbarBackdrop = rememberLayerBackdrop()
    val provider = remember(toolbarBackdrop) {
        if (Build.VERSION.SDK_INT < 33) null else MaterialBackdropProvider { spec, shape ->
            Modifier.couiViewBlur(toolbarBackdrop, ViewBlurStyle(spec.blurRadiusPx, spec.layer1, spec.mode1,
                spec.layer2, spec.mode2), shape)
        }
    }
    COUITheme(colors = if (edgeToEdge) com.cosmod.launcherglass.ui.kbe.rememberSettingsColorScheme(dark)
        else if (dark) darkColorScheme() else lightColorScheme()) {
        Scaffold(contentWindowInsets = WindowInsets(0, 0, 0, 0)) {
            CompositionLocalProvider(LocalMaterialBackdrop provides provider) {
                AppIconListContent(state, edgeToEdge, presetIsDefault, backdrop, toolbarBackdrop, onBack, onOpen, onReset, onApplyPreset)
            }
        }
    }
}

@Composable
private fun AppIconListContent(state: AppIconListState, edgeToEdge: Boolean, presetIsDefault: Boolean,
    backdrop: LayerBackdrop, toolbarBackdrop: LayerBackdrop,
    onBack: () -> Unit, onOpen: (LauncherApp) -> Unit, onReset: (Set<String>) -> Unit,
    onApplyPreset: () -> Unit) {
    val apps = state.apps.orEmpty()
    val searching = state.searching
    val editing = state.editing
    val statusBar = WindowInsets.statusBars
    val density = LocalDensity.current
    val statusTop = with(density) { statusBar.getTop(this).toDp() }
    val top = if (edgeToEdge) statusTop else 0.dp
    val cancel = stringResource(R.string.ui_cancel)
    val keyboard = LocalSoftwareKeyboardController.current
    val searchMotion = rememberTopAppBarSearchState(active = searching)
    val titleOpacity by animateFloatAsState(if (searching) 0f else 1f, SearchBarDefaults.LiftAnimationSpec,
        label = "Search toolbar title")
    var outgoingQuery by remember { mutableStateOf(state.query) }
    var toolbarHeight by remember { mutableStateOf(56.dp) }
    var searchHeight by remember { mutableStateOf(52.dp) }
    val editProgress by animateFloatAsState(if (editing) 1f else 0f, tween(260), label = "App icon editing")
    val toolbarPixels = with(density) { toolbarHeight.roundToPx().coerceAtLeast(1) }
    val titleScroll by remember(state.scroll, toolbarPixels) {
        derivedStateOf {
            if (state.scroll.firstVisibleItemIndex == 0)
                state.scroll.firstVisibleItemScrollOffset.coerceIn(0, toolbarPixels)
            else toolbarPixels
        }
    }
    val toolbarOffset = (titleScroll * (1f - editProgress)).roundToInt()
    val toolbarVisible = 1f - toolbarOffset.toFloat() / toolbarPixels
    val resultsTop = top + searchHeight + 16.dp
    val visibleSearchHeight = searchHeight * (1f - editProgress)
    val chromeBottom = top + visibleSearchHeight + toolbarHeight * toolbarVisible * titleOpacity
    fun setSearch(open: Boolean) {
        if (!open) keyboard?.hide()
        state.setSearch(open)
    }

    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().layerBackdrop(toolbarBackdrop)) {
            Box(Modifier.fillMaxSize().layerBackdrop(backdrop).background(COUITheme.colorScheme.backgroundWithCard)) {
                if (searchMotion.isContentVisible) {
                    val listPadding = 16.dp + 60.dp * editProgress
                    val modifier = Modifier.fillMaxSize().then(if (edgeToEdge) Modifier.navigationBarsPadding() else Modifier)
                    when {
                        apps.isNotEmpty() -> IconRows(apps, state, onOpen, modifier.topAppBarSearchContent(searchMotion),
                            top, listPadding, state.scroll,
                            header = toolbarHeight to (visibleSearchHeight + 4.dp * (1f - editProgress)))
                        else -> Text(stringResource(when {
                            state.failed -> R.string.ui_app_icons_unavailable
                            state.apps == null -> R.string.ui_app_icons_loading
                            else -> R.string.ui_app_icons_empty
                        }), Modifier.padding(start = 16.dp, top = top + toolbarHeight + visibleSearchHeight + 16.dp))
                    }
                }

                val query = (if (searching) state.query else outgoingQuery).trim()
                if (searchMotion.isResultsVisible && query.isNotEmpty()) {
                    val results = remember(apps, query) {
                        apps.filter { it.label.contains(query, true) || it.packageName.contains(query, true) }
                    }
                    val modifier = Modifier.fillMaxSize().topAppBarSearchResults(searchMotion).imePadding()
                        .then(if (edgeToEdge) Modifier.navigationBarsPadding() else Modifier)
                    val resultsScroll = remember { LazyListState() }
                    LaunchedEffect(query) { resultsScroll.scrollToItem(0) }
                    if (results.isEmpty()) Text(stringResource(R.string.ui_app_icons_no_results),
                        modifier.padding(top = resultsTop + 12.dp).wrapContentWidth(Alignment.CenterHorizontally),
                        color = COUITheme.colorScheme.labelSecondaryVariant)
                    else IconRows(results, state, { if (searching) { keyboard?.hide(); onOpen(it) } }, modifier, resultsTop, 16.dp,
                        resultsScroll, query)
                }
            }

            AppIconScrollEdge(backdrop, chromeBottom)
        }

        Column(Modifier.consumeWindowInsets(statusBar.only(WindowInsetsSides.Top))) {
            Spacer(Modifier.height(top))
            Crossfade(targetState = editing, animationSpec = tween(240), label = "App icon toolbar",
                modifier = Modifier.onSizeChanged { toolbarHeight = with(density) { it.height.toDp() } }
                    .graphicsLayer {
                        translationY = -toolbarOffset.toFloat()
                        alpha = titleOpacity * toolbarVisible
                    }) { editToolbar ->
                val interactive = editToolbar == editing && !searching && toolbarVisible > .25f
                SmallTopAppBar(
                    title = if (editToolbar) stringResource(R.string.ui_app_icons_selected_count, state.selected.size)
                        else stringResource(R.string.ui_desktop_app_icons),
                    color = Color.Transparent,
                    showDivider = false,
                    defaultWindowInsetsPadding = false,
                    centerTitle = editToolbar,
                    navigationIcon = {
                        if (editToolbar) ToolbarTextButton(text = cancel, enabled = interactive,
                            onClick = { state.setEdit(false) })
                        else IconButton(onClick = onBack, enabled = interactive, material = true) {
                            Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = stringResource(R.string.ui_back))
                        }
                    },
                    actions = {
                        if (editToolbar) {
                            val allSelected = apps.isNotEmpty() && state.selected.size == apps.size
                            ToolbarTextButton(text = stringResource(if (allSelected) R.string.ui_app_icons_select_none
                                else R.string.ui_app_icons_select_all), enabled = interactive && apps.isNotEmpty(), onClick = {
                                state.selected = if (allSelected) emptySet() else apps.mapTo(mutableSetOf()) { it.packageName }
                            })
                        } else ToolbarTextButton(text = stringResource(R.string.ui_app_icons_edit),
                            enabled = interactive, onClick = { state.setEdit(true) })
                    }
                )
            }
            AnimatedVisibility(visible = !editing,
                enter = fadeIn(tween(240)) + expandVertically(tween(260), expandFrom = Alignment.Top),
                exit = fadeOut(tween(160)) + shrinkVertically(tween(260), shrinkTowards = Alignment.Top)) {
                SearchBar(
                    modifier = Modifier.offset { IntOffset(0, -toolbarOffset) }
                        .onSizeChanged { searchHeight = with(density) { it.height.toDp() } }
                        .searchBarLift(expanded = searching, targetTop = statusTop),
                    inputField = {
                        InputField(query = state.query, onQueryChange = {
                            state.query = it
                            if (state.searching) outgoingQuery = it
                        },
                            enabled = !editing,
                            onSearch = { keyboard?.hide() }, expanded = searching, onExpandedChange = ::setSearch,
                            material = true, label = stringResource(R.string.ui_app_icons_search))
                    },
                    expanded = searching, onExpandedChange = ::setSearch,
                    outsideEndAction = { CancelButton(text = cancel, onClick = { setSearch(false) }) }
                ) {}
            }
        }

        AnimatedVisibility(visible = editing, modifier = Modifier.align(Alignment.BottomCenter),
            enter = fadeIn(tween(240)) + slideInVertically(tween(260)) { it / 2 },
            exit = fadeOut(tween(180)) + slideOutVertically(tween(260)) { it / 2 }) {
            Row(Modifier.fillMaxWidth().then(if (edgeToEdge) Modifier.navigationBarsPadding() else Modifier).padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(text = stringResource(R.string.ui_app_icons_reset_selected),
                    onClick = { state.dialog = IconListDialog.Reset }, modifier = Modifier.weight(1f),
                    enabled = editing && state.selected.any(state.configured::contains))
                IconButton(onClick = { state.dialog = IconListDialog.Preset }, enabled = editing, material = true) {
                    Icon(painterResource(R.drawable.ic_app_icon_preset), contentDescription = stringResource(R.string.ui_app_icons_community_preset))
                }
            }
        }
    }

    val preset = state.dialog == IconListDialog.Preset
    OverlayDialog(show = state.dialog != null, onDismissRequest = { state.dialog = null },
        title = stringResource(if (preset) R.string.ui_app_icons_preset_title else R.string.ui_app_icons_reset_selected),
        summary = stringResource(if (preset && presetIsDefault) R.string.ui_app_icons_preset_default_message
            else if (preset) R.string.ui_app_icons_preset_message else R.string.ui_app_icons_reset_confirm)) {
        DialogButtonBar(
            negative = DialogButtonBarAction(text = cancel, onClick = { state.dialog = null }),
            positive = DialogButtonBarAction(text = stringResource(if (preset) R.string.ui_app_icons_apply else R.string.ui_reset),
                onClick = {
                    state.dialog = null
                    if (preset) onApplyPreset() else {
                        onReset(state.selected)
                        state.setEdit(false)
                    }
                })
        )
    }
}

@Composable
private fun AppIconScrollEdge(backdrop: LayerBackdrop, chromeBottom: Dp) {
    val radius = with(LocalDensity.current) { 26.dp.toPx() }
    val blur = if (Build.VERSION.SDK_INT >= 31) Modifier.drawBackdrop(backdrop = backdrop,
        shape = { RectangleShape }, effects = { blur(radius) }, highlight = { null }) else Modifier
    Box(Modifier.fillMaxWidth().height(chromeBottom + 24.dp)
        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithCache {
            val fadeStart = (chromeBottom - 8.dp).toPx().coerceAtLeast(0f)
            val mask = Brush.verticalGradient(0f to Color.White, .35f to Color.White.copy(alpha = .84f),
                .75f to Color.White.copy(alpha = .20f), 1f to Color.Transparent,
                startY = fadeStart, endY = size.height)
            onDrawWithContent {
                drawContent()
                drawRect(mask, blendMode = BlendMode.DstIn)
            }
        }
        .then(blur))
}

@Composable
private fun IconRows(apps: List<LauncherApp>, state: AppIconListState, onOpen: (LauncherApp) -> Unit,
    modifier: Modifier, top: Dp, bottom: Dp,
    scroll: LazyListState, query: String = "", header: Pair<Dp, Dp>? = null) {
    val isSearch = query.isNotEmpty()
    val groups = remember(apps, isSearch) {
        if (!isSearch) apps.groupBy { it.label.take(1).uppercase(Locale.ROOT) }.values.flatMap { it.chunked(8) }
        else apps.chunked(8)
    }
    LazyColumn(modifier = modifier, state = scroll,
        contentPadding = PaddingValues(start = 16.dp, top = top, end = 16.dp, bottom = bottom),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (header != null) {
            item(key = "app-icon-toolbar") { Spacer(Modifier.height((header.first - 12.dp).coerceAtLeast(0.dp))) }
            stickyHeader(key = "app-icon-search") { Spacer(Modifier.height(header.second)) }
        }
        itemsIndexed(groups, key = { _, group -> group.first().packageName }) { _, group ->
            Card(insideMargin = PaddingValues(0.dp)) {
                CardListGroup {
                    group.forEach { app ->
                        item(key = app.packageName) { AppIconRow(app, state, onOpen, query) }
                    }
                }
            }
        }
    }
}

@Composable
private fun AppIconRow(app: LauncherApp, state: AppIconListState, onOpen: (LauncherApp) -> Unit, query: String) {
    val color = COUITheme.colorScheme.primary
    val icon: @Composable () -> Unit = {
        Canvas(Modifier.padding(end = 12.dp).size(32.dp)) {
            app.icon?.let {
                it.setBounds(0, 0, size.width.roundToInt(), size.height.roundToInt())
                it.draw(drawContext.canvas.nativeCanvas)
            }
        }
    }
    val selected = state.editing && app.packageName in state.selected
    var coordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    BasicComponent(startAction = icon, selected = selected,
        modifier = Modifier.onGloballyPositioned { coordinates = it }, onClick = {
        if (state.editing) {
            state.selected = if (selected) state.selected - app.packageName else state.selected + app.packageName
        } else {
            state.editorSource = coordinates?.takeIf { it.isAttached }?.boundsInWindow()
            onOpen(app)
        }
    }, endActions = {
        Crossfade(targetState = state.editing, animationSpec = tween(200), label = "Icon selection") { showSelection ->
            if (showSelection) {
                Checkbox(state = ToggleableState(selected), onClick = null, style = CheckboxStyle.Shape,
                    colors = CheckboxDefaults.shapeCheckboxColors())
            } else Icon(painterResource(R.drawable.ic_app_icon_chevron), contentDescription = null,
                modifier = Modifier.size(16.dp), tint = COUITheme.colorScheme.labelSecondaryVariant)
        }
    }) {
        for ((value, primary) in listOf(app.label to true, app.packageName to false)) {
            val match = if (query.isEmpty()) -1 else value.indexOf(query, ignoreCase = true)
            val label = buildAnnotatedString {
                if (match < 0) append(value) else {
                    append(value.substring(0, match))
                    withStyle(SpanStyle(color = color)) { append(value.substring(match, match + query.length)) }
                    append(value.substring(match + query.length))
                }
            }
            Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = if (primary) COUITheme.textStyles.bodyL else COUITheme.textStyles.bodyS,
                color = if (primary) COUITheme.colorScheme.labelPrimary else COUITheme.colorScheme.labelSecondaryVariant)
        }
    }
}
