package com.cosmod.launcherglass.ui

import android.animation.ValueAnimator
import android.view.MotionEvent
import android.view.View
import android.view.animation.OvershootInterpolator
import android.view.animation.PathInterpolator
import kotlin.math.abs
import kotlin.math.sign

/** View adaptation of the press and rubber-band motion used by COUI 17 controls. */
internal class CouiTouchMotion(private val target: View, private val pressedScale: Float) {
    private var downX = 0f
    private var downY = 0f
    private var active = false
    private val density = target.resources.displayMetrics.density

    fun handle(event: MotionEvent) {
        if (!ValueAnimator.areAnimatorsEnabled()) return
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                active = true
                target.animate().cancel()
                target.animate().scaleX(pressedScale).scaleY(pressedScale).setDuration(145)
                    .setInterpolator(PathInterpolator(.2f, 0f, 0f, 1f)).start()
            }
            MotionEvent.ACTION_MOVE -> if (active) {
                target.translationX = follow(event.x - downX)
                target.translationY = follow(event.y - downY)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> release()
        }
    }

    private fun follow(delta: Float): Float {
        val offset = (abs(delta) - 5f).coerceAtLeast(0f)
        val limit = 28f * density
        return sign(delta) * (1f - 1f / (1f + .05f * offset / limit)) * limit
    }

    fun release() {
        if (!active) return
        active = false
        target.animate().cancel()
        target.animate().translationX(0f).translationY(0f).scaleX(1f).scaleY(1f)
            .setDuration(310).setInterpolator(OvershootInterpolator(.65f)).start()
    }
}
