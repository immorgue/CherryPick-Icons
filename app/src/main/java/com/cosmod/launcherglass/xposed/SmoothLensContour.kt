package com.cosmod.launcherglass.xposed

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sign
import kotlin.math.sqrt

/** Cubic-norm corner used by the lens. The alpha mask still clips the material. */
internal object SmoothLensContour {
    private const val CIRCULAR_DIAGONAL = .29289322f
    private const val SMOOTH_DIAGONAL = .20629947f

    fun radius(edge: Float, circularRatio: Float): Float =
        edge * (circularRatio * (CIRCULAR_DIAGONAL / SMOOTH_DIAGONAL)).coerceIn(0f, .5f)

    private fun smooth(value: Float): Float {
        val t = value.coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    inline fun sample(x: Float, y: Float, halfWidth: Float, halfHeight: Float, radius: Float,
        result: (nx: Float, ny: Float, distance: Float) -> Unit) {
        val qx = abs(x) - halfWidth + radius
        val qy = abs(y) - halfHeight + radius
        val px = max(qx, 0f)
        val py = max(qy, 0f)
        val gx = px * px
        val gy = py * py
        val norm = sqrt(gx * gx + gy * gy).coerceAtLeast(.0001f)
        val axis = smooth((qx - qy + 1f) * .5f)
        val blend = smooth(sqrt(px * px + py * py) / max(1f, radius * .12f))
        val nx = axis + (gx / norm - axis) * blend
        val ny = 1f - axis + (gy / norm - (1f - axis)) * blend
        val distance = Math.cbrt((gx * px + gy * py).toDouble()).toFloat() + min(max(qx, qy), 0f) - radius
        result(sign(x) * nx, sign(y) * ny, distance)
    }

    // The outer part of the profile lands at the clipped edge with zero
    // slope, avoiding the singular derivative of the original square root.
    fun shift(t: Float): Float {
        if (t <= .85f) return 1f - sqrt(max(0f, 1f - t * t))
        val start = sqrt(1f - .85f * .85f)
        val u = ((t - .85f) / .15f).coerceIn(0f, 1f)
        val tail = 1f - u
        return 1f + tail * tail * (-start * (1f + 2f * u) + (.85f / start) * .15f * u)
    }
}
