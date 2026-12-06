package com.cosmod.launcherglass.xposed

import android.content.res.Resources
import android.graphics.*
import android.os.Build
import android.os.Bundle
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.WeakHashMap
import androidx.annotation.RequiresApi
import com.cosmod.launcherglass.util.AutoIconStyle as Auto
import com.cosmod.launcherglass.util.FastBlur
import com.cosmod.launcherglass.util.GlassLogger
import kotlin.math.*
import kotlin.random.Random

data class ChristmasGlass(
    val blur: Boolean,
    val blurSize: Int,
    val plateOpacity: Int,
    val frost: Int,
    val cracks: Int,
    val crackTransparency: Int,
    val rim: Int,
    val refraction: Int,
    val frostAmount: Int,
    val rimAmount: Int,
    val bloomStrength: Int,
    val bloomSpread: Int,
    val bloomLayer: Int,
    val hue: Int,
    val saturation: Int,
    val brightness: Int,
    val seed: Int
) {
    val blurRadius get() = if (blur) blurSize else 0
    internal val color = Color.HSVToColor(floatArrayOf(hue.toFloat(), saturation * .01f, brightness * .01f))

    companion object {
        internal fun read(bundle: Bundle? = null): ChristmasGlass {
            fun value(key:String)=bundle?.let {Auto.value(it,key)} ?: Auto.defaults.getValue(key)
            fun enabled(key:String)=bundle?.let {Auto.enabled(it,key)} ?: Auto.switches.getValue(key)
            return ChristmasGlass(
                blur = enabled(Auto.CHRISTMAS_BLUR),
                blurSize = value(Auto.CHRISTMAS_BLUR_RADIUS),
                plateOpacity = if (enabled(Auto.TONE)) value(Auto.OPACITY) else -1,
                frost = value(Auto.CHRISTMAS_FROST),
                cracks = value(Auto.CHRISTMAS_CRACKS),
                crackTransparency = value(Auto.CHRISTMAS_CRACK_TRANSPARENCY),
                rim = value(Auto.CHRISTMAS_RIM),
                refraction = value(Auto.CHRISTMAS_REFRACTION),
                frostAmount = value(Auto.CHRISTMAS_FROST_AMOUNT),
                rimAmount = value(Auto.CHRISTMAS_RIM_AMOUNT),
                bloomStrength = Auto.effectiveBloom(value(Auto.BLOOM_STRENGTH),value(Auto.BLOOM_SPREAD)),
                bloomSpread = value(Auto.BLOOM_SPREAD),
                bloomLayer = value(Auto.BLOOM_LAYER),
                hue = value(Auto.CHRISTMAS_HUE),
                saturation = value(Auto.CHRISTMAS_SATURATION),
                brightness = value(Auto.CHRISTMAS_BRIGHTNESS),
                seed = value(Auto.CHRISTMAS_SEED)
            )
        }
    }
}

/** Shared procedural texture. Surface-local sampling uses dp, independent of mask resolution. */
internal object ChristmasMaterial {
    private const val SIZE=1024
    private const val TEXELS_PER_DP=2.5f
    private const val ATLAS_SEED = 0x23C71E
    private val glyphKeys = WeakHashMap<Bitmap, Int>()
    private val grain by lazy {createGrain()}
    private val frost by lazy {createFrost()}
    private val snow by lazy {createSnow()}
    private val fractures by lazy {createFractures()}
    private val frostGlow by lazy {createGlowMap(frost,7)}
    private val snowGlow by lazy {createGlowMap(snow,9)}
    private val frostGlowWide by lazy {createGlowMap(frost,15)}
    private val snowGlowWide by lazy {createGlowMap(snow,18)}
    private val fallbackFrost = android.util.LruCache<Int, Bitmap>(2)
    private val fallbackLock = Any()
    @RequiresApi(33)
    private class Inputs(val shader:RuntimeShader,val frost:BitmapShader,val grain:BitmapShader,
        val snow:BitmapShader,val fractures:BitmapShader) {
        var fieldImage:Bitmap?=null
        var field:BitmapShader?=null
        var filter:ColorMatrixColorFilter?=null
        var frostGlowShader:BitmapShader?=null
        var snowGlowShader:BitmapShader?=null
        var frostGlowWideShader:BitmapShader?=null
        var snowGlowWideShader:BitmapShader?=null
        val matrix=ColorMatrix()
    }
    private val inputs=ThreadLocal<Inputs>()
    @Volatile private var unavailable=false
    private val invisible by lazy {LinearGradient(0f,0f,1f,1f,Color.TRANSPARENT,Color.TRANSPARENT,Shader.TileMode.CLAMP)}

    private fun offset(identity: Int, revision: Int): PointF {
        val random = Random(identity xor (revision * 0x45D9F3B) xor ATLAS_SEED)
        return PointF(random.nextFloat() * SIZE, random.nextFloat() * SIZE)
    }

    @Synchronized
    fun glyphKey(glyph: Bitmap): Int = glyphKeys.getOrPut(glyph) {
        val readable = if (glyph.config == Bitmap.Config.HARDWARE) glyph.copy(Bitmap.Config.ARGB_8888, false) else glyph
        if (readable == null || readable.isRecycled) return@getOrPut 0
        var key = 1
        for (y in 0 until 12) for (x in 0 until 12) {
            val pixel = readable.getPixel((x * 2 + 1) * readable.width / 24, (y * 2 + 1) * readable.height / 24)
            key = key * 31 + (pixel ushr 29)
        }
        if (readable !== glyph) readable.recycle()
        key
    }

    /** Independent populations of complete fern clusters, in the RGB channels. */
    private fun createFrost(): Bitmap {
        val colors = IntArray(SIZE * SIZE) { Color.BLACK }
        val samples = IntArray(colors.size)
        for (layer in 0..2) {
            val mask = createFrostLayer(layer)
            mask.getPixels(samples, 0, SIZE, 0, 0, SIZE, SIZE)
            val shift = (2 - layer) * 8
            for (i in colors.indices) colors[i] = colors[i] or ((samples[i] ushr 24) shl shift)
            mask.recycle()
        }
        return Bitmap.createBitmap(colors, SIZE, SIZE, Bitmap.Config.ARGB_8888)
    }

    private fun createFrostLayer(layer: Int): Bitmap {
        val bitmap=Bitmap.createBitmap(SIZE,SIZE,Bitmap.Config.ARGB_8888)
        val canvas=Canvas(bitmap)
        val ink=Paint(Paint.ANTI_ALIAS_FLAG).apply {color=Color.WHITE;strokeCap=Paint.Cap.ROUND}
        val random=Random(ATLAS_SEED + layer * 9973)
        fun between(a:Float,b:Float)=a+(b-a)*random.nextFloat()
        fun grow(startX:Float,startY:Float,startAngle:Float,length:Float,width:Float,alpha:Int,depth:Int,lean:Float,branch:Random) {
            val steps=when(depth){3->12;2->7;1->4;else->2}
            val stride=length/steps
            var x=startX;var y=startY;var angle=startAngle
            for(step in 0 until steps){
                val t=(step+.5f)/steps
                angle+=branch.nextFloat()*.33f-.16f
                val nextX=x+cos(angle)*stride;val nextY=y+sin(angle)*stride
                ink.strokeWidth=(width*(1f-.85f*t)).coerceAtLeast(.32f)
                ink.alpha=(alpha*(1f-.44f*t)).roundToInt()
                canvas.drawLine(x,y,nextX,nextY,ink)
                x=nextX;y=nextY
                if(depth==0 || step==0 || step==steps-1 || branch.nextFloat()<.23f)continue
                val side=if(branch.nextFloat()<.69f)lean else -lean
                val fork=length*(.23f+branch.nextFloat()*.17f)*(1f-.7f*t)
                grow(x,y,angle+side*(.58f+branch.nextFloat()*.60f),fork,width*.61f,(alpha*.76f).toInt(),depth-1,side,branch)
                if(depth==3 && branch.nextBoolean())
                    grow(x,y,angle-side*(.63f+branch.nextFloat()*.40f),fork*.77f,width*.54f,(alpha*.57f).toInt(),2,-side,branch)
            }
        }
        // Wrap each cluster across the atlas seams. Surface crops can start anywhere.
        repeat(20){
            val rootX=between(0f,SIZE.toFloat());val rootY=between(0f,SIZE.toFloat())
            val angle=between(0f,(2*PI).toFloat())
            val count=random.nextInt(4,8)
            val seed=random.nextInt()
            val reach=210f
            for(oy in -1..1)for(ox in -1..1){
                val x=rootX+ox*SIZE;val y=rootY+oy*SIZE
                if(x !in -reach..(SIZE+reach) || y !in -reach..(SIZE+reach))continue
                val fork=Random(seed)
                val saved=canvas.save()
                canvas.translate(x,y)
                canvas.rotate(angle*180f/PI.toFloat())
                repeat(count){n ->
                    val across=(n-(count-1)/2f)*13f
                    // Keep identical growth on both sides of a seam.
                    val branchSeed=fork.nextInt()
                    val stem=Random(branchSeed)
                    grow(-stem.nextFloat()*19f,across,-.52f+stem.nextFloat()*1.02f,
                        56f+stem.nextFloat()*110f,1.25f+stem.nextFloat()*1.2f,164+stem.nextInt(67),3,
                        if(stem.nextBoolean())1f else -1f,stem)
                }
                canvas.restoreToCount(saved)
            }
        }
        return bitmap
    }

    private fun createSnow(): Bitmap {
        val bitmap=Bitmap.createBitmap(SIZE,SIZE,Bitmap.Config.ARGB_8888)
        val canvas=Canvas(bitmap)
        val ink=Paint(Paint.ANTI_ALIAS_FLAG).apply { color=Color.WHITE; strokeCap=Paint.Cap.ROUND }
        val random=Random(ATLAS_SEED xor 0xD82F)
        repeat(21) {
            val x=17f+random.nextFloat()*(SIZE-34f)
            val y=17f+random.nextFloat()*(SIZE-34f)
            val radius=8f+random.nextFloat()*6f
            val rotation=random.nextFloat()*(PI/3).toFloat()
            ink.strokeWidth=1.25f
            ink.alpha=225
            for (arm in 0 until 6) {
                val angle=rotation+arm*(PI/3).toFloat()
                val dx=cos(angle)
                val dy=sin(angle)
                canvas.drawLine(x,y,x+dx*radius,y+dy*radius,ink)
                for (fork in 0..1) {
                    val position=if(fork==0) .50f else .76f
                    val length=radius*(if(fork==0) .35f else .22f)
                    val px=x+dx*radius*position
                    val py=y+dy*radius*position
                    for (side in -1..1 step 2) {
                        val branch=angle+side*(PI/3).toFloat()
                        canvas.drawLine(px,py,px+cos(branch)*length,py+sin(branch)*length,ink)
                    }
                }
            }
        }
        return bitmap
    }

    private class FractureSegment(
        val x:Float, val y:Float, val dx:Float, val dy:Float,
        val start:Float, val end:Float, val depth:Float, val priority:Float
    ) {
        val inverseLengthSquared=1f/(dx*dx+dy*dy)
        private val inverseLength=sqrt(inverseLengthSquared)
        val normalX=-dy*inverseLength
        val normalY=dx*inverseLength
    }

    // Store local wall normals, distance, and the individual fracture's activation in the atlas.
    @android.annotation.SuppressLint("HalfFloat")
    private fun createFractures(): Bitmap {
        val side=512
        val binSize=32
        val binCount=SIZE/binSize
        val reach=38f
        val bins=Array(binCount*binCount) { ArrayList<FractureSegment>() }
        val random=Random(ATLAS_SEED xor 0x182A)
        fun between(low:Float,high:Float)=low+(high-low)*random.nextFloat()
        fun add(segment:FractureSegment) {
            for (wrapY in -1..1) for (wrapX in -1..1) {
                val x=segment.x+wrapX*SIZE
                val y=segment.y+wrapY*SIZE
                val left=min(x,x+segment.dx)-reach
                val right=max(x,x+segment.dx)+reach
                val top=min(y,y+segment.dy)-reach
                val bottom=max(y,y+segment.dy)+reach
                if(right<0f || left>=SIZE || bottom<0f || top>=SIZE)continue
                val entry=if(wrapX==0 && wrapY==0)segment else FractureSegment(x,y,segment.dx,segment.dy,
                    segment.start,segment.end,segment.depth,segment.priority)
                val firstRow=max(0,(top/binSize).toInt())
                val lastRow=min(binCount-1,(bottom/binSize).toInt())
                val firstColumn=max(0,(left/binSize).toInt())
                val lastColumn=min(binCount-1,(right/binSize).toInt())
                for (row in firstRow..lastRow) for (column in firstColumn..lastColumn) {
                    bins[row*binCount+column].add(entry)
                }
            }
        }
        fun grow(x:Float,y:Float,angle:Float,length:Float,depth:Float,priority:Float,canFork:Boolean) {
            var px=x
            var py=y
            var direction=angle
            var traveled=0f
            var forked=false
            val bend=between(-.16f,.16f)
            while(traveled<length) {
                val step=min(between(16f,53f),length-traveled)
                if(step<.1f)break
                val dx=cos(direction)*step
                val dy=sin(direction)*step
                add(FractureSegment(px,py,dx,dy,traveled/length,(traveled+step)/length,depth,priority))
                traveled+=step
                px+=dx
                py+=dy
                if(canFork && !forked && traveled>length*.20f && traveled<length*.78f && random.nextFloat()<.58f) {
                    val sign=if(random.nextBoolean())1f else -1f
                    grow(px,py,direction+sign*between(.35f,.94f),length*between(.23f,.58f),
                        depth*between(.27f,.52f),priority,false)
                    forked=true
                }
                direction+=bend+between(-.28f,.28f)
            }
        }
        repeat(33) {
            val x=between(0f,SIZE.toFloat())
            val y=between(0f,SIZE.toFloat())
            val direction=between(0f,(PI*2).toFloat())
            val priority=between(.21f,.99f)
            val depth=between(.50f,1f)
            // Start at the deepest part of the crack. Each arm tapers as it runs out of energy.
            grow(x,y,direction,between(77f,220f),depth,priority,true)
            grow(x,y,direction+PI.toFloat()+between(-.48f,.48f),between(40f,160f),depth,priority,it%3==0)
        }
        val bytes=ByteBuffer.allocateDirect(side*side*8).order(ByteOrder.nativeOrder())
        for(y in 0 until side) for(x in 0 until side) {
            val px=(x+.5f)*SIZE/side
            val py=(y+.5f)*SIZE/side
            val nearby=bins[(py/binSize).toInt()*binCount+(px/binSize).toInt()]
            var score=Float.MAX_VALUE
            var distance=reach
            var nx=0f
            var ny=0f
            var priority=0f
            for (segment in nearby) {
                val ax=px-segment.x
                val ay=py-segment.y
                val position=((ax*segment.dx+ay*segment.dy)*segment.inverseLengthSquared).coerceIn(0f,1f)
                val vx=ax-segment.dx*position
                val vy=ay-segment.dy*position
                val rawDistance=vx*vx+vy*vy
                if(rawDistance>=reach*reach)continue
                val progress=segment.start+(segment.end-segment.start)*position
                val taper=((1f-progress)/.43f).coerceIn(0f,1f)
                val wall=segment.depth*taper*taper*(3f-2f*taper)
                if(wall<.007f)continue
                // Keep hairline branches from cutting a gap into a deeper crack.
                val candidate=rawDistance/(.38f+.62f*wall)
                if(candidate>=score)continue
                score=candidate
                distance=sqrt(rawDistance)
                val direction=if(vx*segment.normalX+vy*segment.normalY>=0f)wall else -wall
                nx=segment.normalX*direction
                ny=segment.normalY*direction
                priority=segment.priority
            }
            bytes.putShort(android.util.Half.toHalf(nx*.5f+.5f))
            bytes.putShort(android.util.Half.toHalf(ny*.5f+.5f))
            bytes.putShort(android.util.Half.toHalf(distance/reach))
            bytes.putShort(android.util.Half.toHalf(priority))
        }
        bytes.rewind()
        return Bitmap.createBitmap(side,side,Bitmap.Config.RGBA_F16).apply { copyPixelsFromBuffer(bytes) }
    }

    private fun createGlowMap(source: Bitmap,radius: Int): Bitmap {
        val side=SIZE/2
        val padded=Bitmap.createBitmap(side+radius*2,side+radius*2,Bitmap.Config.ARGB_8888)
        val canvas=Canvas(padded)
        canvas.drawColor(Color.BLACK)
        val repeated=BitmapShader(source,Shader.TileMode.REPEAT,Shader.TileMode.REPEAT).apply {
            setLocalMatrix(Matrix().apply {setScale(.5f,.5f);postTranslate(radius.toFloat(),radius.toFloat())})
        }
        canvas.drawPaint(Paint(Paint.FILTER_BITMAP_FLAG).apply { shader=repeated })
        val blurred=FastBlur.blur(padded,radius)
        padded.recycle()
        return Bitmap.createBitmap(blurred,radius,radius,side,side).also { blurred.recycle() }
    }

    private fun createGrain():Bitmap {
        val side=128
        val random=Random(ATLAS_SEED.inv())
        val colors=IntArray(side*side){Color.rgb(random.nextInt(256),random.nextInt(256),random.nextInt(256))}
        return Bitmap.createBitmap(colors,side,side,Bitmap.Config.ARGB_8888)
    }

    fun shader(backdrop:Shader?,mask:Shader,contourMask:Bitmap,source:RectF?,width:Int,height:Int,
        style:GlassStyle,seed:Int,logo:Shader?=null):Shader? {
        if(Build.VERSION.SDK_INT<33 || unavailable)return null
        return try {
            prepare(backdrop,mask,contourMask,source,width,height,style,seed,logo)
        }catch(error:IllegalArgumentException){
            unavailable=true
            GlassLogger.e("Christmas","Unable to initialize the ice shader",error)
            null
        }
    }

    @RequiresApi(33)
    private fun prepare(backdrop:Shader?,mask:Shader,contourMask:Bitmap,source:RectF?,width:Int,height:Int,
        style:GlassStyle,seed:Int,logo:Shader?):Shader {
        val options=requireNotNull(style.christmas)
        fun texture(bitmap:Bitmap,mode:Shader.TileMode)=BitmapShader(bitmap,mode,mode).apply {
            setFilterMode(BitmapShader.FILTER_MODE_LINEAR)
        }
        val compiled=inputs.get() ?: Inputs(RuntimeShader(SOURCE),texture(frost,Shader.TileMode.REPEAT),
            texture(grain,Shader.TileMode.REPEAT),texture(snow,Shader.TileMode.REPEAT),
            texture(fractures,Shader.TileMode.REPEAT).apply { setFilterMode(BitmapShader.FILTER_MODE_NEAREST) }).also(inputs::set)
        val shader=compiled.shader
        val field=GlassGeometry.contourField(contourMask)
        val shift=offset(seed, options.seed)
        val density=Resources.getSystem().displayMetrics.density
        shader.setInputShader("backdrop",backdrop ?: invisible)
        shader.setInputShader("mask",mask)
        shader.setInputShader("logo",logo ?: invisible)
        if(compiled.fieldImage!==field){
            compiled.fieldImage=field
            compiled.field=texture(field,Shader.TileMode.CLAMP)
        }
        shader.setInputBuffer("field",checkNotNull(compiled.field))
        shader.setInputBuffer("frostMap",compiled.frost)
        shader.setInputBuffer("grainMap",compiled.grain)
        shader.setInputBuffer("fractures",compiled.fractures)
        shader.setInputShader("snowMap",compiled.snow)
        val wallpaperBloom=if(options.bloomLayer!=Auto.BLOOM_SHADER)options.bloomStrength else 0
        val crystalBloom=if(options.bloomLayer!=Auto.BLOOM_WALLPAPER)options.bloomStrength else 0
        if (crystalBloom>0) {
            val frostLight=compiled.frostGlowShader ?: texture(frostGlow,Shader.TileMode.REPEAT).also {compiled.frostGlowShader=it}
            val snowLight=compiled.snowGlowShader ?: texture(snowGlow,Shader.TileMode.REPEAT).also {compiled.snowGlowShader=it}
            shader.setInputBuffer("frostGlowMap",frostLight)
            shader.setInputBuffer("snowGlowMap",snowLight)
        } else {
            shader.setInputShader("frostGlowMap",invisible)
            shader.setInputShader("snowGlowMap",invisible)
        }
        if (crystalBloom>0 && options.bloomSpread>50) {
            val frostWide=compiled.frostGlowWideShader
                ?: texture(frostGlowWide,Shader.TileMode.REPEAT).also {compiled.frostGlowWideShader=it}
            val snowWide=compiled.snowGlowWideShader
                ?: texture(snowGlowWide,Shader.TileMode.REPEAT).also {compiled.snowGlowWideShader=it}
            shader.setInputBuffer("frostGlowWideMap",frostWide)
            shader.setInputBuffer("snowGlowWideMap",snowWide)
        } else {
            shader.setInputShader("frostGlowWideMap",invisible)
            shader.setInputShader("snowGlowWideMap",invisible)
        }
        val local=source ?: RectF(0f,0f,width.toFloat(),height.toFloat())
        shader.setFloatUniform("size",width.toFloat(),height.toFloat())
        shader.setFloatUniform("fieldSize",field.width.toFloat(),field.height.toFloat())
        shader.setFloatUniform("crop",local.left,local.top,local.width(),local.height())
        shader.setFloatUniform("texelScale",TEXELS_PER_DP*style.christmasScale/density)
        shader.setFloatUniform("offset",shift.x,shift.y)
        shader.setFloatUniform("strength",options.frost*.01f,options.cracks*.01f,options.rim*.01f,options.refraction*.01f)
        shader.setFloatUniform("crackOpacity",1f-options.crackTransparency*.01f)
        shader.setFloatUniform("amount", options.frostAmount * .01f, options.rimAmount * .01f)
        shader.setFloatUniform("wallpaperBloom",wallpaperBloom*.01f)
        shader.setFloatUniform("crystalBloom",crystalBloom*.01f)
        shader.setFloatUniform("bloomSpread", options.bloomSpread*.01f)
        val filter=style.filter
        shader.setFloatUniform("tintBackdrop",if(filter!=null)1f else 0f)
        if(filter!=null && compiled.filter!==filter){
            filter.getColorMatrix(compiled.matrix)
            val m=compiled.matrix.array
            shader.setFloatUniform("toneR",m[0],m[1],m[2],m[4]/255f)
            shader.setFloatUniform("toneG",m[5],m[6],m[7],m[9]/255f)
            shader.setFloatUniform("toneB",m[10],m[11],m[12],m[14]/255f)
            compiled.filter=filter
        }
        val color = options.color
        shader.setFloatUniform("iceColor", Color.red(color) / 255f, Color.green(color) / 255f, Color.blue(color) / 255f)
        return shader
    }

    fun rasterize(backdrop: Bitmap?,mask: Shader,contour: Bitmap,source: RectF?,width: Int,height: Int,
        style: GlassStyle,identity: Int,logo: Shader?=null): Bitmap? {
        if (!PrefsHelper.gpuEffects) return null
        val shader=shader(backdrop?.let(GlassGeometry::wallpaperShader),mask,contour,source,width,height,style,identity,logo) ?: return null
        val node=RenderNode("CherryPick.iceSnapshot")
        node.setPosition(0,0,width,height)
        val recording=node.beginRecording(width,height)
        try {
            recording.drawRect(0f,0f,width.toFloat(),height.toFloat(),Paint().apply { this.shader=shader })
        } finally {
            node.endRecording()
        }
        return try { TransitionCapture.rasterize(node,width,height) }
        catch (_: Exception) { null }
        finally { node.discardDisplayList() }
    }

    private fun frostMask(amount: Int): Bitmap = synchronized(fallbackLock) {
        fallbackFrost.get(amount)?.let { return@synchronized it }
        fun population(start: Float,end: Float): Float {
            val t=((amount*.01f-start)/(end-start)).coerceIn(0f,1f)
            return t*t*(3f-2f*t)
        }
        val low=population(0f,.21f)
        val medium=population(.31f,.56f)
        val high=population(.65f,.91f)
        val pixels=IntArray(SIZE*SIZE)
        frost.getPixels(pixels,0,SIZE,0,0,SIZE,SIZE)
        for (i in pixels.indices) {
            val color=pixels[i]
            val opacity=maxOf(Color.red(color)*low,Color.green(color)*medium,Color.blue(color)*high).toInt()
            pixels[i]=(opacity shl 24) or 0xffffff
        }
        Bitmap.createBitmap(pixels,SIZE,SIZE,Bitmap.Config.ARGB_8888).also { fallbackFrost.put(amount,it) }
    }

    fun drawFallback(canvas: Canvas,mask: Bitmap,width: Int,height: Int,style: GlassStyle,identity: Int,
        logo: Bitmap?=null) {
        val settings=style.christmas ?: return
        val rect=Rect(0,0,width,height)
        val paint=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val layer=canvas.saveLayer(0f,0f,width.toFloat(),height.toFloat(),null)
        try {
            paint.colorFilter=PorterDuffColorFilter(settings.color,PorterDuff.Mode.SRC_IN)
            if(settings.rim>0 && settings.rimAmount>0) {
                val rim=GlassGeometry.rim(mask,edgeOnly=true,opacity=settings.rim*settings.rimAmount/220,optical=true)
                canvas.drawBitmap(rim,null,rect,paint)
            }
            if(settings.frost>0) {
                val shift=offset(identity,settings.seed)
                val scale=Resources.getSystem().displayMetrics.density/(TEXELS_PER_DP*style.christmasScale)
                val matrix=Matrix().apply { setScale(scale,scale);postTranslate(-shift.x*scale,-shift.y*scale) }
                fun drawPattern(bitmap: Bitmap) {
                    paint.shader=BitmapShader(bitmap,Shader.TileMode.REPEAT,Shader.TileMode.REPEAT).apply {setLocalMatrix(matrix)}
                    canvas.drawRect(rect,paint)
                }
                paint.alpha=settings.frost*230/100
                if(settings.frostAmount>0)drawPattern(frostMask(settings.frostAmount))
                drawPattern(snow)
            }
            paint.shader=null
            paint.colorFilter=null
            paint.alpha=255
            paint.xfermode=PorterDuffXfermode(PorterDuff.Mode.DST_IN)
            canvas.drawBitmap(mask,null,rect,paint)
            if(logo!=null){
                paint.xfermode=PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
                canvas.drawBitmap(logo,null,rect,paint)
            }
        } finally {
            canvas.restoreToCount(layer)
        }
    }

    private const val SOURCE = """
        uniform shader backdrop, mask, logo, field, frostMap, grainMap, snowMap, fractures;
        uniform shader frostGlowMap, snowGlowMap, frostGlowWideMap, snowGlowWideMap;
        uniform float2 size, fieldSize, offset, amount;
        uniform float4 crop, strength, toneR, toneG, toneB;
        uniform float3 iceColor;
        uniform float texelScale, wallpaperBloom, crystalBloom, bloomSpread, tintBackdrop, crackOpacity;
        float2 hash2(float2 p) {
            float3 q=fract(p.xyx*float3(.1031,.1030,.0973));
            q+=dot(q,q.yzx+33.33);
            return fract((q.xx+q.yz)*q.zy);
        }
        float highlightLevel(float3 color) {
            float luminance=dot(color,float3(.2126,.7152,.0722));
            float peak=max(color.r,max(color.g,color.b));
            return mix(luminance,peak,.40);
        }
        float3 highlights(float3 color) {
            return color*smoothstep(.32,.81,highlightLevel(color));
        }
        half4 main(float2 p) {
            half coverage=mask.eval(p).a;
            if(coverage<=0.)return half4(0.);
            float2 uv=p/size;
            float exposed=1.-smoothstep(.015,.16,logo.eval(p).a);
            float2 eye=clamp((p-size*.5)/(min(size.x,size.y)*.59),-1.,1.);
            float3 geometry=field.eval(clamp(uv,0.,1.)*fieldSize).rgb;
            float2 normal=geometry.rg*2.-1.;
            float depth=geometry.b*max(size.x,size.y)*texelScale;
            float2 q=p*texelScale+offset;
            float2 edge=q-normal*depth;
            float cloud=grainMap.eval(edge*.036).r;
            float grit=grainMap.eval(q*.87).g;
            float3 layers=frostMap.eval(q).rgb;
            float3 populations=smoothstep(float3(0.,.31,.65),float3(.21,.56,.91),float3(amount.x));
            float ice=max(max(layers.r*populations.r,layers.g*populations.g),layers.b*populations.b);
            float flake=snowMap.eval(q).a;
            float teeth=grainMap.eval(q*.31).b;
            float edgeCoverage=smoothstep(1.-amount.y,1.12-amount.y,cloud);
            float width=mix(1.5,24.,amount.y)*(.49+.51*cloud)+ice*4.;
            float rim=edgeCoverage*(1.-smoothstep(width*.12,width,depth+(teeth-.5)*2.6));
            rim*=strength.z;

            float2 facet=float2(0.);
            float fractureLight=0., fractureShadow=0., lip=0., crackGlow=0.;
            if(strength.y>0. && crackOpacity>0.) {
                // Use the whole run of a crack, including the taper of each split.
                float2 bend=float2(sin(q.y*.025)+.28*sin(q.y*.141),
                                   sin(q.x*.022)+.27*sin(q.x*.176));
                float2 crackPoint=q+bend*1.5;
                float4 split=fractures.eval(crackPoint*.5);
                float2 direction=split.rg*2.-1.;
                float body=length(direction);
                float2 inward=direction/max(.001,body);
                float distance=split.b*38.+dot(inward,mod(crackPoint,2.)-1.);
                float seam=abs(distance);
                inward*=distance<0.?-1.:1.;
                float2 key=hash2(float2(split.a*137.41,split.a*93.7));
                float density=smoothstep(.86-strength.y*1.02,.98-strength.y*1.02,split.a)
                    *smoothstep(0.,.08,strength.y);
                float visible=density*crackOpacity*sqrt(body);
                float2 tangent=float2(-inward.y,inward.x);
                tangent*=tangent.x<0.?-1.:1.;
                float along=dot(crackPoint,tangent);
                float texture=.77+.23*sin(along*.105+sin(along*.057)*1.4+key.y*28.);
                float thickness=mix(22.,42.,key.y)*body*(.66+.34*texture);
                float projection=max(0.,dot(eye,inward));
                float width=thickness*projection;
                float wallDepth=seam/max(1.2,width);
                // Depth is measured down the wall, before applying color or displacement.
                float fade=(1.-smoothstep(.03,1.,wallDepth))*exp2(-2.05*wallDepth);
                float wall=fade*smoothstep(1.2,4.8,width)*visible;
                float rimLight=.5+.5*dot(inward,float2(-.60,-.80));
                float striae=.72+.28*sin(along*.43+wallDepth*5.+key.y*9.);
                fractureLight=wall*(.16+.62*rimLight)*mix(striae,texture,.48);
                fractureShadow=wall*(.24+.43*(1.-rimLight))*(.82+.18*grit);
                float seamWidth=mix(.36,1.18,body)*texture;
                float aa=max(.44,texelScale*.58);
                lip=(1.-smoothstep(max(0.,seamWidth-aa),seamWidth+aa,seam))*visible;
                if(crystalBloom>0.)
                    crackGlow=exp2(-seam/max(.3,bloomSpread*8.3))*visible*(.13+.17*rimLight);
                float shoulder=(1.-smoothstep(.5,5.5,seam))*visible;
                facet=inward*(wall*(14.+13.*rimLight)+shoulder*4.);
            }
            float2 noiseDelta=(grainMap.eval(q*.029).rg-.5)*12.;
            float band=exp(-depth*.075)*(20.+rim*10.);
            float2 delta=(facet+normal*band+noiseDelta*(.44+.56*ice))
                *strength.w*exposed/max(.1,texelScale);
            float2 backdropScale=crop.zw/size;
            float2 samplePoint=crop.xy+(p+delta)*backdropScale;
            float2 scattering=float2(.66,-.75)*exposed*(ice*1.8*strength.x+rim*2.8)/texelScale*backdropScale;
            half4 base=backdrop.eval(samplePoint)*.60
                +(backdrop.eval(samplePoint+scattering)+backdrop.eval(samplePoint-scattering))*.20;
            if(tintBackdrop>.5){
                float4 color=float4(base.rgb,base.a);
                base.rgb=half3(clamp(float3(dot(color,toneR),dot(color,toneG),dot(color,toneB)),0.,base.a));
            }
            float particles=smoothstep(.69,.95,grit);
            float reflection=clamp(strength.x*(ice*(.86+particles*.19)+flake*.88)
                +fractureLight*.73+lip*.39+rim*(.44+particles*.47),0.,.92)*exposed;
            float whiten=clamp(ice*.33+rim*.32+lip*.55+flake*.94,0.,1.);
            float3 light=mix(iceColor,float3(max(max(iceColor.r,iceColor.g),iceColor.b)),whiten);
            float3 wallpaperColor=float3(base.rgb);
            if(wallpaperBloom>0. && exposed>0. && base.a>.0001) {
                float2 spread=backdropScale*(32.*bloomSpread)/texelScale;
                float3 spill=highlights(wallpaperColor)*.28;
                spill+=highlights(backdrop.eval(samplePoint+spread*float2(.91,.41)).rgb)*.18;
                spill+=highlights(backdrop.eval(samplePoint-spread*float2(.91,.41)).rgb)*.18;
                spill+=highlights(backdrop.eval(samplePoint+spread*float2(-.41,.91)).rgb)*.18;
                spill+=highlights(backdrop.eval(samplePoint-spread*float2(-.41,.91)).rgb)*.18;
                float level=highlightLevel(wallpaperColor/float(base.a));
                float lift=smoothstep(.44,.79,level)*.68;
                float weight=wallpaperBloom*exposed;
                float3 halo=clamp(spill*1.04*smoothstep(0.,.12,bloomSpread)*weight,0.,1.);
                float3 glow=1.-(1.-lift*weight)*(1.-halo);
                wallpaperColor+=(float(base.a)-wallpaperColor)*glow;
            }
            float3 color=mix(wallpaperColor*(1.-fractureShadow*exposed),light,reflection);
            float alpha=mix(float(base.a),1.,reflection);
            if(crystalBloom>0. && exposed>0.) {
                float3 frostLight=frostGlowMap.eval(q*.5).rgb;
                float snowLight=snowGlowMap.eval(q*.5).r;
                if(bloomSpread>.5) {
                    float wide=bloomSpread*2.-1.;
                    frostLight=mix(frostLight,frostGlowWideMap.eval(q*.5).rgb*1.55,wide);
                    snowLight=mix(snowLight,snowGlowWideMap.eval(q*.5).r*1.64,wide);
                } else {
                    float tight=bloomSpread*2.;
                    frostLight=mix(layers*.36,frostLight,tight);
                    snowLight=mix(flake*.25,snowLight,tight);
                }
                frostLight*=populations;
                float halo=max(max(frostLight.r,frostLight.g),frostLight.b)*2.85+snowLight*4.2;
                halo=(halo*strength.x+crackGlow+rim*.24)*smoothstep(0.,.12,bloomSpread);
                float3 tint=mix(iceColor,float3(1.),.27);
                float3 glow=tint*min(halo,.80)*crystalBloom*exposed;
                color+=glow*(1.-color);
                alpha+=max(glow.r,max(glow.g,glow.b))*(1.-alpha);
            }
            return half4(min(color,float3(alpha)),alpha)*coverage;
        }
    """
}
