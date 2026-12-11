package com.cosmod.launcherglass.ui

import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.view.View
import android.widget.FrameLayout
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.Density
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import io.github.suqi8.coui.kmp.blur.Backdrop
import io.github.suqi8.coui.kmp.blur.ViewBlurStyle
import io.github.suqi8.coui.kmp.blur.couiViewBlur
import io.github.suqi8.coui.kmp.effect.MaterialBackdropProvider
import io.github.suqi8.coui.kmp.theme.COUITheme
import io.github.suqi8.coui.kmp.theme.darkColorScheme
import io.github.suqi8.coui.kmp.theme.lightColorScheme
import kotlin.math.roundToInt

/** Hosts the catalog components in the existing View layouts. */
internal open class CouiComposeControl(context: Context, heightDp: Int) : FrameLayout(context) {
    private val compose = ComposeView(context)
    private val controlHeight = (heightDp * resources.displayMetrics.density).roundToInt()

    init {
        clipChildren = false
        clipToPadding = false
        addView(compose, LayoutParams(-1, -1))
    }

    protected fun content(forceDark: Boolean = false, body: @Composable () -> Unit) {
        compose.setContent {
            val dark = forceDark || resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK ==
                Configuration.UI_MODE_NIGHT_YES
            val colors = when {
                (context as? MainActivity)?.settingsPalette != null && !forceDark -> com.cosmod.launcherglass.ui.kbe.rememberSettingsColorScheme(dark)
                dark -> darkColorScheme()
                else -> lightColorScheme()
            }
            COUITheme(colors = colors, content = body)
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val height = resolveSize(controlHeight, heightMeasureSpec)
        // Customize measures its hidden sections before the PopupWindow has a recomposer.
        if (isAttachedToWindow) {
            compose.measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY))
        }
        setMeasuredDimension(width, height)
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        if (isAttachedToWindow) compose.layout(0, 0, measuredWidth, measuredHeight)
    }
}

/** PopupWindow in the stock launcher has no AndroidX owners. */
internal class CouiPopupComposition(root: View) : SavedStateRegistryOwner {
    override val lifecycle = LifecycleRegistry(this)
    private val state = SavedStateRegistryController.create(this)
    override val savedStateRegistry get() = state.savedStateRegistry

    init {
        state.performAttach()
        state.performRestore(null)
        root.setViewTreeLifecycleOwner(this)
        root.setViewTreeSavedStateRegistryOwner(this)
        root.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(view: View) {
                // The window recomposer can be anchored at PopupWindow's decor above our content.
                view.rootView.setViewTreeLifecycleOwner(this@CouiPopupComposition)
                view.rootView.setViewTreeSavedStateRegistryOwner(this@CouiPopupComposition)
            }

            override fun onViewDetachedFromWindow(view: View) = Unit
        })
        lifecycle.currentState = Lifecycle.State.RESUMED
    }

    fun dispose() { lifecycle.currentState = Lifecycle.State.DESTROYED }
}

/** Sources the catalog material from the View behind the control. */
internal class CouiViewBackdrop(private val source: () -> View?) : Backdrop {
    private val location = IntArray(2)
    private val revision = mutableIntStateOf(0)
    override val isCoordinatesDependent = true

    val provider: MaterialBackdropProvider? = if (Build.VERSION.SDK_INT >= 33) {
        MaterialBackdropProvider { spec, shape ->
            Modifier.couiViewBlur(this, ViewBlurStyle(spec.blurRadiusPx, spec.layer1, spec.mode1,
                spec.layer2, spec.mode2), shape)
        }
    } else null

    fun refresh() { revision.intValue++ }

    override fun DrawScope.drawBackdrop(density: Density, coordinates: LayoutCoordinates?,
        layerBlock: (GraphicsLayerScope.() -> Unit)?, downscaleFactor: Int) {
        if (coordinates?.isAttached != true) return
        val behind = source() ?: return
        if (behind.width == 0 || behind.height == 0) return
        val origin = coordinates.localToScreen(Offset.Zero)
        if (!origin.isSpecified) return
        behind.getLocationOnScreen(location)
        revision.intValue
        drawIntoCanvas { canvas ->
            val native = canvas.nativeCanvas
            if (!native.isHardwareAccelerated) return@drawIntoCanvas
            val save = native.save()
            native.scale(1f / downscaleFactor, 1f / downscaleFactor)
            native.translate(location[0] - origin.x, location[1] - origin.y)
            native.scale(behind.scaleX, behind.scaleY)
            behind.draw(native)
            native.restoreToCount(save)
        }
    }
}
