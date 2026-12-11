package com.cosmod.launcherglass.ui.kbe

import android.graphics.Rect
import android.view.View
import java.util.WeakHashMap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import kotlin.math.abs

internal enum class SnowEdge(val round: Boolean) { Card(false), ToolbarButton(true) }

internal val LocalSnowSurfaces = staticCompositionLocalOf<SnowSurfaces?> { null }
internal val LocalSnowHeader = staticCompositionLocalOf<SnowHeader?> { null }
internal val LocalSnowPageVisible = staticCompositionLocalOf { true }

internal class SnowHeader {
    var coordinates: LayoutCoordinates? = null
}

internal class SnowAnchor(val edge: SnowEdge, val header: SnowHeader?) {
    var coordinates: LayoutCoordinates? = null
    var visible = true
    var id = 0L
}

internal class SnowSurfaces : Snowfall.SurfaceSource {
    private val anchors = LinkedHashSet<SnowAnchor>()
    private var nextId = 1L
    private data class Card(val id: Long, val headerBottom: () -> Int)
    private val cards = WeakHashMap<View, Card>()
    private val location = IntArray(2)
    private val clip = Rect()

    fun trackCard(view: View, headerBottom: () -> Int) {
        cards[view] = Card(nextId++, headerBottom)
    }

    fun attach(anchor: SnowAnchor) {
        if (anchor.id == 0L) anchor.id = nextId++
        anchors.add(anchor)
    }

    fun detach(anchor: SnowAnchor) {
        anchors.remove(anchor)
    }

    override fun visit(visitor: Snowfall.SurfaceVisitor) {
        for ((view, card) in cards) {
            if (!view.isAttachedToWindow || !view.isShown || view.alpha < .95f || !view.getGlobalVisibleRect(clip)) continue
            view.getLocationInWindow(location)
            val (x, y) = location
            if (y < card.headerBottom() || clip.top > y + 2) continue
            visitor.accept(card.id, false, x.toFloat(), y.toFloat(), (x + view.width).toFloat(),
                (y + view.height).toFloat())
        }
        for (anchor in anchors) {
            if (!anchor.visible) continue
            val coordinates = anchor.coordinates?.takeIf { it.isAttached } ?: continue
            val size = coordinates.size
            if (size.width <= 0 || size.height <= 0) continue
            val origin = coordinates.localToWindow(Offset.Zero)
            val far = coordinates.localToWindow(Offset(size.width.toFloat(), size.height.toFloat()))
            if (!origin.x.isFinite() || !origin.y.isFinite() || !far.x.isFinite() || !far.y.isFinite()) continue
            val visible = coordinates.boundsInWindow()
            if (visible.width <= 0f || visible.height <= 0f || abs(visible.top - origin.y) > 2f) continue

            // A card going behind the pinned header takes its snow with it.
            val header = anchor.header?.coordinates?.takeIf { it.isAttached }
            if (!anchor.edge.round && header != null && origin.y < header.boundsInWindow().bottom) continue
            visitor.accept(anchor.id, anchor.edge.round, origin.x, origin.y, far.x, far.y)
        }
    }
}

@Composable
internal fun Modifier.snowEdge(edge: SnowEdge): Modifier {
    val surfaces = LocalSnowSurfaces.current ?: return this
    val header = LocalSnowHeader.current
    val visible = LocalSnowPageVisible.current
    val anchor = remember(edge, header) { SnowAnchor(edge, header) }
    SideEffect { anchor.visible = visible }
    DisposableEffect(surfaces, anchor) {
        surfaces.attach(anchor)
        onDispose { surfaces.detach(anchor) }
    }
    return onGloballyPositioned { anchor.coordinates = it }
}
