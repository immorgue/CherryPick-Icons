package com.cosmod.launcherglass.xposed

import android.graphics.*
import android.os.Build
import android.util.LruCache
import com.cosmod.launcherglass.util.AutoIconStyle as Auto
import kotlin.math.exp
import kotlin.math.roundToInt

/** Backdrop effects run before plate tint, rim and glyph overlays. */
data class GlassFinish(val transparency: Int = 0, val haze: Boolean = false, val bloom: Int = 0, val bloomSpread: Int = 50, val bloomLayer:Int = Auto.BLOOM_BOTH) {
    // Transparency belongs to the blur input, never to the refracted material.
    val wallpaperBloom get()=if(bloomLayer!=Auto.BLOOM_SHADER && bloomSpread>0)bloom else 0
    val shaderBloom get()=if(bloomLayer!=Auto.BLOOM_WALLPAPER && bloomSpread>0)bloom else 0
    val active get()=haze || wallpaperBloom>0 || shaderBloom>0
    internal fun afterWallpaperBloom()=copy(bloom=shaderBloom,bloomLayer=Auto.BLOOM_SHADER)
    internal fun withBloomFrom(finish:GlassFinish)=copy(bloom=finish.bloom,bloomSpread=finish.bloomSpread,bloomLayer=finish.bloomLayer)
}

internal object MaterialFinish {
    private data class Key(val width: Int, val height: Int, val finish: GlassFinish)
    private val effects = object : LruCache<Key, RenderEffect>(32) {}

    @Synchronized fun effect(input: RenderEffect?, width: Int, height: Int, finish: GlassFinish): RenderEffect? {
        if (!finish.active || Build.VERSION.SDK_INT < 33) return input
        val key = Key(width,height,finish.copy(transparency=0))
        val outer = effects[key] ?: run {
            val shader = RuntimeShader(SOURCE)
            uniforms(shader,width,height,finish)
            val result = RenderEffect.createRuntimeShaderEffect(shader, "image")
            effects.put(key, result)
            result
        }
        return if (input == null) outer else RenderEffect.createChainEffect(outer, input)
    }

    /** Owned by the parent plate; never share a mutable input shader between materials. */
    fun shader(input: Shader, width: Int, height: Int, finish: GlassFinish, retained: RuntimeShader?): Shader {
        if (!finish.haze || Build.VERSION.SDK_INT < 33) return input
        val shader=retained ?: RuntimeShader(SOURCE)
        shader.setInputShader("image",input)
        // Consuming icons apply their own bloom when sampling the parent plate.
        uniforms(shader,width,height,finish.copy(bloom=0))
        return shader
    }

    @androidx.annotation.RequiresApi(33)
    private fun uniforms(shader: RuntimeShader,width: Int,height: Int,finish: GlassFinish) {
        shader.setFloatUniform("size", width.coerceAtLeast(1).toFloat(), height.coerceAtLeast(1).toFloat())
        shader.setFloatUniform("haze",if(finish.haze)1f else 0f)
        shader.setFloatUniform("wallpaperBloom",finish.wallpaperBloom*.01f)
        shader.setFloatUniform("shaderBloom",finish.shaderBloom*.01f)
        val spread=android.content.res.Resources.getSystem().displayMetrics.density*finish.bloomSpread*.08f
        shader.setFloatUniform("spread",spread)
        shader.setFloatUniform("haloStrength",(finish.bloomSpread/10f).coerceAtMost(1f))
    }

    internal fun highlightLift(r:Float,g:Float,b:Float,bloom:Int):Float {
        val level=.6f*(.2126f*r+.7152f*g+.0722f*b)+.4f*maxOf(r,g,b)
        val t=((level-.44f)/.35f).coerceIn(0f,1f)
        return t*t*(3f-2f*t)*.0068f*bloom
    }

    /** A solid plate can lift its own highlights without sampling the wallpaper or logo. */
    fun liftColor(color:Int,bloom:Int):Int {
        if(bloom<=0)return color
        val red=Color.red(color)
        val green=Color.green(color)
        val blue=Color.blue(color)
        val lift=highlightLift(red/255f,green/255f,blue/255f,bloom)
        fun channel(value:Int)=(value+(255-value)*lift).roundToInt()
        return Color.argb(Color.alpha(color),channel(red),channel(green),channel(blue))
    }

    fun applyCpu(source: Bitmap, finish: GlassFinish): Bitmap {
        if (!finish.active) return source
        val readable = if (source.config == Bitmap.Config.HARDWARE) source.copy(Bitmap.Config.ARGB_8888, false) ?: return source else source
        try {
            val pixels = IntArray(source.width * source.height)
            readable.getPixels(pixels, 0, source.width, 0, 0, source.width, source.height)
            for (y in 0 until source.height) for (x in 0 until source.width) {
                val i = y * source.width + x
                val c = pixels[i]
                val alpha = Color.alpha(c)
                if(alpha==0)continue
                if(!finish.haze){
                    pixels[i]=liftColor(liftColor(c,finish.wallpaperBloom),finish.shaderBloom)
                    continue
                }
                val px=(x+.5f)/source.width
                val py=(y+.5f)/source.height
                val dx=px-.18f
                val dy=(py-.08f)*.85f
                val veil=.025f+.09f*exp(-(dx*dx+dy*dy)*2.4f)
                val wallpaper=liftColor(c,finish.wallpaperBloom)
                val r=Color.red(wallpaper)/255f
                val g=Color.green(wallpaper)/255f
                val b=Color.blue(wallpaper)/255f
                val luma=.2126f*r+.7152f*g+.0722f*b
                fun channel(v:Float,tint:Float):Int {
                    val softened=((v*.88f+luma*.12f)-.5f)*.92f+.5f
                    return ((softened*(1f-veil)+tint*veil)*(1f-.06f*py)).coerceIn(0f,1f).times(255).roundToInt()
                }
                pixels[i]=liftColor(Color.argb(alpha,channel(r,.60f),channel(g,.67f),channel(b,.70f)),finish.shaderBloom)
            }
            return Bitmap.createBitmap(pixels, source.width, source.height, Bitmap.Config.ARGB_8888)
        } finally {
            if (readable !== source) readable.recycle()
        }
    }

    private const val SOURCE = """
        uniform shader image;
        uniform float2 size;
        uniform float haze,wallpaperBloom,shaderBloom,spread,haloStrength;
        float highlight(float3 rgb) {
            return mix(dot(rgb,float3(.2126,.7152,.0722)),max(rgb.r,max(rgb.g,rgb.b)),.4);
        }
        float3 brightNeighbor(float2 p) {
            half4 sample=image.eval(p);
            float3 rgb=float3(sample.rgb)/max(float(sample.a),.0001);
            return float3(sample.rgb)*smoothstep(.53,.89,highlight(rgb));
        }
        float3 illuminate(float3 rgb,float3 halo,float amount) {
            float lift=smoothstep(.44,.79,highlight(rgb))*.68;
            return rgb+(1.-rgb)*clamp((float3(lift)+halo)*amount,0.,1.);
        }
        half4 main(float2 p) {
            half4 c=image.eval(p);
            float a=float(c.a);
            if(a<=.0001)return half4(0.);
            float3 rgb=clamp(float3(c.rgb)/a,0.,1.);
            float3 halo=float3(0.);
            if((wallpaperBloom>0. || shaderBloom>0.) && spread>0.) {
                float2 axis=spread*float2(.92,.39);
                float2 other=float2(-axis.y,axis.x);
                halo=(brightNeighbor(p+axis)+brightNeighbor(p-axis)
                    +brightNeighbor(p+other)+brightNeighbor(p-other))*(.105*haloStrength);
            }
            if(wallpaperBloom>0.)rgb=illuminate(rgb,halo,wallpaperBloom);
            if(haze>.5) {
                float luma=dot(rgb,float3(.2126,.7152,.0722));
                rgb=(mix(rgb,float3(luma),.12)-.5)*.92+.5;
                float2 uv=p/size;
                float2 delta=(uv-float2(.18,.08))*float2(1.,.85);
                float veil=.025+.09*exp(-dot(delta,delta)*2.4);
                rgb=mix(rgb,float3(.60,.67,.70),veil)*(1.-.06*uv.y);
            }
            if(shaderBloom>0.)rgb=illuminate(rgb,halo,shaderBloom);
            return half4(half3(clamp(rgb,0.,1.)*a),c.a);
        }
    """
}
