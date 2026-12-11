package com.cosmod.launcherglass.ui

internal enum class SettingsScreen(val tab:Int, private val legacyId:Int?=null) {
    HOME(0), MODULE(1), APP(2), COLORS(1), BLUR(1), ICONS(1), FOLDERS(1),
    DOCK(1), WIDGETS(1), DESKTOP(1), WALLPAPERS(1), BEHAVIOR(1), DEVELOPER(2), POSITIONS(1), ANIMATIONS(1), ICON_STUDIO(1), WORKSPACE(1), PERSONALIZATION(1),
    // ID 18 belonged to the COUI catalog. Existing activity state still uses 19 and 20.
    APP_ICONS(1,19), APP_ICON_EDITOR(1,20), APP_SETTINGS(2,21), CONTRIBUTORS(2,22);

    val stateId get()=legacyId ?: ordinal
}

/** A real history: back from a category or another tab restores the previous screen. */
internal class SettingsNavigation(saved:IntArray?=null) {
    private val history=ArrayList<SettingsScreen>().apply {
        saved?.takeLast(32)?.mapNotNull {id -> SettingsScreen.entries.firstOrNull {it.stateId==id}}?.let(::addAll)
        if(isEmpty())add(SettingsScreen.HOME)
    }
    private var preview:SettingsScreen?=null
    val committed get()=history.last()
    val current get()=preview ?: committed
    val previewing get()=preview!=null
    val canGoBack get()=history.size>1
    fun previewTab(screen:SettingsScreen):Boolean {
        if(current==screen)return false
        preview=screen.takeUnless {it==committed}
        return true
    }
    fun open(screen:SettingsScreen):Boolean {
        val changed=current!=screen
        preview=null
        if(committed!=screen){
            history.add(screen)
            if(history.size>32)history.removeAt(0)
        }
        return changed
    }
    fun back():Boolean {
        if(previewing){preview=null;return true}
        if(!canGoBack)return false
        history.removeAt(history.lastIndex)
        return true
    }
    fun save()=history.map {it.stateId}.toIntArray()
}
