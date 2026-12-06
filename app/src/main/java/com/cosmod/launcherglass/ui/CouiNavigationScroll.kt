package com.cosmod.launcherglass.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.widget.EdgeEffect
import androidx.core.widget.NestedScrollView
import kotlin.math.exp

/** Moves the real scroll content so a glass overlay can sample the same overscroll position. */
internal class CouiNavigationScroll(context: Context, private val onPullChanged: () -> Unit) : NestedScrollView(context) {
    private val topEdge = PullEdge()
    private val bottomEdge = PullEdge()

    init {
        mEdgeGlowTop = topEdge
        mEdgeGlowBottom = bottomEdge
    }

    private fun moveContent() {
        val limit = resources.displayMetrics.density * 46f
        val offset = (topEdge.distance - bottomEdge.distance) * height / limit
        val displacement = if (offset >= 0f) limit * (1f - exp(-offset)) else -limit * (1f - exp(offset))
        val content = getChildAt(0) ?: return
        if (content.translationY == displacement) return
        content.translationY = displacement
        onPullChanged()
    }

    override fun onDetachedFromWindow() {
        topEdge.finish()
        bottomEdge.finish()
        super.onDetachedFromWindow()
    }

    private inner class PullEdge : EdgeEffect(context) {
        private var pull = 0f
        private var release: ValueAnimator? = null

        override fun getDistance() = pull
        override fun isFinished() = pull == 0f
        override fun draw(canvas: Canvas): Boolean = false

        override fun onPullDistance(deltaDistance: Float, displacement: Float): Float {
            release?.cancel()
            val before = pull
            updateDistance((pull + deltaDistance).coerceIn(0f, 1f))
            return pull - before
        }

        override fun onAbsorb(velocity: Int) {
            updateDistance(maxOf(pull, (velocity / 15_000f).coerceIn(0f, .16f)))
            onRelease()
        }

        override fun onRelease() {
            release?.cancel()
            if (isFinished || !ValueAnimator.areAnimatorsEnabled()) {
                finish()
                return
            }
            release = ValueAnimator.ofFloat(pull, 0f).apply {
                duration = 275L
                interpolator = CherryEffects
                addUpdateListener { updateDistance(it.animatedValue as Float) }
                start()
            }
        }

        override fun finish() {
            release?.cancel()
            release = null
            updateDistance(0f)
        }

        private fun updateDistance(value: Float) {
            pull = value
            moveContent()
        }
    }
}

internal fun NestedScrollView.drawScrollContent(canvas: Canvas) {
    val child = getChildAt(0) ?: return
    val save = canvas.save()
    try {
        canvas.translate(child.x - scrollX, child.y - scrollY)
        child.draw(canvas)
    } finally {
        canvas.restoreToCount(save)
    }
}
