package com.cosmod.launcherglass.xposed

import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.RectF

/** A continuing Canvas already contains its parent's transform; a new node does not. */
internal object PreviewCoordinates {
    @Suppress("DEPRECATION")
    fun matrix(canvas:Canvas,parentCanvas:Canvas?,parent:Matrix?):Matrix {
        val current=Matrix().also {canvas.getMatrix(it)}
        if(parent!=null && canvas!==parentCanvas)current.setConcat(parent,Matrix(current))
        return current
    }
}

/** Live position of a native cached folder page, separate from its recorded icon layer. */
class PreviewPagePose internal constructor() {
    private val transform = Matrix()
    private val inverse = Matrix()
    private var invertible = true
    var revision = 0L
        private set

    fun update(matrix: Matrix): Boolean {
        if (transform == matrix) return false
        transform.set(matrix)
        invertible = transform.invert(inverse)
        revision++
        return true
    }

    fun local(bounds: RectF): RectF? = if (invertible) RectF(bounds).also { inverse.mapRect(it) } else null
    fun place(bounds: RectF) { transform.mapRect(bounds) }
}
