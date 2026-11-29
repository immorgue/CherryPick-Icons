package com.cosmod.launcherglass.xposed

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.util.LruCache
import com.cosmod.launcherglass.util.IconLogoOverrides
import com.cosmod.launcherglass.util.WallpaperHelper

/** Keeps the plate and its wallpaper sample fixed while repositioning the foreground. */
internal object IconLogoTransform {
    private data class Key(val glyph: Bitmap, val mask: Bitmap, val glyphVersion: Int,
        val maskVersion: Int, val placement: IconLogoOverrides.Placement)
    private val cache = object : LruCache<Key, Bitmap>(8 * 1024 * 1024) {
        override fun sizeOf(key: Key, value: Bitmap) = value.allocationByteCount
    }

    fun apply(parts: ProcessedIcon, placement: IconLogoOverrides.Placement?): ProcessedIcon {
        if (placement == null || placement == IconLogoOverrides.default) return parts
        return parts.copy(glyphBitmap = bitmap(parts.glyphBitmap, parts.plateMaskBitmap, placement))
    }

    @Synchronized
    fun bitmap(glyph: Bitmap, mask: Bitmap, placement: IconLogoOverrides.Placement): Bitmap {
        val key = Key(glyph, mask, glyph.generationId, mask.generationId, placement)
        cache.get(key)?.let { return it }
        val result = Bitmap.createBitmap(glyph.width, glyph.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(result)
        draw(canvas, Rect(0, 0, glyph.width, glyph.height), mask, placement) { target, bounds ->
            target.drawBitmap(WallpaperHelper.forCanvas(glyph, target), null, bounds, Paint(Paint.FILTER_BITMAP_FLAG))
        }
        cache.put(key, result)
        return result
    }

    fun draw(canvas: Canvas, bounds: Rect, mask: Bitmap, placement: IconLogoOverrides.Placement,
        drawGlyph: (Canvas, Rect) -> Unit) {
        val area = RectF(bounds)
        val layer = canvas.saveLayer(area, null)
        try {
            canvas.clipRect(area)
            val transform = canvas.save()
            try {
                val scale = placement.zoom / 100f
                canvas.translate(placement.x * area.width() / 100f, placement.y * area.height() / 100f)
                canvas.scale(scale, scale, area.centerX(), area.centerY())
                drawGlyph(canvas, bounds)
            } finally { canvas.restoreToCount(transform) }
            val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply {
                xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
            }
            canvas.drawBitmap(WallpaperHelper.forCanvas(mask, canvas), null, area, paint)
        } finally { canvas.restoreToCount(layer) }
    }
}
