package com.cosmod.launcherglass.ui

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.FrameLayout
import androidx.appcompat.widget.AppCompatImageView
import androidx.core.graphics.ColorUtils
import kotlin.math.roundToInt

/** Android View adaptation of suqi8/coui's circular toolbar IconButton. */
internal class CouiIconButton(
    context: Context,
    private val ink: Int,
    fill: Int,
    backdrop: (() -> View?)? = null,
    private val activeFill: Int = ColorUtils.blendARGB(fill, ink, .17f)
) : FrameLayout(context) {
    private fun dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()
    private val circle = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(fill) }
    private val glass = backdrop?.let { UiLiquidGlass(context, it, 20f, tintColor = fill, refract = false) }
    private val disc = FrameLayout(context).apply {
        if (glass == null) background = circle else addView(glass, LayoutParams(-1, -1))
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
    }
    val glyph = AppCompatImageView(context).apply { imageTintList = ColorStateList.valueOf(ink) }
    private val motion = CouiTouchMotion(disc, .889f)
    private val baseFill = fill

    init {
        minimumWidth = dp(48)
        minimumHeight = dp(48)
        isFocusable = true
        clipChildren = false
        clipToPadding = false
        addView(disc, LayoutParams(dp(40), dp(40), Gravity.CENTER))
        disc.addView(glyph, LayoutParams(dp(24), dp(24), Gravity.CENTER))
    }

    fun setImageResource(icon: Int) = glyph.setImageResource(icon)
    fun setImageDrawable(icon: Drawable?) = glyph.setImageDrawable(icon)

    override fun drawableStateChanged() {
        super.drawableStateChanged()
        if (childCount == 0) return
        circle.setColor(if (isSelected || isFocused && !isInTouchMode) activeFill else baseFill)
        disc.alpha = if (isEnabled) 1f else .38f
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (isEnabled) {
            motion.handle(event)
            glass?.touch(event.x - disc.left, event.y - disc.top,
                event.actionMasked == MotionEvent.ACTION_DOWN || event.actionMasked == MotionEvent.ACTION_MOVE)
        }
        return super.dispatchTouchEvent(event)
    }

    override fun onDetachedFromWindow() {
        motion.release()
        super.onDetachedFromWindow()
    }

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.className = "android.widget.ImageButton"
    }
}
