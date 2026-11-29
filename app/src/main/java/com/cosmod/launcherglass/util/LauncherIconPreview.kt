package com.cosmod.launcherglass.util

import android.content.Context
import android.database.ContentObserver
import android.graphics.Bitmap
import android.graphics.RectF
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import androidx.core.os.BundleCompat
import androidx.core.view.doOnAttach
import androidx.core.view.doOnDetach
import com.cosmod.launcherglass.ui.SettingsProvider
import com.cosmod.launcherglass.xposed.IconOrigin
import com.cosmod.launcherglass.xposed.ProcessedIcon
import java.util.UUID

/** One in-memory request for the editor's icon. No workspace screenshots or background collection. */
internal object LauncherIconPreview {
    private val base = "content://${SettingsProvider.AUTHORITY}"
    val requestUri = Uri.parse("$base/icon-preview-request")
    val responseUri = Uri.parse("$base/icon-preview-response")
    const val REQUEST = "requestIconPreview"
    const val PENDING = "pendingIconPreview"
    const val REPORT = "reportIconPreview"
    const val RESULT = "getIconPreview"
    const val TIMEOUT = 2000L
    const val MAX_SIDE = 288

    data class Request(val token: String, val packageName: String, val time: Long)
    data class Sample(val icon: ProcessedIcon, val source: RectF?) {
        fun toBundle() = Bundle().apply {
            putParcelable("glyph", icon.glyphBitmap)
            putParcelable("mask", icon.plateMaskBitmap)
            putInt("color", icon.bgColor)
            putString("origin", icon.origin.name)
            putParcelable("source", source)
        }
    }

    fun fromBundle(bundle: Bundle): Sample? {
        fun bitmap(key: String) = BundleCompat.getParcelable(bundle, key, Bitmap::class.java)?.takeIf {
            !it.isRecycled && it.width in 1..MAX_SIDE && it.height in 1..MAX_SIDE
        }
        val glyph = bitmap("glyph") ?: return null
        val mask = bitmap("mask") ?: return null
        val origin = IconOrigin.entries.firstOrNull { it.name == bundle.getString("origin") } ?: return null
        val source = BundleCompat.getParcelable(bundle, "source", RectF::class.java)?.takeIf {
            it.left in 0f..1f && it.top in 0f..1f && it.right in 0f..1f && it.bottom in 0f..1f && !it.isEmpty
        }
        return Sample(ProcessedIcon(glyph, mask, bundle.getInt("color"), origin), source)
    }

    fun request(view: View, packageName: String, onResult: (Sample) -> Unit) = view.doOnAttach {
        val token = UUID.randomUUID().toString()
        val resolver = view.context.contentResolver
        val main = Handler(Looper.getMainLooper())
        var observing = true
        val observer = object : ContentObserver(main) {
            override fun onChange(selfChange: Boolean) {
                if (!observing) return
                val sample = runCatching {
                    resolver.call(responseUri, RESULT, token, null)?.let(::fromBundle)
                }.getOrNull() ?: return
                if (view.isAttachedToWindow) onResult(sample)
            }
        }
        val stop = Runnable {
            if (observing) {
                observing = false
                resolver.unregisterContentObserver(observer)
            }
        }
        resolver.registerContentObserver(responseUri, false, observer)
        main.postDelayed(stop, TIMEOUT)
        view.doOnDetach { main.removeCallbacks(stop); stop.run() }
        runCatching { resolver.call(requestUri, REQUEST, token, Bundle().apply { putString("package", packageName) }) }
    }

    fun listen(context: Context, capture: (String) -> Sample?) {
        val resolver = context.contentResolver
        val main = Handler(Looper.getMainLooper())
        resolver.registerContentObserver(requestUri, false, object : ContentObserver(main) {
            override fun onChange(selfChange: Boolean) {
                runCatching {
                    val request = resolver.call(requestUri, PENDING, null, null) ?: return
                    val token = request.getString("token") ?: return
                    val sample = capture(request.getString("package") ?: return) ?: return
                    resolver.call(responseUri, REPORT, token, sample.toBundle())
                }
            }
        })
    }
}
