package com.cosmod.launcherglass.xposed

import android.os.Bundle
import android.os.Build
import com.cosmod.launcherglass.ui.*
import com.cosmod.launcherglass.util.AutoIconStyle
import com.cosmod.launcherglass.util.IconPalette
import com.cosmod.launcherglass.util.MaterialMode

/**
 * Glass settings of a surface that may override the icon glass (folders, the
 * dock). While [own] is off the surface is tuned exactly like the icons.
 */
internal open class ScopedGlassSettings(private val keys:ScopedSettingsKeys,private val folder:Boolean) {
    data class Processing(val radius:Int,val quality:Int,val vibrancy:Int,val lightening:Int,val liquid:Boolean,val kyant:Boolean=false,val transparency:Int=0)
    @Volatile var own=false
        private set
    @Volatile var auto=false
        private set
    val hasOwnAppearance get()=own || auto
    val needsOwnBackdrop get()=hasOwnAppearance && selected?.needsBackdrop==true
    @Volatile private var selected:GlassStyle?=null
    @Volatile var processing=Processing(10,0,0,50,false)
        private set
    private var stamp:List<Any>?=null
    @Volatile private var saturation=100
    private data class Resolved(val base:GlassStyle,val palette:IconPalette,val tone:Int,val finish:GlassFinish,val style:GlassStyle)
    private var resolved:Resolved?=null
    private fun geometry(style:GlassStyle)=if(keys===DockSettingsKeys)style.copy(extendedLens=true,exactLensRadius=true)else style
    private fun inherited()=geometry(GlassStyle.icons().copy(folder=folder))
    fun style():GlassStyle {
        // Without own settings the surface uses the icon processing and plate tone.
        if(!hasOwnAppearance)return inherited()
        val style=selected ?: return inherited()
        if(style.christmas!=null)return style
        if(auto)return style.copy(finish=style.finish.withBloomFrom(PrefsHelper.glassFinish))
        val palette=PrefsHelper.iconPalette
        val tone=SurfaceTone.base()
        val finish=PrefsHelper.glassFinish
        resolved?.takeIf {it.base===style && it.palette==palette && it.tone==tone && it.finish==finish}?.let {return it.style}
        return geometry(style.copy(plateColor=PrefsHelper.plateColor(tone,saturation),
            filter=PrefsHelper.backdropFilter(processing.vibrancy,palette,useAutoPreset=false,useIconClearBrightness=false),
            finish=finish.copy(transparency=processing.transparency))).also {
                resolved=Resolved(style,palette,tone,finish,it)
            }
    }
    /** Blur radius actually used by the surface (0: the blur switch is off). */
    fun radius()=if(hasOwnAppearance)processing.radius else if(PrefsHelper.colorOnly)0 else PrefsHelper.blurRadius
    fun update(bundle:Bundle):Boolean {
        val signature=ArrayList<Any>()
        val autoKey=SettingsProvider.KEY_DOCK_AUTO_APPEARANCE
        val autoDock=keys===DockSettingsKeys && bundle.getBoolean(autoKey,SettingsDefaults.boolean(autoKey))
        val separate=bundle.getBoolean(keys.own,false)
        val automaticFolder=folder && PrefsHelper.iconPalette.autoLook>=0
        signature.add(autoDock)
        signature.add(separate)
        val sharedChristmas=PrefsHelper.christmas.takeIf {PrefsHelper.blurStyle==MaterialMode.CHRISTMAS}
        fun number(key:String,max:Int)=bundle.getInt(keys.key(key),SettingsDefaults.integer(key)).coerceIn(0,max)
        fun bool(key:String)=bundle.getBoolean(keys.key(key),SettingsDefaults.boolean(key))
        val developer=bundle.getBoolean(SettingsProvider.KEY_DEVELOPER_MODE,false)
        val tone=bool(SettingsProvider.KEY_BLUR_TONE_ENABLED)
        val quality=if(developer)number(SettingsProvider.KEY_BLUR_QUALITY,100)else 0
        val mode=MaterialMode.normalize(number(SettingsProvider.KEY_BLUR_STYLE,MaterialMode.CHRISTMAS))
        val ownChristmas=Build.VERSION.SDK_INT>=33 && separate && mode==MaterialMode.CHRISTMAS
        val scopedWinter=if(ownChristmas)ChristmasGlass.read(bundle).copy(
            blur=bool(SettingsProvider.KEY_BLUR_RADIUS_ENABLED),
            blurSize=number(SettingsProvider.KEY_BLUR_RADIUS,50),
            plateOpacity=if(tone)number(SettingsProvider.KEY_BG_OPACITY,100)else 0
        )else null
        val winter=if(autoDock)sharedChristmas else scopedWinter
        if(winter!=null){signature.add(winter);signature.add(winterProcessing(winter,bundle));signature.add(PrefsHelper.iconPalette)}
        if(separate && !autoDock){
            signature.add(bundle.getBoolean(SettingsProvider.KEY_DEVELOPER_MODE,false))
            if(folder)signature.add(automaticFolder)
            signature.add(bundle.getInt(SettingsProvider.KEY_BLUR_TRANSPARENCY,SettingsDefaults.integer(SettingsProvider.KEY_BLUR_TRANSPARENCY)))
            keys.integers.forEach {signature.add(bundle.getInt(keys.key(it),SettingsDefaults.integer(it)))}
            keys.booleans.forEach {signature.add(bundle.getBoolean(keys.key(it),SettingsDefaults.boolean(it)))}
        }
        if(stamp==signature)return false
        stamp=signature
        auto=autoDock
        own=separate
        if(winter!=null){
            val ownWinter=!autoDock && scopedWinter!=null
            processing=if(ownWinter) Processing(winter.blurRadius,quality,
                if(tone)number(SettingsProvider.KEY_BLUR_VIBRANCY,200)else 0,
                if(tone)number(SettingsProvider.KEY_BLUR_LIGHTENING,100)else 50,false)
                else winterProcessing(winter,bundle)
            val tint=if(ownWinter)PrefsHelper.plateColor(SurfaceTone.base(),
                if(tone)number(SettingsProvider.KEY_BLUR_SATURATION,200)else 100) else 0
            val settings=if(ownWinter)winter else winter.copy(plateOpacity=-1)
            selected=geometry(TransparentGlass.style.copy(folder=folder,plateColor=tint).withChristmas(settings))
            resolved=null
            return true
        }
        if(autoDock) {
            processing=TransparentGlass.processing
            selected=geometry(TransparentGlass.style)
            return true
        }
        if(!separate){
            selected=null
            resolved=null
            return true
        }
        val colorOnly=mode==SettingsProvider.BLUR_STYLE_COLOR
        val radius=if(!colorOnly && bool(SettingsProvider.KEY_BLUR_RADIUS_ENABLED))number(SettingsProvider.KEY_BLUR_RADIUS,50)else 0
        val kyant=!colorOnly && Build.VERSION.SDK_INT>=33
        val liquid=kyant && mode!=SettingsProvider.BLUR_STYLE_FROSTED
        val vibrancy=if(tone)number(SettingsProvider.KEY_BLUR_VIBRANCY,200)else 0
        val transparency=MaterialMode.blurTransparency(mode,automaticFolder,developer,
            bundle.getInt(SettingsProvider.KEY_BLUR_TRANSPARENCY,SettingsDefaults.integer(SettingsProvider.KEY_BLUR_TRANSPARENCY)),
            AutoIconStyle.value(bundle,AutoIconStyle.TRANSPARENCY))
        processing=Processing(radius,quality,vibrancy,if(tone)number(SettingsProvider.KEY_BLUR_LIGHTENING,100)else 50,liquid,kyant,transparency)
        saturation=if(tone)number(SettingsProvider.KEY_BLUR_SATURATION,200)else 100
        selected=GlassStyle(liquid,number(SettingsProvider.KEY_LIQUID_WIDTH,100),
            number(SettingsProvider.KEY_LIQUID_DISTORTION,300),radius,if(tone)number(SettingsProvider.KEY_BG_OPACITY,100)else 0,
            null,folder,
            PrefsHelper.plateColor(PrefsHelper.iconPalette.background,saturation),
            colorOnly=colorOnly,
            kyant=if(kyant)KyantOptics.read(bundle,keys::key).forMode(mode)else null)
        return true
    }

    protected fun winterProcessing(winter:ChristmasGlass,bundle:Bundle):Processing {
        val developer=bundle.getBoolean(SettingsProvider.KEY_DEVELOPER_MODE,false)
        val quality=if(developer)bundle.getInt(SettingsProvider.KEY_BLUR_QUALITY,SettingsDefaults.integer(SettingsProvider.KEY_BLUR_QUALITY)) else 0
        val transparency=MaterialMode.blurTransparency(MaterialMode.CHRISTMAS,true,developer,0,
            AutoIconStyle.value(bundle,AutoIconStyle.TRANSPARENCY))
        return Processing(winter.blurRadius,quality,AutoIconStyle.backdropVibrancy(bundle),
            AutoIconStyle.christmasBlurLightening(bundle),false,transparency=transparency)
    }
}

internal object TransparentGlass {
    private val refract = Build.VERSION.SDK_INT >= 33
    private val transparency = if(refract) SettingsDefaults.integer(SettingsProvider.KEY_BLUR_TRANSPARENCY) else 0
    val processing = ScopedGlassSettings.Processing(6,0,25,50,refract,refract,transparency)
    val style = GlassStyle(refract,0,0,processing.radius,0,null,plateColor=0,
        kyant=KyantOptics.automatic.takeIf {refract},finish=GlassFinish(transparency))
    val folderStyle = style.copy(folder=true,folderBackdrop=FolderBackdrop.TRANSPARENT)
}

internal object FolderSettings:ScopedGlassSettings(FolderSettingsKeys,true) {
    @Volatile private var automatic = false
    @Volatile private var transparent = false
    @Volatile var transparentProcessing = TransparentGlass.processing
        private set
    @Volatile private var transparentStyle = TransparentGlass.folderStyle
    val needsTransparentBackdrop get() = transparent && transparentStyle.needsBackdrop

    fun updateFolder(bundle: Bundle): Boolean {
        val nextAutomatic = PrefsHelper.iconPalette.autoLook >= 0
        val ownSettings=bundle.getBoolean(FolderSettingsKeys.OWN)
        val matchIcons=bundle.getBoolean(SettingsProvider.KEY_AUTO_FOLDER_TINT)
        val nextTransparent = if (nextAutomatic)
            FolderSettingsKeys.automaticMode(ownSettings,matchIcons)==FolderSettingsKeys.TRANSPARENT
            else bundle.getBoolean(SettingsProvider.KEY_CUSTOM_FOLDER_TRANSPARENT)
        val radius = when {
            !nextTransparent || PrefsHelper.colorOnly -> 0
            nextAutomatic -> if(AutoIconStyle.enabled(bundle,AutoIconStyle.BACKGROUND)) AutoIconStyle.blurRadius(bundle) else 0
            bundle.getBoolean(SettingsProvider.KEY_BLUR_ENABLED,SettingsDefaults.boolean(SettingsProvider.KEY_BLUR_ENABLED)) &&
                bundle.getBoolean(SettingsProvider.KEY_BLUR_RADIUS_ENABLED,SettingsDefaults.boolean(SettingsProvider.KEY_BLUR_RADIUS_ENABLED)) ->
                bundle.getInt(SettingsProvider.KEY_BLUR_RADIUS,SettingsDefaults.integer(SettingsProvider.KEY_BLUR_RADIUS)).coerceIn(0,50)
            else -> 0
        }
        val mode=PrefsHelper.blurStyle
        val liquid=PrefsHelper.liquidGlass
        val kyant=PrefsHelper.kyantGlass
        val winter=PrefsHelper.christmas.takeIf {nextTransparent && mode==MaterialMode.CHRISTMAS}
            ?.copy(plateOpacity=0)
        val nextProcessing=when {
            winter!=null -> winterProcessing(winter,bundle)
            nextTransparent -> TransparentGlass.processing.copy(radius=radius,liquid=liquid,kyant=kyant,
                transparency=if(liquid)TransparentGlass.processing.transparency else 0)
            else -> TransparentGlass.processing
        }
        val nextStyle=if(!nextTransparent)TransparentGlass.folderStyle else {
            val optics=TransparentGlass.folderStyle.kyant?.takeIf {kyant}?.copy(width=PrefsHelper.kyant.width,
                distortion=PrefsHelper.kyant.distortion,highlight=PrefsHelper.kyant.highlight)?.forMode(mode)
            val style=TransparentGlass.folderStyle.copy(liquid=liquid,radius=nextProcessing.radius,
                colorOnly=PrefsHelper.colorOnly,kyant=optics,finish=GlassFinish(nextProcessing.transparency))
            if(winter!=null)style.withChristmas(winter)else style
        }
        val changed = automatic != nextAutomatic || transparent != nextTransparent || transparentProcessing!=nextProcessing ||
            transparentStyle!=nextStyle
        if(changed){
            transparentStyle=nextStyle
            transparentProcessing=nextProcessing
        }
        automatic = nextAutomatic
        transparent = nextTransparent
        val scopedChanged = update(bundle)
        return changed || scopedChanged
    }

    fun regularStyle(): GlassStyle = when {
        transparent -> transparentStyle.let {
            if(it.christmas!=null)it else it.copy(finish=it.finish.withBloomFrom(PrefsHelper.glassFinish))
        }
        automatic && !own -> GlassStyle.icons().copy(folder=true,folderBackdrop=FolderBackdrop.ICON)
        else -> style()
    }

    fun processingFor(style: GlassStyle): Processing? = when(style.folderBackdrop){
        FolderBackdrop.TRANSPARENT -> transparentProcessing
        FolderBackdrop.ICON -> null
        FolderBackdrop.OWN -> processing.takeIf { own }
    }
}

internal object DockSettings:ScopedGlassSettings(DockSettingsKeys,false)
