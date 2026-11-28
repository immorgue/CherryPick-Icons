package com.cosmod.launcherglass.ui

import android.content.Context
import android.view.View
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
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
import kotlin.math.roundToInt

/** The navigation demo's catalog component inside the app's existing tab host. */
internal class CouiFloatingNavigationBar(context: Context, labels: List<String>, icons: List<Int>,
    source: (() -> View?)? = null, choose: (Int) -> Unit
) : CouiComposeControl(context, HEIGHT_DP) {
    private val glass = source?.let {
        UiLiquidGlass(context, it, 999f, trackBackdrop = false,
            initialSurface = UiLiquidGlass.Surface.TAB_TRACK)
    }
    private val backdropRevision = mutableIntStateOf(0)
    private val capsule = mutableStateOf<LayoutCoordinates?>(null)
    private val selected = mutableIntStateOf(0)

    init {
        content {
            FloatingNavigationBar(
                materialEffect = true,
                color = if (glass == null) FloatingNavigationBarDefaults.color() else Color.Transparent,
                backgroundModifier = if (glass != null) Modifier.onGloballyPositioned { capsule.value = it }
                    .drawBehind {
                        backdropRevision.intValue
                        val location = capsule.value?.takeIf { it.isAttached }?.localToScreen(Offset.Zero)
                            ?: return@drawBehind
                        if (location.isSpecified) drawIntoCanvas { canvas ->
                            glass.drawAt(canvas.nativeCanvas, location.x.roundToInt(), location.y.roundToInt(),
                                size.width.roundToInt(), size.height.roundToInt())
                        }
                    } else Modifier,
                defaultWindowInsetsPadding = false,
                horizontalOutSidePadding = 0.dp
            ) {
                labels.forEachIndexed { index, label ->
                    FloatingNavigationBarItem(selected = selected.intValue == index,
                        icon = ImageVector.vectorResource(icons[index]), label = label,
                        onClick = { if (selected.intValue != index) choose(index) })
                }
            }
        }
    }

    fun select(index: Int) { selected.intValue = index }
    fun invalidateBackdrop() {
        glass?.invalidateBackdrop()
        backdropRevision.intValue++
    }

    companion object {
        const val HEIGHT_DP = 56
        const val THREE_ITEM_WIDTH_DP = 250
    }
}
