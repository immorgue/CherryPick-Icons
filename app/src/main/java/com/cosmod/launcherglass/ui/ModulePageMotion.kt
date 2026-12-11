package com.cosmod.launcherglass.ui

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Point
import android.graphics.Rect
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import com.cosmod.launcherglass.util.ContinuousCorners
import kotlin.math.abs

/** Draws the moving page and its scrim over the previous page. */
internal class ModulePageHost(context: Context):FrameLayout(context) {
    var motion:ModulePageMotion?=null
    var sliding=false
    var adjacentTab: ((Int) -> SettingsScreen?)? = null
    var onSwipeTab: ((SettingsScreen) -> Unit)? = null
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var startX = 0f
    private var startY = 0f
    private var trackingTab = false
    private var swipeTarget: SettingsScreen? = null

    override fun onInterceptTouchEvent(event: MotionEvent): Boolean {
        if (sliding || motion != null) return true
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                startX = event.x
                startY = event.y
                swipeTarget = null
                trackingTab = adjacentTab?.invoke(1) != null || adjacentTab?.invoke(-1) != null
            }
            MotionEvent.ACTION_MOVE -> if (trackingTab) {
                val dx = event.x - startX
                val dy = abs(event.y - startY)
                if (dy > touchSlop && dy >= abs(dx)) trackingTab = false
                else if (abs(dx) > touchSlop && abs(dx) > dy * 1.3f) {
                    swipeTarget = tabInDirection(dx)
                    return swipeTarget != null
                }
            }
            MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_CANCEL -> trackingTab = false
        }
        return super.onInterceptTouchEvent(event)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (sliding || motion != null) return true
        if (event.actionMasked == MotionEvent.ACTION_MOVE && trackingTab && swipeTarget == null) {
            val dx = event.x - startX
            val dy = abs(event.y - startY)
            if (dy > touchSlop && dy >= abs(dx)) trackingTab = false
            else if (abs(dx) > touchSlop && abs(dx) > dy * 1.3f) swipeTarget = tabInDirection(dx)
        }
        if (event.actionMasked == MotionEvent.ACTION_UP) {
            val target = swipeTarget
            val dx = event.x - startX
            swipeTarget = null
            trackingTab = false
            if (target != null && abs(dx) > touchSlop * 3 && tabInDirection(dx) == target) onSwipeTab?.invoke(target)
            return target != null || super.onTouchEvent(event)
        }
        if (event.actionMasked == MotionEvent.ACTION_CANCEL || event.actionMasked == MotionEvent.ACTION_POINTER_DOWN) {
            swipeTarget = null
            trackingTab = false
        }
        return trackingTab || super.onTouchEvent(event)
    }

    private fun tabInDirection(dx: Float): SettingsScreen? {
        val forward = (dx < 0f) != (layoutDirection == View.LAYOUT_DIRECTION_RTL)
        return adjacentTab?.invoke(if (forward) 1 else -1)
    }
    override fun drawChild(canvas:Canvas,child:View,drawingTime:Long):Boolean {
        val moving=motion
        if(moving==null || child!==moving.front)return super.drawChild(canvas,child,drawingTime)
        return moving.draw(canvas) {super.drawChild(canvas,child,drawingTime)}
    }
}

internal class ModulePageMotion(
    private val host: ModulePageHost,
    val front: View,
    private val card: Rect,
    private val cardRadius: Float,
    private val opening: Boolean,
    private val pageColor:Int,
    private val cardColor:Int,
    private val updateNavigation:(Float)->Unit,
    private val finished: () -> Unit
) {
    private val bounds=RectF()
    private val outline=Path()
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG)
    private var progress=0f
    private val animator=ValueAnimator.ofFloat(if(opening)0f else 1f,if(opening)1f else 0f)

    init {
        front.bringToFront()
        host.motion=this
        render(if(opening)0f else 1f)
        animator.duration=if(opening)430L else 370L
        animator.interpolator=PathInterpolator(.25f,.74f,.22f,1f)
        animator.addUpdateListener { render(it.animatedValue as Float) }
        animator.addListener(object:AnimatorListenerAdapter(){
            override fun onAnimationEnd(animation:Animator){
                host.motion=null
                front.translationY=0f
                front.alpha=1f
                host.invalidate()
                finished()
            }
        })
    }

    fun start()=animator.start()
    fun finish()=animator.end()

    private fun render(t:Float){
        progress=t
        fun between(from:Int,to:Int)=from+(to-from)*t
        bounds.set(between(card.left,0),between(card.top,0),between(card.right,host.width),between(card.bottom,host.height))
        ContinuousCorners.path(outline,bounds,cardRadius*(1f-t))
        front.translationY=bounds.top*.72f
        front.alpha=((t-.03f)/.50f).coerceIn(0f,1f)
        updateNavigation((1f-t)*(1f-t))
        host.invalidate()
    }

    fun draw(canvas:Canvas,content:()->Boolean):Boolean {
        canvas.drawColor((progress*68).toInt() shl 24)
        val save=canvas.save()
        canvas.clipPath(outline)
        paint.color=androidx.core.graphics.ColorUtils.blendARGB(cardColor,pageColor,(progress/.75f).coerceAtMost(1f))
        paint.alpha=(255f*(progress/.09f).coerceAtMost(1f)).toInt()
        canvas.drawPath(outline,paint)
        return try {content()} finally {canvas.restoreToCount(save)}
    }

    companion object {
        fun cardBounds(host:FrameLayout,tile:View):Rect? {
            val origin=Point()
            val visible=Rect()
            if(!host.getGlobalVisibleRect(Rect(),origin) || !tile.getGlobalVisibleRect(visible))return null
            visible.offset(-origin.x,-origin.y)
            return visible.takeIf { it.width()>0 && it.height()>0 }
        }
    }
}
