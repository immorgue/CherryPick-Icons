package com.cosmod.launcherglass.xposed

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.RenderNode
import android.graphics.Shader
import android.os.Looper
import android.os.SystemClock
import android.util.LruCache
import android.view.Choreographer
import android.view.View
import android.view.ViewTreeObserver
import java.util.WeakHashMap
import kotlin.math.hypot
import kotlin.random.Random

/** Animates the stock Weather particle texture inside each icon's plate. */
internal object WeatherSnow {
    private const val WEATHER_PACKAGE = "com.coloros.weather2"
    private const val TILE = 128
    private const val LOGICAL_ICON_SIZE = 96f
    private const val RETURN_FALLBACK_MS = 600L
    private val motion = SnowMotionClock(TILE.toFloat())
    val phase get() = motion.phase
    private var resumeAfterMs = 0L
    private val roots = WeakHashMap<View, Unit>()
    private val focus = ViewTreeObserver.OnWindowFocusChangeListener { schedule() }
    private var scheduled = false
    private val frame = Choreographer.FrameCallback { time ->
        scheduled = false
        val visible = roots.keys.filter { it.isShown && it.windowVisibility == View.VISIBLE }
        if (visible.isEmpty()) {
            motion.pause()
        } else {
            val focused = visible.any(View::hasWindowFocus)
            val ticking = focused && !NativeSurfaceLive.active && SystemClock.uptimeMillis() >= resumeAfterMs
            val previous = motion.phase
            motion.advance(time, ticking)
            val phase = motion.phase
            // Only the two snow planes change. Icon display lists and wallpaper samples remain cached.
            if (phase != previous) {
                applyPhase(phase)
                visible.forEach(View::invalidate)
            }
            if (focused || motion.isMoving) schedule() else motion.pause()
        }
    }

    private data class MaskKey(val plate: Bitmap, val glyph: Bitmap)
    private val masks = object : LruCache<MaskKey, Bitmap>(6 * 1024 * 1024) {
        override fun sizeOf(key: MaskKey, value: Bitmap): Int = value.allocationByteCount
    }
    private var texture: Texture? = null

    internal class Texture(val far: Layer, val near: Layer)

    internal class Layer(private val tile: Bitmap, private val speed: Float, private val drift: Float) {
        private val node by lazy(LazyThreadSafetyMode.NONE) { RenderNode("CherryPick.weatherSnow") }

        private fun x(time: Float) = (time * drift) % TILE
        private fun y(time: Float) = (time * speed) % TILE

        private fun drawPlane(canvas: Canvas) {
            val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply {
                shader = BitmapShader(tile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
            }
            canvas.drawRect(0f, 0f, TILE * 5f, TILE * 5f, paint)
        }

        fun advance(time: Float) {
            node.translationX = x(time)
            node.translationY = y(time)
        }

        fun draw(canvas: Canvas, time: Float, retained: Boolean) {
            if (retained) {
                if (!node.hasDisplayList()) {
                    node.setPosition(0, 0, TILE * 5, TILE * 5)
                    val recording = node.beginRecording()
                    try { drawPlane(recording) } finally { node.endRecording() }
                    advance(time)
                }
                canvas.drawRenderNode(node)
            } else {
                val save = canvas.save()
                canvas.translate(x(time), y(time))
                drawPlane(canvas)
                canvas.restoreToCount(save)
            }
        }
    }

    @Synchronized
    fun load(context: Context): Texture? {
        texture?.let { return it }
        val map = runCatching {
            val resources = context.packageManager.getResourcesForApplication(WEATHER_PACKAGE)
            resources.assets.open("particle_dof_blur.png").use { BitmapFactory.decodeStream(it) }
        }.getOrNull() ?: return null
        return Texture(
            Layer(makeTile(map, 0.21f, 3, 5f, 11f, 39, 92), 13f, 2f),
            Layer(makeTile(map, 0.32f, 3, 9f, 18f, 91, 158), 24f, 5f)
        ).also { texture = it }
    }

    private fun makeTile(map: Bitmap, blur: Float, grid: Int, minSize: Float, maxSize: Float,
        minAlpha: Int, maxAlpha: Int): Bitmap {
        val size = 48
        val pixels = IntArray(size * size)
        val sampleRow = (blur * (map.height - 1)).toInt()
        // The vendor snow fragment shader looks up the red channel by distance and depth of field.
        for (y in 0 until size) for (x in 0 until size) {
            val radius = 0.7f * hypot((x + .5f) / size - .5f, (y + .5f) / size - .5f)
            val alpha = Color.red(map.getPixel((radius * (map.width - 1)).toInt(), sampleRow))
            pixels[y * size + x] = (alpha shl 24) or 0xffffff
        }
        val sprite = Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888)
        val result = Bitmap.createBitmap(TILE, TILE, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(result)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val random = Random(minAlpha)
        val cell = TILE.toFloat() / grid
        for (row in 0 until grid) for (column in 0 until grid) {
            val x = (column + random.nextFloat()) * cell
            val y = (row + random.nextFloat()) * cell
            val radius = (minSize + random.nextFloat() * (maxSize - minSize)) / 2f
            paint.alpha = random.nextInt(minAlpha, maxAlpha)
            for (offsetY in -1..1) for (offsetX in -1..1) {
                val cx = x + offsetX * TILE
                val cy = y + offsetY * TILE
                if (cx + radius > 0f && cy + radius > 0f && cx - radius < TILE && cy - radius < TILE)
                    canvas.drawBitmap(sprite, null, RectF(cx - radius, cy - radius, cx + radius, cy + radius), paint)
            }
        }
        return result
    }

    fun observe(view: View) {
        if (Looper.myLooper() != Looper.getMainLooper() || !view.isAttachedToWindow) return
        val root = view.rootView
        if (roots.put(root, Unit) == null) root.viewTreeObserver.addOnWindowFocusChangeListener(focus)
        schedule()
    }

    fun stop() {
        if (Looper.myLooper() != Looper.getMainLooper()) return
        roots.keys.forEach { if (it.viewTreeObserver.isAlive) it.viewTreeObserver.removeOnWindowFocusChangeListener(focus) }
        roots.clear()
        if (scheduled) Choreographer.getInstance().removeFrameCallback(frame)
        scheduled = false
        resumeAfterMs = 0L
        motion.pause()
    }

    fun holdForFlight(opening: Boolean) {
        if (PrefsHelper.iconSnow == null) return
        if (opening) {
            resumeAfterMs = Long.MAX_VALUE
        } else {
            motion.pause()
            resumeAfterMs = SystemClock.uptimeMillis() + RETURN_FALLBACK_MS
        }
        schedule()
    }

    fun alignReturningFlight(capturedPhase: Float?) {
        if (PrefsHelper.iconSnow == null) return
        motion.pause(capturedPhase ?: phase)
        applyPhase(phase)
    }

    fun onIconReturned(capturedPhase: Float?) {
        if (PrefsHelper.iconSnow == null) return
        alignReturningFlight(capturedPhase)
        resumeAfterMs = 0L
        schedule()
    }

    private fun applyPhase(phase: Float) {
        texture?.let {
            it.far.advance(phase)
            it.near.advance(phase)
        }
    }

    private fun schedule() {
        if (scheduled) return
        scheduled = true
        Choreographer.getInstance().postFrameCallbackDelayed(frame, 25L)
    }

    private fun mask(plate: Bitmap, glyph: Bitmap): Bitmap {
        val key = MaskKey(plate, glyph)
        masks.get(key)?.let { return it }
        val bitmap = Bitmap.createBitmap(plate.width, plate.height, Bitmap.Config.ALPHA_8)
        val canvas = Canvas(bitmap)
        val region = Rect(0, 0, plate.width, plate.height)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(plate, null, region, paint)
        paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
        canvas.drawBitmap(glyph, null, region, paint)
        masks.put(key, bitmap)
        return bitmap
    }

    fun draw(canvas: Canvas, bounds: Rect, plate: Bitmap, glyph: Bitmap, seed: Int, texture: Texture) {
        if (bounds.isEmpty) return
        val retained = canvas.isHardwareAccelerated && Looper.myLooper() == Looper.getMainLooper() &&
            !NativeSurfaceLive.drawingFlight && !TransitionCapture.renderingSnapshot
        val scale = minOf(bounds.width(), bounds.height()) / LOGICAL_ICON_SIZE
        val area = RectF(bounds)
        val layer = canvas.saveLayer(area, null)
        val save = canvas.save()
        canvas.translate(area.left, area.top)
        canvas.scale(scale, scale)
        val time = NativeSurfaceLive.snowPhase ?: phase
        canvas.translate(-TILE * 2f + (seed and 63), -TILE * 2f + ((seed ushr 8) and 63))
        texture.far.draw(canvas, time, retained)
        canvas.translate(-32f, 44f)
        texture.near.draw(canvas, time, retained)
        canvas.restoreToCount(save)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply {
            xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
        }
        canvas.drawBitmap(mask(plate, glyph), null, bounds, paint)
        canvas.restoreToCount(layer)
    }
}
