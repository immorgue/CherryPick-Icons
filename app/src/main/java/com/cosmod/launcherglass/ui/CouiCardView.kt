package com.cosmod.launcherglass.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View
import androidx.core.view.doOnLayout
import com.cosmod.launcherglass.util.ContinuousCorners
import com.google.android.material.card.MaterialCardView
import com.google.android.material.color.MaterialColors
import com.google.android.material.R as M
import kotlin.math.roundToInt

/** Paint the real smooth contour too: clipping a circular background alone loses its outward curves. */
internal class CouiCardView(context:Context):MaterialCardView(context) {
    private val contour=Path()
    private val bounds=RectF()
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG)
    private var contourWidth=-1
    private var contourHeight=-1
    private var contourRadius=Float.NaN
    init {setWillNotDraw(false)}
    override fun onDraw(canvas:Canvas) {
        super.onDraw(canvas)
        if(contourWidth!=width || contourHeight!=height || contourRadius!=radius){
            contourWidth=width;contourHeight=height;contourRadius=radius
            bounds.set(0f,0f,width.toFloat(),height.toFloat())
            ContinuousCorners.path(contour,bounds,radius)
        }
        paint.color=cardBackgroundColor.getColorForState(drawableState,cardBackgroundColor.defaultColor)
        canvas.drawPath(contour,paint)
    }

    companion object {
        fun group(context: Context, content: View, inner: Boolean = false, contentInset: Int = 0) =
            CouiCardView(context).apply {
                val density = resources.displayMetrics.density
                radius = (if (inner) 14 else 22) * density
                cardElevation = 0f
                strokeWidth = 0
                setCardBackgroundColor(MaterialColors.getColor(this, M.attr.colorSurfaceContainer))
                val inset = (contentInset * density).roundToInt()
                setContentPadding(0, inset, 0, inset)
                ContinuousOutline.apply(this) { radius }
                doOnLayout {
                    val outer = CouiGeometry.cardRadius(this)
                    radius = if (inner) CouiGeometry.insetRadius(outer, CouiGeometry.GROUP_INSET_DP * density) else outer
                    invalidateOutline()
                }
                addView(content)
            }
    }
}
