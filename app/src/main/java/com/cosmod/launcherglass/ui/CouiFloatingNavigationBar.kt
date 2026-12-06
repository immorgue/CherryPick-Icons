package com.cosmod.launcherglass.ui

import android.content.Context
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewTreeObserver
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.unit.dp
import io.github.suqi8.coui.kmp.basic.FloatingNavigationBar
import io.github.suqi8.coui.kmp.basic.FloatingNavigationBarItem
import io.github.suqi8.coui.kmp.basic.FloatingNavigationBarDefaults
import kotlin.math.abs
import kotlin.math.roundToInt

/** The navigation demo's catalog component inside the app's existing tab host. */
internal class CouiFloatingNavigationBar(context: Context, labels: List<String>, icons: List<Int>,
    source: (() -> View?)? = null, private val slide: ((index: Int, finished: Boolean) -> Unit)? = null,
    private val reserveDragRoom: Boolean = false,
    choose: (Int) -> Unit
) : CouiComposeControl(context, if (reserveDragRoom) OVERFLOW_HEIGHT_DP else HEIGHT_DP) {
    private val glass = source?.let {
        UiLiquidGlass(context, it, 999f, trackBackdrop = false,
            initialSurface = UiLiquidGlass.Surface.TAB_TRACK, neutralBackdrop = true)
    }
    private val backdropRevision = mutableIntStateOf(0)
    private val capsule = mutableStateOf<LayoutCoordinates?>(null)
    private var lastOrigin = Offset.Unspecified
    private var lastCorner = Offset.Unspecified
    private val trackDrag = ViewTreeObserver.OnPreDrawListener {
        capsule.value?.takeIf { it.isAttached }?.let { track ->
            val origin = track.localToScreen(Offset.Zero)
            val corner = track.localToScreen(Offset(track.size.width.toFloat(), track.size.height.toFloat()))
            if (origin.isSpecified && corner.isSpecified && (origin != lastOrigin || corner != lastCorner)) {
                lastOrigin = origin
                lastCorner = corner
                invalidateBackdrop()
            }
        }
        true
    }
    private val selected = mutableIntStateOf(0)
    private val itemCoordinates = arrayOfNulls<LayoutCoordinates>(labels.size)
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var pointer = MotionEvent.INVALID_POINTER_ID
    private var downX = 0f
    private var downY = 0f
    private var startIndex = 0
    private var slideIndex = 0
    private var dragging = false
    private var suppressNativeClick = false

    init {
        clipChildren = false
        clipToPadding = false
        content {
            val room = if (reserveDragRoom) Modifier.fillMaxSize()
                .padding(start = DRAG_SIDE_DP.dp, end = DRAG_SIDE_DP.dp,
                    top = DRAG_TOP_DP.dp, bottom = DRAG_BOTTOM_DP.dp) else Modifier
            Box(room, contentAlignment = Alignment.Center) {
                FloatingNavigationBar(
                    materialEffect = true,
                    color = if (glass == null) FloatingNavigationBarDefaults.color() else Color.Transparent,
                    backgroundModifier = if (glass != null) Modifier.onGloballyPositioned { capsule.value = it }
                        .drawBehind {
                            backdropRevision.intValue
                            if (size.width <= 0f || size.height <= 0f) return@drawBehind
                            val coordinates = capsule.value?.takeIf { it.isAttached } ?: return@drawBehind
                            val location = coordinates.localToScreen(Offset.Zero)
                            val far = coordinates.localToScreen(Offset(size.width, size.height))
                            if (location.isSpecified && far.isSpecified) drawIntoCanvas { canvas ->
                                glass.drawAt(canvas.nativeCanvas, location.x.roundToInt(), location.y.roundToInt(),
                                    size.width.roundToInt(), size.height.roundToInt(),
                                    (far.x - location.x) / size.width, (far.y - location.y) / size.height)
                            }
                        } else Modifier,
                    defaultWindowInsetsPadding = false,
                    horizontalOutSidePadding = 0.dp
                ) {
                    labels.forEachIndexed { index, label ->
                        FloatingNavigationBarItem(selected = selected.intValue == index,
                            icon = ImageVector.vectorResource(icons[index]), label = label,
                            modifier = if (slide == null) Modifier else Modifier.onGloballyPositioned {
                                itemCoordinates[index] = it
                            },
                            onClick = { if (isEnabled && !suppressNativeClick && selected.intValue != index) choose(index) })
                    }
                }
            }
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (glass != null) viewTreeObserver.addOnPreDrawListener(trackDrag)
    }

    override fun onDetachedFromWindow() {
        if (glass != null && viewTreeObserver.isAlive) viewTreeObserver.removeOnPreDrawListener(trackDrag)
        super.onDetachedFromWindow()
    }

    fun select(index: Int) { selected.intValue = index }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        val observer = slide ?: return super.dispatchTouchEvent(event)
        if (!isEnabled) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (reserveDragRoom && !containsTouch(event.rawX, event.rawY)) return false
                pointer = event.getPointerId(0)
                downX = event.x
                downY = event.y
                startIndex = selected.intValue
                slideIndex = startIndex
                dragging = false
                suppressNativeClick = false
            }
            MotionEvent.ACTION_MOVE -> {
                val index = event.findPointerIndex(pointer)
                if (index >= 0 && pointer != MotionEvent.INVALID_POINTER_ID) {
                    if (!dragging) {
                        val dx = abs(event.getX(index) - downX)
                        val dy = abs(event.getY(index) - downY)
                        if (dx > touchSlop && dx > dy) {
                            dragging = true
                            suppressNativeClick = true
                        }
                    }
                    if (dragging) {
                        val category = categoryAt(event.getRawX(index), event.getRawY(index))
                        if (category >= 0 && category != slideIndex) {
                            slideIndex = category
                            observer(category, false)
                        }
                    }
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_UP -> {
                val index = event.actionIndex
                if (event.actionMasked != MotionEvent.ACTION_POINTER_UP || event.getPointerId(index) == pointer) {
                    pointer = MotionEvent.INVALID_POINTER_ID
                    if (dragging) {
                        super.dispatchTouchEvent(event)
                        if (event.actionMasked == MotionEvent.ACTION_UP) {
                            val category = categoryAt(event.getRawX(index), event.getRawY(index))
                            observer(if (category >= 0) category else slideIndex, true)
                        } else observer(startIndex, true)
                        dragging = false
                        postOnAnimation { if (!dragging) suppressNativeClick = false }
                        return true
                    }
                }
            }
        }
        val handled = super.dispatchTouchEvent(event)
        return dragging || handled
    }

    private fun containsTouch(x: Float, y: Float): Boolean {
        val track = capsule.value?.takeIf { it.isAttached } ?: return categoryAt(x, y) >= 0
        val start = track.localToScreen(Offset.Zero)
        val end = track.localToScreen(Offset(track.size.width.toFloat(), track.size.height.toFloat()))
        return start.isSpecified && end.isSpecified && x >= start.x && x < end.x && y >= start.y && y < end.y
    }

    private fun categoryAt(x: Float, y: Float): Int = itemCoordinates.indexOfFirst { item ->
        if (item?.isAttached != true) return@indexOfFirst false
        val start = item.localToScreen(Offset.Zero)
        val end = item.localToScreen(Offset(item.size.width.toFloat(), item.size.height.toFloat()))
        start.isSpecified && end.isSpecified && x >= start.x && x < end.x && y >= start.y && y < end.y
    }

    fun invalidateBackdrop() {
        glass?.invalidateBackdrop()
        backdropRevision.intValue++
    }

    companion object {
        const val HEIGHT_DP = 56
        const val THREE_ITEM_WIDTH_DP = 250
        const val DRAG_TOP_DP = 48
        const val DRAG_BOTTOM_DP = 12
        const val DRAG_SIDE_DP = 28
        const val OVERFLOW_HEIGHT_DP = HEIGHT_DP + DRAG_TOP_DP + DRAG_BOTTOM_DP
    }
}
