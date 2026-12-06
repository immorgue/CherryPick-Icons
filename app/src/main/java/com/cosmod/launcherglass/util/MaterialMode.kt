package com.cosmod.launcherglass.util

/** Stable material IDs stored in presets and wallpaper profiles. */
internal object MaterialMode {
    const val FROSTED = 0
    const val LIQUID = 1
    const val COLOR = 2
    const val KYANT = 3
    const val CHRISTMAS = 4
    fun normalize(value:Int)=when(value){LIQUID->KYANT;FROSTED,COLOR,KYANT,CHRISTMAS->value;else->FROSTED}
    fun blurTransparency(mode:Int, automatic:Boolean, developer:Boolean, value:Int, autoValue:Int?=null):Int = when {
        normalize(mode)==CHRISTMAS -> if(developer) (if(automatic) autoValue ?: 0 else value).coerceIn(0,100) else 0
        normalize(mode)!=KYANT -> 0
        automatic -> autoValue ?: com.cosmod.launcherglass.ui.SettingsDefaults.integer(com.cosmod.launcherglass.ui.SettingsProvider.KEY_BLUR_TRANSPARENCY)
        developer -> value.coerceIn(0,100)
        else -> 0
    }
    fun needsBackdrop(value:Int,enabled:Boolean,folderGlass:Boolean=false,dockGlass:Boolean=false)=
        enabled && (normalize(value)!=COLOR || folderGlass || dockGlass)
}
