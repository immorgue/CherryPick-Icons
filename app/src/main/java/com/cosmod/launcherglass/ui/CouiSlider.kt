package com.cosmod.launcherglass.ui

import android.content.Context
import android.view.MotionEvent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import io.github.suqi8.coui.kmp.basic.Slider
import io.github.suqi8.coui.kmp.basic.SliderDefaults
import kotlin.math.roundToInt

/** The same Slider composable used by Full COUI Catalog. */
internal open class CouiSlider(context: Context, private val accent: Int? = null, private val rail: Int? = null,
    heightDp: Int = 48, private val insetDp: Float = 12f, forceDark: Boolean = false
) : CouiComposeControl(context, heightDp) {
    var value by mutableFloatStateOf(0f)
    var valueFrom by mutableFloatStateOf(0f)
    var valueTo by mutableFloatStateOf(1f)
    var stepSize by mutableFloatStateOf(0f)
    var startFromMiddle by mutableStateOf(false)
    var onValueChanged: ((Float) -> Unit)? = null
    var onFinish: ((Float) -> Unit)? = null
    var isEditing = false
        private set
    protected var gradient by mutableStateOf<List<Color>?>(null)
    private var active by mutableStateOf(true)
    private var touching by mutableStateOf(false)
    private var label by mutableStateOf("")
    private val finish = Runnable { finishChange() }

    init {
        content(forceDark) {
            val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
            val colors = gradient
            val fractionCount = if (stepSize > 0f) ((valueTo - valueFrom) / stepSize).roundToInt() else 0
            val track = SliderDefaults.sliderColors()
            val gradientTrack = if (colors != null) SliderDefaults.sliderColors(
                foregroundColor = Color.Transparent, backgroundColor = Color.Transparent,
                disabledForegroundColor = Color.Transparent, disabledBackgroundColor = Color.Transparent
            ) else if (accent != null && rail != null) SliderDefaults.sliderColors(
                foregroundColor = Color(accent), backgroundColor = Color(rail)
            ) else track
            Box(Modifier.fillMaxSize().padding(horizontal = insetDp.dp), contentAlignment = Alignment.Center) {
                if (colors != null) {
                    val height by animateFloatAsState(if (touching) 28f else 20f, spring(stiffness = 158f))
                    val stops = if (rtl) colors.reversed() else colors
                    Box(Modifier.fillMaxWidth().height(height.dp).background(
                        Brush.horizontalGradient(stops.map { if (active) it else it.copy(alpha = .42f) }),
                        RoundedCornerShape(percent = 50)
                    ))
                }
                Slider(
                    value = value, onValueChange = ::changeValue, onValueChangeFinished = ::finishChange,
                    valueRange = valueFrom..valueTo.coerceAtLeast(valueFrom + .001f),
                    enabled = active, steps = if (fractionCount in 2..10) fractionCount - 1 else 0,
                    startFromMiddle = startFromMiddle && fractionCount !in 2..10,
                    material = true, colors = gradientTrack,
                    modifier = Modifier.fillMaxWidth()
                        .semantics { if (label.isNotEmpty()) contentDescription = label }
                        .onPreviewKeyEvent { event ->
                            if (!active || event.type != KeyEventType.KeyDown ||
                                event.key !in listOf(Key.DirectionLeft, Key.DirectionRight)) false
                            else {
                                val increase = (event.key == Key.DirectionRight) != rtl
                                val step = if (stepSize > 0f) stepSize else (valueTo - valueFrom) / 100f
                                changeValue(value + if (increase) step else -step)
                                finishChange()
                                true
                            }
                        }.focusable(enabled = active)
                )
            }
        }
    }

    private fun changeValue(next: Float) {
        // Settings are integers. Keep the catalog's continuous motion for long ranges.
        val snapped = if (stepSize > 0f) valueFrom + ((next - valueFrom) / stepSize).roundToInt() * stepSize else next
        val bounded = snapped.coerceIn(valueFrom, valueTo)
        if (bounded == value) return
        isEditing = true
        value = bounded
        onValueChanged?.invoke(bounded)
        // Accessibility setProgress does not call onValueChangeFinished.
        removeCallbacks(finish)
        if (!touching) postDelayed(finish, 180)
    }

    private fun finishChange() {
        removeCallbacks(finish)
        if (!isEditing) return
        isEditing = false
        onFinish?.invoke(value)
    }

    fun commitValue() = finishChange()
    fun discardPendingChange() {
        removeCallbacks(finish)
        isEditing=false
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> { removeCallbacks(finish); touching = true }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                touching = false
                if (isEditing) postOnAnimation(finish)
            }
        }
        return super.dispatchTouchEvent(event)
    }

    override fun setEnabled(enabled: Boolean) {
        super.setEnabled(enabled)
        active = enabled
    }

    override fun setContentDescription(description: CharSequence?) {
        label = description?.toString().orEmpty()
    }

    override fun onDetachedFromWindow() {
        finishChange()
        touching = false
        super.onDetachedFromWindow()
    }

    companion object {
        const val TRACK_HEIGHT_DP = 20
        const val THUMB_RADIUS_DP = 6
    }
}
