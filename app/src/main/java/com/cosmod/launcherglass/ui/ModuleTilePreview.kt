package com.cosmod.launcherglass.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.os.SystemClock
import android.view.View
import com.cosmod.launcherglass.util.BlurOpacity
import com.google.android.material.color.MaterialColors
import com.google.android.material.R as M

/** Displays small snapshots of the actual settings previews. */
internal class ModuleTilePreview(context: Context, slots: Int, private val images: Images) : View(context) {
    class Images {
        private data class SnapshotKey(val name: String, val height: Int)
        private val snapshots = android.util.LruCache<SnapshotKey, Bitmap>(8)

        fun clearSnapshots() = snapshots.evictAll()
        fun invalidate(name: String) {
            snapshots.snapshot().keys.filter { it.name == name }.forEach { snapshots.remove(it) }
        }

        fun snapshot(name: String, height: Int, preview: ModuleAppearancePreview): Bitmap {
            val key = SnapshotKey(name, height)
            return snapshots.get(key) ?: bake(preview.tileBitmap(360, height)).also { snapshots.put(key, it) }
        }

        /** Bake the right-edge blur into the image once. */
        fun bake(screenshot: Bitmap): Bitmap {
            val width = screenshot.width.toFloat()
            val height = screenshot.height.toFloat()
            val soft = BlurOpacity.blurCpu(screenshot, width * .012f, transparency = 0)
            val result = screenshot.copy(Bitmap.Config.ARGB_8888, true)
            val canvas = Canvas(result)
            val start = width * .79f
            val layer = canvas.saveLayer(start, 0f, width, height, null)
            canvas.clipRect(start, 0f, width, height)
            canvas.drawBitmap(soft, 0f, 0f, null)
            val fade = LinearGradient(start, 0f, width, 0f, Color.TRANSPARENT, 0xccffffff.toInt(), Shader.TileMode.CLAMP)
            canvas.drawRect(start, 0f, width, height, Paint().apply { shader = fade; blendMode = BlendMode.DST_IN })
            canvas.restoreToCount(layer)
            soft.recycle()
            return result
        }
    }

    private val matrix = Matrix()
    private val bounds = RectF()
    private val imageBounds = RectF()
    private val photoPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val visibleBounds = Rect()
    private val wipeMask = LinearGradient(-1f, 0f, 1f, 0f, Color.WHITE, Color.TRANSPARENT, Shader.TileMode.CLAMP)
    private val keepOutgoing = Paint().apply { shader = wipeMask; blendMode = BlendMode.DST_IN }
    private val keepIncoming = Paint().apply { shader = wipeMask; blendMode = BlendMode.DST_OUT }
    private val sumWipe = Paint().apply { blendMode = BlendMode.PLUS }
    private var start = 0L
    private val photos = MutableList<Bitmap?>(slots) { null }
    private var readyPhotos = emptyList<Bitmap>()
    private data class Preview(val name: String, val view: ModuleAppearancePreview)
    private val previews = mutableMapOf<Int, Preview>()
    private val pending = linkedSetOf<Int>()
    private val capture = Runnable {
        if (width <= 0 || height <= 0 || !isAttachedToWindow) return@Runnable
        val updates = pending.toList()
        pending.clear()
        val captureHeight = (360f * height / width).toInt().coerceAtLeast(1)
        for (index in updates) {
            val preview = previews.getValue(index)
            photos[index] = images.snapshot(preview.name, captureHeight, preview.view)
        }
        readyPhotos = photos.filterNotNull()
        invalidate()
    }

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        setBackgroundColor(MaterialColors.getColor(this, M.attr.colorSurfaceContainerHigh))
    }

    fun bindPreview(index: Int, name: String, preview: ModuleAppearancePreview) {
        previews[index] = Preview(name, preview)
        preview.setCornerRadius(0f)
        observe(index, previews.getValue(index))
        requestCapture(index)
    }

    private fun observe(index: Int, preview: Preview) {
        preview.view.onPreviewChanged = {
            images.invalidate(preview.name)
            requestCapture(index)
        }
    }


    private fun requestCapture(index: Int) {
        if (pending.add(index) && isAttachedToWindow) postOnAnimation(capture)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        previews.forEach { (index, preview) -> observe(index, preview) }
        pending.addAll(previews.keys)
        if (pending.isNotEmpty()) postOnAnimation(capture)
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(capture)
        previews.values.forEach { it.view.onPreviewChanged = null }
        super.onDetachedFromWindow()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        bounds.set(0f, 0f, w.toFloat(), h.toFloat())
        pending.addAll(previews.keys)
        if (pending.isNotEmpty()) postOnAnimation(capture)
    }

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        if (isVisible) invalidate() else start = 0L
    }

    override fun onDraw(canvas: Canvas) {
        val frames = readyPhotos
        if (bounds.isEmpty || frames.isEmpty()) return
        if (frames.size == 1 || !ValueAnimator.areAnimatorsEnabled()) {
            drawPhoto(canvas, frames.first(), 0f)
            return
        }

        val now = SystemClock.uptimeMillis()
        if (start == 0L) start = now
        val elapsed = now - start
        val index = ((elapsed / PHOTO_MS) % frames.size).toInt()
        val age = elapsed % PHOTO_MS
        val zoom = age.toFloat() / PHOTO_MS
        val wipe = ((age - (PHOTO_MS - WIPE_MS)).toFloat() / WIPE_MS).coerceAtLeast(0f)
        val current = frames[index]
        if (wipe == 0f) drawPhoto(canvas, current, zoom)
        else drawWipe(canvas, current, frames[(index + 1) % frames.size], zoom, wipe)
        if (isShown && windowVisibility == VISIBLE && getLocalVisibleRect(visibleBounds)) postInvalidateDelayed(33L)
    }

    private fun drawPhoto(canvas: Canvas, photo: Bitmap, zoom: Float) {
        val fitX = bounds.width() / photo.width
        val fitY = bounds.height() / photo.height
        val fit = maxOf(fitX, fitY)
        val scale = fit * (1f + .065f * zoom)
        val width = photo.width * scale
        val height = photo.height * scale
        val left = bounds.centerX() - width / 2
        val top = bounds.centerY() - height / 2
        imageBounds.set(left, top, left + width, top + height)
        canvas.drawBitmap(photo, null, imageBounds, photoPaint)
    }

    private fun drawWipe(canvas: Canvas, current: Bitmap, next: Bitmap, zoom: Float, progress: Float) {
        val feather = 12f * resources.displayMetrics.density
        val smooth = progress * progress * (3f - 2f * progress)
        val seam = bounds.right + feather - (bounds.width() + 2 * feather) * smooth
        val left = seam - feather
        val right = seam + feather

        val outgoing = canvas.save()
        if (canvas.clipRect(bounds.left, bounds.top, left, bounds.bottom)) drawPhoto(canvas, current, zoom)
        canvas.restoreToCount(outgoing)
        val incoming = canvas.save()
        if (canvas.clipRect(right, bounds.top, bounds.right, bounds.bottom)) drawPhoto(canvas, next, 0f)
        canvas.restoreToCount(incoming)

        val blendLeft = maxOf(bounds.left, left)
        val blendRight = minOf(bounds.right, right)
        if (blendLeft >= blendRight) return
        matrix.setScale(feather, 1f)
        matrix.postTranslate(seam, 0f)
        wipeMask.setLocalMatrix(matrix)
        val checkpoint = canvas.save()
        canvas.clipRect(blendLeft, bounds.top, blendRight, bounds.bottom)
        val blend = canvas.saveLayer(blendLeft, bounds.top, blendRight, bounds.bottom, null)
        drawPhoto(canvas, next, 0f)
        canvas.drawRect(blendLeft, bounds.top, blendRight, bounds.bottom, keepIncoming)
        val outgoingEdge = canvas.saveLayer(blendLeft, bounds.top, blendRight, bounds.bottom, sumWipe)
        drawPhoto(canvas, current, zoom)
        canvas.drawRect(blendLeft, bounds.top, blendRight, bounds.bottom, keepOutgoing)
        canvas.restoreToCount(outgoingEdge)
        canvas.restoreToCount(blend)
        canvas.restoreToCount(checkpoint)
    }

    private companion object {
        const val PHOTO_MS = 6_000L
        const val WIPE_MS = 760L
    }
}
