package com.cosmod.launcherglass.ui

import android.graphics.ColorMatrixColorFilter
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Android View adaptation of suqi8/coui's MaterialBlurDefaults.bottomSheet(isDark = true). */
internal object CouiBottomSheetMaterial {
    const val fallbackColor = 0xff202020.toInt()
    private const val radiusPx = 400f
    private const val mix = 0xa4515151.toInt()
    private const val blend = 0xb30f0f0f.toInt()

    // Match the variance of the four Kawase passes, then convert sigma to HWUI's radius.
    private val sigma = radiusPx / 8f * sqrt(.8f * (1 + 1 + 4 + 9))
    val backdropMargin = (sigma * 2f).roundToInt()
    val effect: RenderEffect by lazy {
        val radius = (sigma - .5f) / .57735f
        val blur = RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP)
        if (Build.VERSION.SDK_INT >= 33) {
            val shader = RuntimeShader(materialShader).apply {
                setFloatUniform("mixGray", (mix and 0xff) / 255f, (mix ushr 24) / 255f)
                setFloatUniform("blendGray", (blend and 0xff) / 255f, (blend ushr 24) / 255f)
            }
            RenderEffect.createChainEffect(RenderEffect.createRuntimeShaderEffect(shader, "backdrop"), blur)
        } else {
            // The lower branch of Overlay covers most of the dark preset's input range.
            val mixAlpha = (mix ushr 24) / 255f
            val blendAlpha = (blend ushr 24) / 255f
            val overlay = 1f - blendAlpha + 2f * (blend and 0xff) / 255f * blendAlpha
            val scale = (1f - mixAlpha) * overlay
            val offset = (mix and 0xff) * mixAlpha * overlay
            val filter = ColorMatrixColorFilter(floatArrayOf(
                scale, 0f, 0f, 0f, offset,
                0f, scale, 0f, 0f, offset,
                0f, 0f, scale, 0f, offset,
                0f, 0f, 0f, 1f, 0f
            ))
            RenderEffect.createColorFilterEffect(filter, blur)
        }
    }

    private const val materialShader = """
        uniform shader backdrop;
        uniform float2 mixGray;
        uniform float2 blendGray;

        half4 main(float2 p) {
            half4 pixel = backdrop.eval(p);
            float3 base = mix(float3(pixel.rgb) / max(float(pixel.a), 0.0001),
                float3(mixGray.x), mixGray.y);
            float3 low = 2.0 * blendGray.x * base;
            float3 high = 1.0 - 2.0 * (1.0 - blendGray.x) * (1.0 - base);
            float3 result = mix(base, mix(low, high, step(float3(0.5), base)), blendGray.y);
            float noise = fract(52.9829189 * fract(dot(floor(p), float2(0.06711056, 0.00583715))));
            return half4(half3(clamp(result + (noise - 0.5) * 0.01, 0.0, 1.0) * pixel.a), pixel.a);
        }
    """
}
