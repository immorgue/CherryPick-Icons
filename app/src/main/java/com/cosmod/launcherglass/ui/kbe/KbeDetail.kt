package com.cosmod.launcherglass.ui.kbe

import android.view.View
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.widget.NestedScrollView
import com.cosmod.launcherglass.ui.PinnedAppearancePreview
import io.github.suqi8.coui.kmp.basic.Icon
import io.github.suqi8.coui.kmp.basic.IconButton
import io.github.suqi8.coui.kmp.effect.LocalCOUIMaterialEffectEnabled
import io.github.suqi8.coui.kmp.theme.COUITheme
import kotlin.math.roundToInt

@Composable
internal fun KbeTheme(
    material: Boolean,
    surfaces: SnowSurfaces? = null,
    visible: Boolean = true,
    content: @Composable () -> Unit,
) {
    val scheme = rememberSettingsColorScheme()
    COUITheme(colors = scheme) {
        CompositionLocalProvider(
            LocalCouiBlurEnabled provides material,
            LocalCOUIMaterialEffectEnabled provides material,
            LocalSnowSurfaces provides surfaces,
            LocalSnowPageVisible provides visible,
            content = content,
        )
    }
}

/** Adapts the existing ordered settings bodies and previews to the source Compose scaffold. */
@Composable
internal fun KbeDetail(
    title: String,
    scroll: NestedScrollView,
    body: View,
    inset: Int,
    preview: PinnedAppearancePreview?,
    onBack: () -> Unit,
    actions: List<DetailAction>,
    onHeaderBottom: (Int) -> Unit,
    belowPreview: @Composable () -> Unit = {},
    onScroll: () -> Unit,
) {
    val previewHeight = remember(preview) { mutableIntStateOf(preview?.expandedHeight ?: 0) }
    val density = LocalDensity.current
    val wide = isWideWindow()
    CouiPageScaffold(
        title = title,
        onHeaderPositioned = { onHeaderBottom(it.boundsInWindow().bottom.toInt()) },
        onBack = onBack,
        wide = wide,
        actions = {
            actions.forEach { action ->
                IconButton(onClick = action.invoke, modifier = Modifier.snowEdge(SnowEdge.ToolbarButton)) {
                    Icon(ImageVector.vectorResource(action.icon), action.label,
                        tint = COUITheme.colorScheme.labelPrimary)
                }
            }
        },
        topBarBottomContent = {
            Column {
                if (preview != null) {
                    AndroidView(factory = { preview }, modifier = Modifier
                        .fillMaxWidth().padding(horizontal = 16.dp).padding(top = 6.dp, bottom = 8.dp)
                        .layout { measurable, constraints ->
                            val height = constraints.constrainHeight(previewHeight.intValue)
                            val child = measurable.measure(constraints.copy(minHeight = height, maxHeight = height))
                            layout(child.width, height) { child.placeRelative(0, 0) }
                        })
                }
                belowPreview()
            }
        },
    ) { chrome ->
        val state = chrome.scrollBehavior.state
        val scrollChanged by rememberUpdatedState(onScroll)
        DisposableEffect(scroll, state, preview) {
            fun update(y: Int) {
                state.heightOffset = -y.toFloat()
                state.contentOffset = -y.toFloat()
                if (preview != null) previewHeight.intValue = preview.collapse(y)
            }
            update(scroll.scrollY)
            scroll.setOnScrollChangeListener(NestedScrollView.OnScrollChangeListener { _, _, y, _, _ ->
                update(y)
                scrollChanged()
            })
            onDispose { scroll.setOnScrollChangeListener(null as NestedScrollView.OnScrollChangeListener?) }
        }
        // Resolve all three heights in one measure pass. The scroll body reserves the expanded
        // header exactly once; only the pinned chrome changes size when the list moves under it.
        AndroidView(factory = { scroll }, modifier = Modifier.fillMaxSize().layout { measurable, constraints ->
            val top = with(density) { chrome.contentPadding.calculateTopPadding().roundToPx() }
            val previewDistance = (preview?.expandedHeight ?: 0) - previewHeight.intValue
            val expandedTop = top - state.displayedHeightOffset.roundToInt() + previewDistance
            val bottom = with(density) { (chrome.contentPadding.calculateBottomPadding() + 24.dp).roundToPx() }
            if (body.paddingTop != expandedTop || body.paddingBottom != bottom) {
                body.setPadding(inset, expandedTop, inset, bottom)
            }
            val child = measurable.measure(constraints)
            layout(child.width, child.height) { child.placeRelative(0, 0) }
        })
    }
}

internal data class DetailAction(val icon: Int, val label: String, val invoke: () -> Unit)
