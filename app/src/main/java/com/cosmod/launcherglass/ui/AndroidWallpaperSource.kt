package com.cosmod.launcherglass.ui

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas

/** Public Android fallback for reading the current wallpaper. */
internal object AndroidWallpaperSource:SystemThemeSource {
    override fun available(context:Context)=true
    override fun load(context:Context):List<ThemeCatalog.Theme> {
        val manager=WallpaperManager.getInstance(context)
        return listOf(ThemeCatalog.Theme(manager.getWallpaperId(WallpaperManager.FLAG_SYSTEM),0,true,"","",
            "android",profileKey="android:current"))
    }
    @android.annotation.SuppressLint("MissingPermission") // Optional read; denied current-image access returns null.
    override fun thumbnail(context:Context,theme:ThemeCatalog.Theme):Bitmap? {return try {
        val manager=WallpaperManager.getInstance(context)
        val drawable=manager.drawable ?: return null
        val width=drawable.intrinsicWidth.coerceIn(1,600);val height=drawable.intrinsicHeight.coerceIn(1,1100)
        Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888).also {image ->drawable.setBounds(0,0,width,height);drawable.draw(Canvas(image))}
    }catch(_:Exception){null}}
}
