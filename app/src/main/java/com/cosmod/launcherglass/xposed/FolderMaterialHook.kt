package com.cosmod.launcherglass.xposed

import android.content.Context
import android.graphics.*
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.ImageView
import com.cosmod.launcherglass.util.GlassLogger
import com.cosmod.launcherglass.bridge.*
import java.lang.ref.WeakReference
import java.util.WeakHashMap
import java.util.function.BiConsumer

/** Replace the folder material producer, not just the pixels above OEM blur. */
internal object FolderMaterialHook {
    private data class State(val context:WeakReference<Context>,val view:WeakReference<View>,val activity:WeakReference<Any>)
    private val backgrounds=WeakHashMap<Any,State>()
    private val panels=WeakHashMap<ImageView,Drawable?>()
    private val main=Handler(Looper.getMainLooper())
    private val converted=WeakHashMap<Any,Boolean>()
    private var geometryRevision=0L
    internal class LongContour(private val path:Path, private val bounds:Rect, val radius:Float){
        fun fit(target:Rect, rotate:Boolean):Path {
            val matrix=Matrix().apply {
                setTranslate(-bounds.exactCenterX(),-bounds.exactCenterY())
                if(rotate)postRotate(90f)
                val width=if(rotate)bounds.height()else bounds.width()
                val height=if(rotate)bounds.width()else bounds.height()
                postScale(target.width().toFloat()/width,target.height().toFloat()/height)
                postTranslate(target.exactCenterX(),target.exactCenterY())
            }
            return Path().also {path.transform(matrix,it)}
        }
        fun radiusAt(target:Rect)=radius*minOf(target.width(),target.height())/minOf(bounds.width(),bounds.height())
    }
    @Volatile private var horizontal:LongContour?=null
    @Volatile private var vertical:LongContour?=null
    private var stockPolicy=WeakReference<Drawable>(null)
    private val policyContours=LinkedHashMap<List<Int>,LongContour>()
    fun invalidateGeometry(){geometryRevision++;horizontal=null;vertical=null;stockPolicy.clear();policyContours.clear()}
    fun policyContour(bounds:Rect,radius:Float):LongContour? {
        val policy=stockPolicy.get() ?: return null
        val key=listOf(bounds.left,bounds.top,bounds.right,bounds.bottom,java.lang.Float.floatToIntBits(radius))
        policyContours[key]?.let {return it}
        val path=NativeFolderPath.policyPath(policy,bounds,radius) ?: return null
        if(policyContours.size>=12)policyContours.clear()
        return LongContour(path,Rect(bounds),radius).also {policyContours[key]=it}
    }
    fun longContour(sx:Int,sy:Int):LongContour? {
        if(sx==2 && sy==1)return horizontal
        if(sx==1 && sy==2)return vertical
        return null
    }
    private fun rememberLongContour(view:View?,sx:Int,sy:Int,bounds:Rect,radius:Float,path:Path){
        if(view==null || shortcut(view) || sx+sy!=3 || minOf(sx,sy)!=1 ||
            bounds.isEmpty || longContour(sx,sy)!=null || Looper.myLooper()!=Looper.getMainLooper())return
        val contour=LongContour(Path(path),Rect(bounds),radius)
        if(sx==2)horizontal=contour else vertical=contour
        MultiIconMaterialHook.invalidateContours()
        GlassLogger.i("FolderMaterial","Shared long-folder contour: ${sx}x$sy, radius=$radius, bounds=$bounds")
    }
    private fun enabled()=PrefsHelper.enabled && PrefsHelper.blurEnabled && PrefsHelper.folderBlurEnabled
    private fun shortcut(view:View?)=view?.javaClass?.name=="com.android.launcher3.viewcontainer.ShortcutContainer"
    private fun enabled(view:View?)=enabled()
    private fun field(owner:Any,name:String):Any?=try {HookReflection.getObjectField(owner,name)}catch(_:Throwable){null}
    private class Material(val source:WeakReference<View>,val owner:WeakReference<Any>?,val fallback:Drawable?,val nativePolicy:Drawable?=null):Drawable(){
        private var opacity=255
        private var logged=false
        private val cachedBounds=Rect()
        private val cachedPath=Path()
        private var cachedMask:Bitmap?=null
        private var cachedRadius=Float.NaN
        private var cachedInfo:Any?=null
        private var cachedSpanX=0
        private var cachedSpanY=0
        private var cachedRevision=-1L
        private var cachedTemplate:LongContour?=null
        private var pathFingerprint:Long?=null
        // Called only from the owner's current onDraw. Scheduling another
        // invalidation here would request a new frame for a value already
        // applied to this one.
        fun setDrawOpacity(alpha:Int){opacity=alpha.coerceIn(0,255)}
        // The drawing view, when known. A folder drag sets this drawable as the
        // DragView background, which moves Drawable.callback to that ImageView;
        // after the drop a stale callback would map the folder plate onto the
        // detached DragView and route its invalidations there.
        var drawingHost:View?=null
        // Set while OplusPreviewBackground.drawBackground(Canvas) runs: the
        // canvas belongs to [drawingHost] and may be translated (a CellLayout
        // delegated drawing places the plate at the hovered cell).
        var localDraw=false
        fun preparePanelContour(view:View) {
            if(!PrefsHelper.optimizeFolderRendering || !enabled(view) || view.width<=0 || view.height<=0)return
            val old=Rect(bounds)
            try {
                setBounds(0,0,view.width,view.height)
                val radius=radius(null)
                updateContour(view,null,null,radius,1,1)
                val path=cachedPath.takeIf {cachedMask==null && !it.isEmpty}
                SurfaceMaterial.preparePanelContour(view,bounds,radius,path,cachedMask,
                    fallback.takeIf {cachedPath.isEmpty},pathFingerprint,FolderSettings.regularStyle())
            }finally{bounds=old}
        }
        private fun radius(native:Any?):Float {
            val old=fallback?.bounds?.let(::Rect)
            val outline=Outline()
            try {fallback?.bounds=bounds;fallback?.getOutline(outline)}finally{if(old!=null)fallback?.bounds=old}
            return try {native?.let {HookReflection.getFloatField(it,"mRadius")}}catch(_:Throwable){null}
                ?: outline.radius.coerceAtLeast(0f)
        }
        override fun draw(canvas:Canvas){
            val host=callback as? View
            val view=drawingHost ?: host?.takeIf {it.background===this || (it as? ImageView)?.drawable===this} ?: source.get() ?: host ?: return
            if(!enabled(source.get())) {fallback?.bounds=bounds;fallback?.draw(canvas);return}
            val native=owner?.get()
            val radius=radius(native)
            val span=if(native!=null)field(native,"mCreateSpanXY") as? IntArray else null
            val info=source.get()?.tag
            val sx=(try {info?.let {HookReflection.callMethod(it,"getSpanX")} as? Int}catch(_:Throwable){null}) ?: span?.getOrNull(0) ?: 1
            val sy=(try {info?.let {HookReflection.callMethod(it,"getSpanY")} as? Int}catch(_:Throwable){null}) ?: span?.getOrNull(1) ?: 1
            val path=cachedPath
            val long=if(shortcut(source.get()))MultiIconMaterialHook.sharedContour(bounds,radius,sx,sy)else null
            updateContour(view,native,info,radius,sx,sy,long)
            if(!logged){logged=true;GlassLogger.i("FolderMaterial","Native shape: radius=$radius, path=${!path.isEmpty}, nativePolicy=${nativePolicy!=null}, alphaMask=${cachedMask!=null}, bounds=$bounds, callback=${callback?.javaClass?.simpleName}")}
            @Suppress("DEPRECATION")
            val local=if(localDraw && canvas.isHardwareAccelerated)RectF(bounds).also {canvas.matrix.mapRect(it)}else null
            val previewSource = source.get()?.takeIf {
                native != null && !localDraw && sx == sy &&
                    (view === it || view.javaClass.name.endsWith(".FolderRoundImageView"))
            }
            val style=if(shortcut(source.get()))FolderSettings.style() else FolderSettings.regularStyle()
            if(!SurfaceMaterial.draw(canvas,bounds,view,this,long?.materialRadius ?: radius,if(cachedMask==null)path.takeUnless {it.isEmpty}else null,alpha=opacity,style=style,nativeShape=if(path.isEmpty)fallback else null,nativeMask=cachedMask,pathFingerprint=pathFingerprint,
                    local=local,fallback=fallback,folderPreviewSource=previewSource,folderPreviewSpan=sx)){
                val saved=canvas.save()
                val previous=fallback?.bounds?.let(::Rect)
                try {
                    if(cachedMask==null && !path.isEmpty)canvas.clipPath(path)
                    fallback?.bounds=bounds;fallback?.draw(canvas)
                }finally{if(previous!=null)fallback?.bounds=previous;canvas.restoreToCount(saved)}
            }
        }
        private fun updateContour(view:View,native:Any?,info:Any?,radius:Float,sx:Int,sy:Int,
            long:MultiIconMaterialHook.Contour?=null) {
            val path=cachedPath
            if(cachedBounds!=bounds || cachedRadius!=radius || cachedInfo!==info || cachedSpanX!=sx || cachedSpanY!=sy ||
                cachedRevision!=geometryRevision || cachedTemplate!==long?.template){
            path.reset()
            (long?.sharedPath() ?: NativeFolderPath.policyPath(nativePolicy,bounds,radius))?.let {
                path.set(it)
                if(long==null && nativePolicy!=null && stockPolicy.get()==null){
                    stockPolicy=WeakReference(nativePolicy)
                    MultiIconMaterialHook.invalidateContours()
                }
                if(long==null)rememberLongContour(source.get(),sx,sy,bounds,radius,it)
            }
            cachedMask=if(path.isEmpty)NativeFolderPath.drawableMask(fallback,bounds)else null
            pathFingerprint=null
            if(!path.isEmpty)pathFingerprint=SurfaceMaterial.descriptor("gpuCornerPolicy",nativePolicy?.javaClass?.name,sx,sy,long?.template)
            @Suppress("UNCHECKED_CAST")
            val clip=field(view,"mSmoothClipPathFunction") as? BiConsumer<Path,RectF>
            if(path.isEmpty && clip!=null)try {
                clip.accept(path,RectF(bounds))
                if(!path.isEmpty)pathFingerprint=SurfaceMaterial.descriptor("smooth",System.identityHashCode(clip))
            }catch(_:Throwable){}
            if(path.isEmpty && native!=null && NativeFolderPath.create(view,path,RectF(bounds),radius,sx,sy))
                pathFingerprint=SurfaceMaterial.descriptor("icon",sx,sy)
            val fill=if(path.isEmpty)NativeFolderPath.fill(fallback,bounds)else null
            if(fill!=null){
                if(path.isEmpty)path.set(fill)else path.op(fill,Path.Op.INTERSECT)
                pathFingerprint=SurfaceMaterial.descriptor(pathFingerprint,"fill",fallback?.javaClass?.name,sx,sy)
            }
            cachedBounds.set(bounds);cachedRadius=radius;cachedInfo=info;cachedSpanX=sx;cachedSpanY=sy;cachedRevision=geometryRevision
            cachedTemplate=long?.template
            }
        }
        override fun setAlpha(alpha:Int){if(opacity!=alpha){opacity=alpha;invalidateSelf()}}
        override fun getAlpha()=opacity
        override fun setColorFilter(filter:ColorFilter?){}
        @Deprecated("Deprecated in Java")override fun getOpacity()=PixelFormat.TRANSLUCENT
    }
    private fun replace(owner:Any,view:View):Boolean {
        if(field(owner,"mBgDrawable") is Material)return true
        // Preserve the complete producer policy, not a partially initialized
        // clone. Its optical path uses the exact OEM host/type/weight rules.
        val nativePolicy=field(field(owner,"mBgDrawable") ?: owner,"mDefaultDrawable") as? Drawable
        val controller=field(owner,"mBlurProp")
        // Retire the producer and animation subscription before dropping its
        // drawable. A hidden native blur would still spend GPU/capture work.
        if(controller!=null){
            // 17.5 moved lifecycle cleanup into recycle(); the old explicit
            // unregister entry point no longer exists on its controller.
            generateSequence(controller.javaClass as Class<*>?){it.superclass}
                .flatMap {it.declaredMethods.asSequence()}
                .firstOrNull {it.name=="unRegisterBlurTransitionAnim" && it.parameterCount==0}
                ?.apply {isAccessible=true}?.invoke(controller)
            HookReflection.callMethod(controller,"recycle")
            HookReflection.setObjectField(owner,"mBlurProp",null)
        }
        val fallback=try {HookReflection.callMethod(owner,"getNormalDrawable",view.context) as? Drawable}catch(_:Throwable){null}
        HookReflection.setObjectField(owner,"mBgDrawable",Material(WeakReference(view),WeakReference(owner),fallback,nativePolicy))
        GlassLogger.i("FolderMaterial","Custom plate installed; native controller retired=${controller!=null}")
        return true
    }
    fun attachShortcut(view:View){
        if(!enabled(view))return
        val background=NativeIconAccess.field(view,"previewBackground") ?: NativeIconAccess.call(view,"getPreviewBackground") ?: return
        if(field(background,"mBgDrawable") is Material)return
        val activity=NativeIconAccess.call(view,"getLauncher") ?: return
        backgrounds[background]=State(WeakReference(view.context),WeakReference(view),WeakReference(activity))
        // On Launcher 17.3.9 setBackground takes IGroupView, while
        // ShortcutContainer does not implement it. Replacement installs the
        // material in mBgDrawable; the separate GridRecyclerView owns the
        // normal shortcut plate. Never call the incompatible folder overload.
        replace(background,view)
    }
    fun onSettingsChanged(){
        if(Looper.myLooper()!=Looper.getMainLooper()){main.post {onSettingsChanged()};return}
        // Color/material changes do not change the launcher's native contour.
        // Dropping the long-folder templates here made shortcut clusters fall
        // back to their more rounded grid radius until a long folder redrew.
        geometryRevision++
        for((background,state) in backgrounds.strongSnapshot()){
            val view=state.view.get() ?: continue
            val custom=field(background,"mBgDrawable") is Material
            if(custom==enabled(view))continue
            try {
                val context=state.context.get() ?: continue
                val activity=state.activity.get() ?: continue
                HookReflection.callMethod(background,"initBgDrawable",context,view,activity)
                view.invalidate()
                GlassLogger.i("FolderMaterial",if(enabled())"Native folder blur disabled" else "Native folder blur restored")
            }catch(t:Throwable){GlassLogger.e("FolderMaterial","Folder producer switch failed",t)}
        }
        for((view,original) in panels.strongSnapshot()){
            if(enabled() && view.background !is Material)view.background=Material(WeakReference(view),null,original)
            else if(!enabled() && view.background is Material)view.background=original
            (view.background as? Material)?.preparePanelContour(view)
            view.invalidate()
        }
    }
    fun install(loader:ClassLoader){
        FolderMaterialMotion.install(loader)
        val type=HookReflection.findClassIfExists("com.android.launcher3.folder.OplusPreviewBackground",loader) ?: return
        HookReflection.findClassIfExists("com.android.launcher3.folder.FolderRoundImageView",loader)?.let {image ->
            ModuleHooks.hookAllMethods(image,"onDraw",object:HookCallback(){
                override fun beforeHookedMethod(param:MethodHookParam){
                    val view=param.thisObject as? ImageView ?: return
                    val material=view.drawable as? Material ?: return
                    val canvas=param.args.firstOrNull() as? Canvas ?: return
                    if(!enabled(material.source.get()))return
                    // The non-blur ImageView branch would clip our exact native
                    // contour a second time using the older fallback shape.
                    material.setBounds(0,0,view.width,view.height)
                    val cover = if(field(view,"mDrawCoverDrawable")==true) field(view,"mCoverDrawable") as? Drawable else null
                    if(cover!=null){
                        cover.bounds=material.bounds;cover.draw(canvas)
                    }
                    // Cover alpha is transient. Do not retain the final faded-out
                    // value after the OEM stops drawing its transition cover.
                    material.setDrawOpacity(255-(cover?.alpha ?: 0))
                    // Reclaim invalidations from a finished folder DragView.
                    if(material.callback!==view && (material.callback as? View)?.isAttachedToWindow!=true)material.callback=view
                    material.drawingHost=view
                    try {material.draw(canvas)}finally{material.drawingHost=null}
                    param.result=null
                }
            })
        }
        ModuleHooks.hookAllMethods(type,"drawBackground",object:HookCallback(){
            override fun beforeHookedMethod(param:MethodHookParam){
                if(com.cosmod.launcherglass.util.LauncherMethodResolver.isViewBackground(param.method as java.lang.reflect.Method,View::class.java)){
                    // drawBackground(Canvas) also runs as a CellLayout delegated
                    // drawing (folder creation / accept hover). The canvas then
                    // belongs to the CellLayout, translated to the cell, so the
                    // sample position must follow that view, not the folder icon.
                    val material=field(param.thisObject,"mBgDrawable") as? Material ?: return
                    val host=(param.args.getOrNull(1) as? View) ?: (field(param.thisObject,"mDrawingDelegate") as? View) ?: field(param.thisObject,"mInvalidateDelegate") as? View
                    material.drawingHost=host;material.localDraw=host!=null
                    param.setObjectExtra("nativeViewBackground",true)
                    return
                }
                if(param.args.size<2)return
                val material=field(param.thisObject,"mBgDrawable") as? Material ?: return
                if(!enabled(material.source.get()))return
                val canvas=param.args.firstOrNull() as? Canvas ?: return
                val params=param.args.getOrNull(1) ?: return
                val view=field(param.thisObject,"mInvalidateDelegate") as? View ?: return
                try {
                    // Native hover/resize hides mBgView and enters this overload.
                    // Its stock new-blur branch accepts only BlurTransitionDrawable.
                    val converter=type.declaredMethods.firstOrNull {it.name=="toConvertBgBounds" && it.parameterCount==2 &&
                        it.parameterTypes[0].isInstance(params) && it.parameterTypes[1].isInstance(view)}
                    val bounds=if(converter!=null){
                        converter.isAccessible=true
                        converter.invoke(null,params,view) as? Rect ?: return
                    }else{
                        fun number(name:String)=(NativeIconAccess.call(params,name) as Number).toFloat()
                        val folder=HookReflection.findClassIfExists("com.android.launcher3.folder.FolderIcon",loader)
                        val mirrored=folder?.isInstance(view)==true && field(view,"mIsResizeFrameShow")==true &&
                            HookReflection.callStaticMethod(HookReflection.findClass("com.android.launcher3.Utilities",loader),"isRtl",view.resources)==true
                        val legacy=com.cosmod.launcherglass.util.LegacyFolderBounds.from(number("getX"),number("getY"),
                            number("getSizeX"),number("getSizeY"),view.width,mirrored)
                        Rect(legacy.left,legacy.top,legacy.right,legacy.bottom)
                    }
                    val radius=(HookReflection.callMethod(params,"getRadius") as? Number)?.toFloat() ?: return
                    val info=param.args.getOrNull(2) ?: view.tag
                    val sx=(info?.let {HookReflection.callMethod(it,"getSpanX")} as? Int) ?: 1
                    val sy=(info?.let {HookReflection.callMethod(it,"getSpanY")} as? Int) ?: 1
                    val long=if(shortcut(material.source.get()))MultiIconMaterialHook.sharedContour(bounds,radius,sx,sy)else null
                    val path=long?.sharedPath() ?: NativeFolderPath.policyPath(material.nativePolicy,bounds,radius) ?: Path().also {
                        NativeFolderPath.create(view,it,RectF(bounds),radius,sx,sy)
                    }
                    val fingerprint=SurfaceMaterial.descriptor("nativeClip",sx,sy,material.fallback?.javaClass?.name,long?.template)
                    val style=if(shortcut(material.source.get()))FolderSettings.style() else FolderSettings.regularStyle()
                    if(SurfaceMaterial.draw(canvas,bounds,view,material,long?.materialRadius ?: radius,path.takeUnless {it.isEmpty},alpha=material.alpha,
                        style=style,nativeShape=if(path.isEmpty)material.fallback else null,pathFingerprint=fingerprint,fallback=material.fallback)){
                        if(converted.put(param.thisObject,true)==null)GlassLogger.i("FolderMaterial","Native hover/resize material: bounds=$bounds, radius=$radius")
                    }else{
                        val fallback=material.fallback ?: return
                        val old=Rect(fallback.bounds)
                        val saved=canvas.saveLayerAlpha(RectF(bounds),material.alpha)
                        try {fallback.bounds=bounds;fallback.draw(canvas)}finally{fallback.bounds=old;canvas.restoreToCount(saved)}
                    }
                    param.result=null
                }catch(t:Throwable){GlassLogger.limited("FolderMaterial","convertedFailure"){"Converted native material unavailable; stock draw kept: ${t.javaClass.simpleName}: ${t.message}"}}
            }
            override fun afterHookedMethod(param:MethodHookParam){
                if(param.getObjectExtra("nativeViewBackground")!=true)return
                val material=field(param.thisObject,"mBgDrawable") as? Material ?: return
                material.drawingHost=null;material.localDraw=false
            }
        })
        ModuleHooks.hookAllMethods(type,"initBgDrawable",object:HookCallback(){
            override fun beforeHookedMethod(param:MethodHookParam){
                val context=param.args.getOrNull(0) as? Context ?: return
                val view=param.args.getOrNull(1) as? View ?: return
                val activity=param.args.getOrNull(2) ?: return
                backgrounds[param.thisObject]=State(WeakReference(context),WeakReference(view),WeakReference(activity))
            }
            override fun afterHookedMethod(param:MethodHookParam){
                if(param.hasThrowable())return
                val view=param.args.getOrNull(1) as? View ?: return
                if(!enabled(view))return
                try {
                    if(field(param.thisObject,"mBgDrawable") !is Material){
                        replace(param.thisObject,view)
                        HookReflection.callMethod(param.thisObject,"setBackground",view)
                    }
                }catch(t:Throwable){GlassLogger.e("FolderMaterial","Folder attachment failed",t)}
            }
        })
        ModuleHooks.hookAllMethods(type,"initBlurDrawable",object:HookCallback(){
            override fun afterHookedMethod(param:MethodHookParam){
                if(param.hasThrowable())return
                val view=param.args.getOrNull(1) as? View ?: return
                if(!enabled(view))return
                try {replace(param.thisObject,view)}
                catch(t:Throwable){GlassLogger.e("FolderMaterial","Native producer retirement failed",t)}
            }
        })
        val folder=HookReflection.findClassIfExists("com.android.launcher3.folder.OplusFolder",loader)
        if(folder!=null)ModuleHooks.hookAllMethods(folder,"onFinishInflate",object:HookCallback(){
            override fun afterHookedMethod(param:MethodHookParam){
                for(name in listOf("mContentBackground","mContentAnimationBackground")){
                    val view=field(param.thisObject,name) as? ImageView ?: continue
                    panels[view]=view.background
                    if(enabled())view.background=Material(WeakReference(view),null,view.background)
                    view.addOnLayoutChangeListener { panel,l,t,r,b,ol,ot,or,ob ->
                        if(r-l!=or-ol || b-t!=ob-ot)(panel.background as? Material)?.preparePanelContour(panel)
                    }
                }
            }
        })
        // Full-workspace blur belongs to the launcher transition controller.
        // Only folder plate producers above are replaced by our material.
    }
}
