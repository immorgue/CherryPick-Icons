package com.cosmod.launcherglass.xposed

import android.graphics.*
import android.os.Build
import androidx.annotation.RequiresApi
import com.cosmod.launcherglass.util.GlassLogger

/** One retained GPU lens per sample. No CPU pixels, extra capture, or blur pass. */
@RequiresApi(33)
internal class LiquidGlassShader private constructor(private val shader:RuntimeShader,private val stateless:Boolean=false) {
    private var image:Bitmap?=null
    private var backdrop:Shader?=null
    private var previousStyle:GlassStyle?=null
    private var previousMask:Shader?=null
    private var previousWidth=0
    private var previousHeight=0
    private var previousRounding=Float.NaN
    private var previousBox:GlassGeometry.MaskBox?=null
    private var previousFilter:ColorMatrixColorFilter?=null
    private var filterSet=false
    private var contourImage:Bitmap?=null
    private var contourShader:BitmapShader?=null
    private fun contour(style:GlassStyle,mask:Shader){
        val field=style.cornerField
        if(field!=null){
            if(contourImage!==field){
                contourShader=GlassGeometry.wallpaperShader(field)
                contourImage=field
            }
            // RG is a normal, B is geometric depth. Color-managing this data
            // changes the lens with the destination surface's color space.
            shader.setInputBuffer("contour",contourShader!!)
        }else shader.setInputShader("contour",mask)
    }
    fun update(wallpaper:Bitmap,mask:Shader,source:RectF,width:Int,height:Int,filter:ColorMatrixColorFilter?,rounding:Float,style:GlassStyle=GlassStyle.icons(),backdropOverride:Shader?=null,
        box:GlassGeometry.MaskBox=GlassGeometry.MaskBox.FULL):Shader {
        contour(style,mask)
        if(backdropOverride!=null){
            shader.setInputShader("backdrop",backdropOverride)
            image=null
        }else if(image!==wallpaper){
            backdrop=GlassGeometry.wallpaperShader(wallpaper)
            shader.setInputShader("backdrop",backdrop!!)
            image=wallpaper
        }else if(stateless)shader.setInputShader("backdrop",backdrop!!)
        // A shared instance is re-armed completely for each snapshot because
        // the previous caller may have left another sample's state behind.
        if(stateless || previousMask!==mask){shader.setInputShader("mask",mask);previousMask=mask}
        if(stateless || previousStyle!=style || previousWidth!=width || previousHeight!=height || previousRounding!=rounding || previousBox!=box){
            geometry(width,height,rounding,style,box)
            previousStyle=style;previousWidth=width;previousHeight=height;previousRounding=rounding;previousBox=box
        }
        shader.setFloatUniform("crop",source.left,source.top,source.width(),source.height())
        wallpaperGlow(style,source.width()/width,source.height()/height)
        if(stateless || !filterSet || previousFilter!==filter){
            colors(filter)
            previousFilter=filter;filterSet=true
        }
        return shader
    }
    /** Lens over a RenderEffect input of [wrapperW]x[wrapperH] whose plate starts at [margin]. */
    fun updateLifted(mask:Shader,width:Int,height:Int,margin:Float,wrapperW:Int,wrapperH:Int,filter:ColorMatrixColorFilter?,rounding:Float,style:GlassStyle,
        box:GlassGeometry.MaskBox=GlassGeometry.MaskBox.FULL,depthEffect:Boolean=false):RuntimeShader {
        contour(style,mask)
        shader.setInputShader("mask",mask)
        geometry(width,height,rounding,style,box,depthEffect)
        shader.setFloatUniform("origin",margin,margin)
        shader.setFloatUniform("limit",wrapperW.toFloat(),wrapperH.toFloat())
        wallpaperGlow(style,1f,1f)
        colors(filter)
        return shader
    }
    private fun wallpaperGlow(style:GlassStyle,scaleX:Float,scaleY:Float){
        val strength=style.finish.wallpaperBloom*.01f
        val spread=android.content.res.Resources.getSystem().displayMetrics.density*style.finish.bloomSpread*.08f
        shader.setFloatUniform("wallpaperBloom",strength)
        shader.setFloatUniform("wallpaperSpread",spread*scaleX,spread*scaleY)
    }
    private fun geometry(width:Int,height:Int,rounding:Float,style:GlassStyle,box:GlassGeometry.MaskBox,depthEffect:Boolean=false){
        val edge=minOf(width,height).toFloat()
        shader.setFloatUniform("size",width.toFloat(),height.toFloat())
        shader.setFloatUniform("rounding",rounding)
        shader.setFloatUniform("shapeBox",box.centerX,box.centerY,box.halfWidth,box.halfHeight)
        shader.setFloatUniform("useContour",if(style.cornerField!=null)1f else 0f)
        shader.setFloatUniform("smoothLens",if(style.hasSmoothLens)1f else 0f)
        shader.setFloatUniform("smoothRadius",SmoothLensContour.radius(
            2f*minOf(width*box.halfWidth,height*box.halfHeight),rounding))
        shader.setFloatUniform("contourSize",(style.cornerField?.width ?: width).toFloat(),(style.cornerField?.height ?: height).toFloat())
        val kyant=style.kyant
        shader.setFloatUniform("kyantBand",kyant?.band(edge,style.widgetRefraction) ?: 0f)
        shader.setFloatUniform("kyantAmount",kyant?.amount(edge,style.widgetRefraction) ?: 0f)
        shader.setFloatUniform("kyantLight",kyant?.light ?: 0f)
        shader.setFloatUniform("kyantDispersion",kyant?.dispersionFactor ?: 0f)
        shader.setFloatUniform("kyantVibrancy",kyant?.vibrancyFactor ?: 1f)
        shader.setFloatUniform("kyantDepth",if(depthEffect)1f else 0f)
        shader.setFloatUniform("widgetRefraction", if (style.widgetRefraction) 1f else 0f)
    }
    private fun colors(filter:ColorMatrixColorFilter?){
        val matrix=colorMatrix.get()!!
        if(filter==null)matrix.reset() else filter.getColorMatrix(matrix)
        val m=matrix.array
        shader.setFloatUniform("rowR",m[0],m[1],m[2],m[3])
        shader.setFloatUniform("rowG",m[5],m[6],m[7],m[8])
        shader.setFloatUniform("rowB",m[10],m[11],m[12],m[13])
        shader.setFloatUniform("bias",m[4]/255f,m[9]/255f,m[14]/255f)
    }
    companion object {
        private val colorMatrix=ThreadLocal.withInitial(::ColorMatrix)
        @Volatile private var failed=false
        @Volatile private var liftedFailed=false
        private var sharedLens:LiquidGlassShader?=null
        private var liftedLens:LiquidGlassShader?=null
        fun create():LiquidGlassShader? {
            if(Build.VERSION.SDK_INT<33 || failed)return null
            return try {LiquidGlassShader(RuntimeShader(SOURCE))}catch(t:Throwable){
                failed=true;GlassLogger.e("LiquidGlass","GPU lens unavailable; keeping frosted material",t);null
            }
        }
        /** Independent effect for an app surface with its own retained backdrop. */
        fun createLifted(): LiquidGlassShader? {
            if (Build.VERSION.SDK_INT < 33 || failed || liftedFailed) return null
            return try { LiquidGlassShader(RuntimeShader(LIFTED_SOURCE)) }
            catch (_: Throwable) { liftedFailed = true; null }
        }
        /** UI-thread lens for RenderEffect snapshots only, never for a Paint. */
        fun shared():LiquidGlassShader? {
            if(Build.VERSION.SDK_INT<33 || failed)return null
            sharedLens?.let {return it}
            return try {LiquidGlassShader(RuntimeShader(SOURCE),stateless=true).also {sharedLens=it}}catch(t:Throwable){
                failed=true;GlassLogger.e("LiquidGlass","GPU lens unavailable; keeping frosted material",t);null
            }
        }
        /** UI-thread lens for lifted RenderEffects; [updateLifted] re-arms every uniform. */
        fun lifted():LiquidGlassShader? {
            if(Build.VERSION.SDK_INT<33 || failed || liftedFailed)return null
            liftedLens?.let {return it}
            return try {LiquidGlassShader(RuntimeShader(LIFTED_SOURCE),stateless=true).also {liftedLens=it}}catch(t:Throwable){
                liftedFailed=true;GlassLogger.e("LiquidGlass","Lifted GPU lens unavailable; using frosted lifted material",t);null
            }
        }
        // Shared declarations and lens geometry. Both entry points evaluate
        // the same contour-normal refraction; only backdrop addressing differs.
        private const val HEADER="""
            uniform shader backdrop;
            uniform shader mask;
            uniform shader contour;
            uniform float useContour;
            uniform float smoothLens;
            uniform float smoothRadius;
            uniform float2 contourSize;
            uniform float2 size;
            uniform float rounding;
            uniform float4 shapeBox;
            uniform float kyantBand;
            uniform float kyantAmount;
            uniform float kyantLight;
            uniform float kyantDispersion;
            uniform float kyantVibrancy;
            uniform float kyantDepth;
            uniform float widgetRefraction;
            uniform float wallpaperBloom;
            uniform float2 wallpaperSpread;
            uniform float4 rowR;
            uniform float4 rowG;
            uniform float4 rowB;
            uniform float3 bias;
        """
        // Kyant edge refraction adapted from AndroidLiquidGlass 2.0.1.
        // Copyright 2025 Kyant. Licensed under Apache-2.0.
        private const val LENS="""
            float3 kyantEdge(float2 xy) {
                if(useContour>.5){
                    float4 field=float4(contour.eval(xy/size*contourSize));
                    float2 normal=field.rg*2.0-1.0;
                    // Keep the softened gradient where edges meet; normalizing
                    // a nearly zero vector puts the seam back into the lens.
                    normal/=max(length(normal),.82);
                    float scale=max(size.x/contourSize.x,size.y/contourSize.y);
                    float distance=-field.b*max(contourSize.x,contourSize.y)*scale;
                    return float3(normal,distance);
                }
                float2 halfBox=size*shapeBox.zw;
                float2 center=xy-size*shapeBox.xy;
                if(smoothLens>.5){
                    float2 q=abs(center)-halfBox+smoothRadius;
                    float2 p=max(q,0.0);
                    float2 g=p*p;
                    float axis=smoothstep(-1.0,1.0,q.x-q.y);
                    float blend=smoothstep(0.0,max(1.0,smoothRadius*.12),length(p));
                    float2 normal=mix(float2(axis,1.0-axis),g/max(length(g),.0001),blend);
                    float d=pow(dot(g,p),1.0/3.0)+min(max(q.x,q.y),0.0)-smoothRadius;
                    return float3(sign(center)*normal,d);
                }
                float r=2.0*min(halfBox.x,halfBox.y)*clamp(rounding,0.0,.5);
                float2 q=abs(center)-halfBox+r;
                float2 outside=max(q,float2(0.0));
                float len=length(outside);
                float d=len+min(max(q.x,q.y),0.0)-r;
                float2 axis=q.x>q.y ? float2(1.0,0.0) : float2(0.0,1.0);
                float2 normal=sign(center)*(len>.0001 ? outside/max(len,.0001) : axis);
                return float3(normal,d);
            }
            float2 lensOffset(float2 xy,float3 edge) {
                float t=clamp(1.0+edge.z/max(kyantBand,.5),0.0,1.0);
                if(widgetRefraction>.5)
                    return -edge.xy*kyantAmount*t*t*(3.0-2.0*t);
                float2 normal=edge.xy;
                if(kyantDepth>.5){
                    float2 radial=xy-size*shapeBox.xy;
                    normal+=radial/max(length(radial),.001);
                    normal/=max(length(normal),.001);
                }
                float positionX=clamp((xy.x/size.x-shapeBox.x)/shapeBox.z,-1.0,1.0);
                // The top and bottom bend toward the center as well as inward.
                normal.x+=positionX*abs(edge.y)*.8;
                float shift=1.0-sqrt(max(0.0,1.0-t*t));
                if(smoothLens>.5 && t>.85){
                    float start=sqrt(1.0-.85*.85);
                    float u=(t-.85)/.15;
                    float tail=1.0-u;
                    shift=1.0+tail*tail*(-start*(1.0+2.0*u)+(.85/start)*.15*u);
                }
                return -normal*shift*kyantAmount;
            }
            half4 shade(half4 sampleColor,half alpha,float3 edge) {
                if(abs(kyantVibrancy-1.0)>.01){
                    float luminance=dot(sampleColor.rgb,float3(.2126,.7152,.0722));
                    sampleColor.rgb=clamp(mix(float3(luminance),sampleColor.rgb,kyantVibrancy),0.0,1.0);
                }
                float3 color=clamp(float3(dot(sampleColor,rowR),dot(sampleColor,rowG),dot(sampleColor,rowB))+bias,0.0,1.0);
                if(kyantLight>0.0){
                    float light=abs(dot(edge.xy,float2(.7071,.7071)));
                    float falloff=1.0-smoothstep(0.0,max(1.0,min(size.x,size.y)*.035),abs(edge.z));
                    color=mix(color,float3(1.0),clamp(light*falloff*kyantLight,0.0,1.0));
                }

                return half4(half3(color)*alpha,alpha);
            }
            float2 kyantDispersionOffset(float3 edge) {
                float t=clamp(1.0+edge.z/max(kyantBand,.5),0.0,1.0);
                if(widgetRefraction>.5)
                    return edge.xy*t*t*(3.0-2.0*t)*kyantAmount*.035*kyantDispersion;
                return edge.xy*t*t*min(kyantAmount*.22,min(size.x,size.y)*.025)*kyantDispersion;
            }
            float bloomHighlight(float3 rgb) {
                return mix(dot(rgb,float3(.2126,.7152,.0722)),max(rgb.r,max(rgb.g,rgb.b)),.4);
            }
            float3 bloomTap(float2 q){
                half4 sample=backdrop.eval(q);
                return float3(sample.rgb)*smoothstep(.53,.89,bloomHighlight(float3(sample.rgb)));
            }
            half4 wallpaperGlow(half4 sample,float2 q,float2 low,float2 high){
                if(wallpaperBloom<=0.)return sample;
                float3 rgb=float3(sample.rgb)/max(float(sample.a),.0001);
                float lift=smoothstep(.44,.79,bloomHighlight(rgb))*.68;
                float2 axis=wallpaperSpread*float2(.92,.39);
                float2 other=wallpaperSpread*float2(-.39,.92);
                float3 halo=(bloomTap(clamp(q+axis,low,high))+bloomTap(clamp(q-axis,low,high))
                    +bloomTap(clamp(q+other,low,high))+bloomTap(clamp(q-other,low,high)))*.105;
                rgb+=(1.-rgb)*clamp((float3(lift)+halo)*wallpaperBloom,0.,1.);
                return half4(half3(rgb*sample.a),sample.a);
            }
            half4 dispersed(float2 q,float2 spread,float2 low,float2 high) {
                half4 c=backdrop.eval(clamp(q,low,high));
                if(dot(spread,spread)>.0001){
                    c.r=backdrop.eval(clamp(q+spread,low,high)).r;
                    c.b=backdrop.eval(clamp(q-spread,low,high)).b;
                }
                return c;
            }
            half4 sampleWallpaper(float2 q,float2 dispersion,float2 low,float2 high) {
                return wallpaperGlow(dispersed(q,dispersion,low,high),q,low,high);
            }
        """
        private const val SOURCE=HEADER+"""
            uniform float4 crop;
        """+LENS+"""
            half4 main(float2 xy) {
                half alpha=mask.eval(xy).a;
                if(alpha<=half(.0001))return half4(0.0);
                float3 edge=kyantEdge(xy);
                float2 uv=(xy+lensOffset(xy,edge))/size;
                float2 q=crop.xy+uv*crop.zw;
                float2 dispersion=kyantDispersion>.01?kyantDispersionOffset(edge)*crop.zw/size:float2(0.);
                return shade(sampleWallpaper(q,dispersion,float2(-1.0e10),float2(1.0e10)),alpha,edge);
            }
        """
        // Lifted variant: "backdrop" is the RenderEffect input of a node that
        // extends the plate by [origin] on every side, so refraction may look
        // past the silhouette without sampling beyond the recorded backdrop.
        private const val LIFTED_SOURCE=HEADER+"""
            uniform float2 origin;
            uniform float2 limit;
        """+LENS+"""
            half4 main(float2 xy) {
                float2 p=xy-origin;
                if(p.x<0.0 || p.y<0.0 || p.x>size.x || p.y>size.y)return half4(0.0);
                half alpha=mask.eval(p).a;
                if(alpha<=half(.0001))return half4(0.0);
                float3 edge=kyantEdge(p);
                float2 q=clamp(origin+p+lensOffset(p,edge),float2(.5),limit-float2(.5));
                float2 dispersion=kyantDispersion>.01?kyantDispersionOffset(edge):float2(0.);
                return shade(sampleWallpaper(q,dispersion,float2(.5),limit-float2(.5)),alpha,edge);
            }
        """
    }
}
