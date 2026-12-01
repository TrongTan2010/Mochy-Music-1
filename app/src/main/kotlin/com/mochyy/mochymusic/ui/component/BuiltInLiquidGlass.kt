// Built-in iOS 26 Liquid Glass optical refraction shader & crystal surface styling.
// Runs natively via AGSL RuntimeShader on Android 13+, transpiled GLES 3.0 on Android 10-12,
// and clean translucent crystal fallback on Android 7-9.

package com.mochyy.mochymusic.ui.component

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mochyy.mochymusic.modules.skin.ActiveGlass
import com.mochyy.mochymusic.modules.skin.SkinGlassFallback
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Optical iOS 26 Liquid Glass AGSL shader compatible with both Android 13+ RuntimeShader (SkSL)
 * and Mochy's GLES 3.00 AgslTranspiler (Android 10-12).
 *
 * Renders:
 *  - Curved capsule bevel refraction bending the blurred backdrop around the outer rim
 *  - Subtle prismatic RGB chromatic dispersion along high-curvature edges (High quality mode)
 *  - Live magnifying liquid lens droplet under the active / dragged dock pill (pill, pillShown, pillLift)
 *  - Directional top-left Fresnel specular highlight, inner glass thickness ring, and bottom caustic rim
 */
private const val LiquidGlassAgslSource = """
uniform shader content;
uniform float2 size;
uniform float margin;
uniform float radius;
uniform float density;
uniform float quality;
layout(color) uniform half4 chrome;
layout(color) uniform half4 accent;
uniform float kind;
uniform float4 pill;
uniform float pillShown;
uniform float pillLift;
uniform float uRefract;
uniform float uTintAlpha;
uniform float uCornerDp;
uniform float uDynamicRim;

float sdRoundedBox(float2 p, float2 b, float r) {
    float2 q = abs(p) - b + float2(r);
    return length(max(q, float2(0.0))) + min(max(q.x, q.y), 0.0) - r;
}

float2 sdfNormal(float2 p, float2 b, float r) {
    float e = max(1.0, 0.75 * density);
    float dx = sdRoundedBox(p + float2(e, 0.0), b, r) - sdRoundedBox(p - float2(e, 0.0), b, r);
    float dy = sdRoundedBox(p + float2(0.0, e), b, r) - sdRoundedBox(p - float2(0.0, e), b, r);
    float len = max(length(float2(dx, dy)), 0.0001);
    return float2(dx, dy) / len;
}

float3 sampleClamped(float2 pos) {
    float2 lo = float2(1.0, 1.0);
    float2 hi = max(size - float2(1.0, 1.0), float2(2.0, 2.0));
    float2 p = clamp(pos, lo, hi);
    return float3(content.eval(p).rgb);
}

half4 main(float2 fragCoord) {
    float2 center = size * 0.5;
    float2 halfBar = max(center - float2(margin), float2(2.0));
    float maxR = min(halfBar.x, halfBar.y);
    float r = clamp(min(radius, uCornerDp * max(density, 1.0)), 1.0, maxR);

    float2 local = fragCoord - center;
    float d = sdRoundedBox(local, halfBar, r);
    float edgeDist = max(-d, 0.0);
    float2 n = sdfNormal(local, halfBar, r);

    // Outer curved crystal bevel: pulls background inward like thick curved glass while keeping center sharp
    float bevelW = clamp(15.0 * max(density, 1.0), 12.0, maxR * 0.90);
    float bevelT = clamp(1.0 - edgeDist / bevelW, 0.0, 1.0);
    float dome = bevelT * bevelT * (3.0 - 2.0 * bevelT);
    float refractAmt = clamp(uRefract, 0.0, 1.8);
    float2 refractShift = n * (dome * 11.5 * max(density, 1.0) * refractAmt);

    // Magnifying iOS 26 liquid lens droplet for the active / dragged nav pill
    float pillMask = 0.0;
    float pillRim = 0.0;
    float pillTopSpec = 0.0;
    float2 pillShift = float2(0.0, 0.0);
    if (pillShown > 0.01 && pill.z > pill.x + 2.0 && pill.w > pill.y + 2.0) {
        float2 pc = (pill.xy + pill.zw) * 0.5;
        float2 pb = max((pill.zw - pill.xy) * 0.5, float2(2.0));
        float lift = clamp(pillLift, 0.0, 1.25);
        pb = pb + float2(2.4 * max(density, 1.0) * lift, 1.5 * max(density, 1.0) * lift);
        float pr = min(pb.x, pb.y);
        float2 pLocal = fragCoord - pc;
        float pd = sdRoundedBox(pLocal, pb, pr);
        float pEdge = max(-pd, 0.0);
        pillMask = (1.0 - smoothstep(-1.0, 1.0, pd)) * clamp(pillShown, 0.0, 1.0);

        if (pillMask > 0.005) {
            float2 pn;
            if (quality > 0.5) {
                pn = sdfNormal(pLocal, pb, pr);
            } else {
                pn = normalize(pLocal + float2(0.0001, 0.0001));
            }
            float pBevelW = clamp(9.0 * max(density, 1.0), 6.0, pr);
            float pBevelT = clamp(1.0 - pEdge / pBevelW, 0.0, 1.0);
            float pDome = pBevelT * pBevelT * (3.0 - 2.0 * pBevelT);
            // Convex magnification toward pill center + curved droplet edge refraction
            float mag = (0.10 + 0.10 * lift) * refractAmt;
            pillShift = (-pLocal * mag + pn * (pDome * 7.0 * max(density, 1.0) * refractAmt)) * pillMask;
            pillRim = smoothstep(2.6 * max(density, 1.0), 0.0, pEdge) * pillMask;
            float pTop = clamp(dot(pn, normalize(float2(-0.30, -0.95))), 0.0, 1.0);
            float pBot = clamp(dot(pn, normalize(float2(0.25, 0.96))), 0.0, 1.0);
            pillTopSpec = pillRim * (0.34 + 0.50 * pTop + 0.24 * pBot);
        }
    }

    float2 samplePos = fragCoord + refractShift + pillShift;

    // Sample refracted backdrop with subtle prismatic RGB dispersion along the curved bevel on High quality
    float3 bg;
    if (quality > 0.5 && refractAmt > 0.15) {
        float disp = (dome * 1.85 + pillRim * 1.15) * max(density, 1.0) * refractAmt;
        float2 dispVec = n * disp;
        float rCh = sampleClamped(samplePos + dispVec).r;
        float gCh = sampleClamped(samplePos).g;
        float bCh = sampleClamped(samplePos - dispVec).b;
        bg = float3(rCh, gCh, bCh);
    } else {
        bg = sampleClamped(samplePos);
    }

    // Subtle optical clarity lift so glass feels luminous rather than muddy gray
    bg = bg * 1.07;

    // Blend crystal glass tint (much clearer than matte frost so refracted artwork shines through)
    float3 chromeCol = float3(chrome.rgb);
    float tintA = clamp(uTintAlpha, 0.12, 0.68);
    float3 col = mix(bg, chromeCol, tintA);

    // Subtle glass saturation / depth sheen from top to bottom
    float vFrac = clamp((fragCoord.y - margin) / max(halfBar.y * 2.0, 1.0), 0.0, 1.0);
    float topSheen = (1.0 - smoothstep(0.0, 0.48, vFrac)) * 0.095;
    float bottomBounce = smoothstep(0.72, 1.0, vFrac) * 0.038;
    col = col + float3(topSheen + bottomBounce);

    // Inner depth ring right behind the bevel gives thick curved-glass dimensionality
    float innerShadow = smoothstep(0.0, 3.0 * max(density, 1.0), edgeDist) *
        (1.0 - smoothstep(3.0 * max(density, 1.0), 9.0 * max(density, 1.0), edgeDist));
    col = col * (1.0 - innerShadow * 0.07);

    // Active / dragged dock pill liquid glass interior tint + specular rim
    float3 accentCol = float3(accent.rgb);
    if (pillMask > 0.005) {
        float liftGlow = clamp(pillLift, 0.0, 1.25);
        float3 pillTint = mix(float3(1.0, 1.0, 1.0), accentCol, 0.24);
        col = col + pillTint * (0.10 + 0.08 * liftGlow) * pillMask;
        col = col + mix(float3(1.0, 1.0, 1.0), accentCol, 0.18) * pillTopSpec * (0.58 + 0.28 * liftGlow);
    }

    // Physically-lit outer Fresnel specular bevel rim (always crisp even over pure AMOLED black)
    float rimWidth = clamp(2.8 * max(density, 1.0), 2.0, 7.0);
    float rimBand = smoothstep(rimWidth, 0.0, edgeDist);
    float crispEdge = smoothstep(1.35 * max(density, 1.0), 0.0, edgeDist);

    float topLight = clamp(dot(n, normalize(float2(-0.34, -0.94))), 0.0, 1.0);
    float botLight = clamp(dot(n, normalize(float2(0.26, 0.96))), 0.0, 1.0);
    float sideFresnel = pow(1.0 - abs(n.y), 2.0) * 0.22;

    float specStrength = rimBand * (0.14 + 0.34 * pow(topLight, 1.35) + 0.18 * pow(botLight, 1.5) + sideFresnel)
        + crispEdge * (0.14 + 0.24 * topLight);
    float3 rimColor = mix(float3(1.0, 1.0, 1.0), accentCol, clamp(uDynamicRim, 0.0, 0.55));
    col = col + rimColor * specStrength;

    return half4(clamp(col, 0.0, 1.0), 1.0);
}
"""

internal object BuiltInLiquidGlass {
    private val compiledNativeShader: Any? by lazy {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching { createAgslShader(LiquidGlassAgslSource) }.getOrNull()
        } else null
    }

    private val compiledFallbackShader: TranspiledAgsl? by lazy {
        if (Build.VERSION.SDK_INT in Build.VERSION_CODES.Q..Build.VERSION_CODES.S_V2) {
            runCatching { AgslTranspiler.transpile(LiquidGlassAgslSource) }.getOrNull()
        } else null
    }

    private val staticFallback = SkinGlassFallback(sheen = 0.14f)

    /** Pre-compiles or transpiles the Liquid Glass shader on a background thread so cold start never stalls the first frame. */
    fun warmUp(scope: kotlinx.coroutines.CoroutineScope) {
        scope.launch(kotlinx.coroutines.Dispatchers.Default) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                compiledNativeShader
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                compiledFallbackShader
            }
        }
    }

    /**
     * Returns a memoized [ActiveGlass] backed by the built-in optical Liquid Glass shader.
     * Reuses the lazily-compiled shader instance so moving UI sliders updates uniforms at 120fps
     * without recompiling AGSL/GLSL.
     */
    @Composable
    fun rememberActiveGlass(): ActiveGlass {
        // Quantize to 2 decimals so tiny float jitter doesn't invalidate the RenderEffect cache
        val refract = (UiCustomTheme.liquidGlassRefraction.coerceIn(0.30f, 1.60f) * 100f).roundToInt() / 100f
        // Map user glass opacity (0.32..0.92) to a clearer crystal Liquid Glass tint (0.14..0.54)
        val rawOpacity = UiCustomTheme.glassOpacity.coerceIn(0.32f, 0.92f)
        val tintAlpha = (((rawOpacity - 0.32f) / 0.60f) * 0.40f + 0.14f).let { (it * 100f).roundToInt() / 100f }
        val cornerDp = UiCustomTheme.dockCornerDp.coerceIn(10f, 32f).roundToInt().toFloat()
        val dynamicRim = if (UiCustomTheme.dynamicDockColor && UiCustomTheme.detectedSongDockTint != null) {
            (UiCustomTheme.dockColorIntensity.coerceIn(0.20f, 0.85f) * 0.55f * 100f).roundToInt() / 100f
        } else 0f

        return remember(refract, tintAlpha, cornerDp, dynamicRim) {
            val isNative = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && compiledNativeShader != null
            val shader: Any? = if (isNative) compiledNativeShader else compiledFallbackShader
            ActiveGlass(
                moduleId = "mochy_builtin_liquid_glass",
                shader = shader,
                // Crisp subtle backdrop blur (~9dp) so curved-edge refraction bends clearly visible colors
                blurDp = 9f,
                marginDp = 16f,
                uniforms = mapOf(
                    "uRefract" to refract,
                    "uTintAlpha" to tintAlpha,
                    "uCornerDp" to cornerDp,
                    "uDynamicRim" to dynamicRim,
                ),
                // The shader draws its own physically-lit Fresnel bevel rim & magnifying nav pill droplet
                outline = false,
                shadow = true,
                drawsPill = true,
                isNative = isNative,
                fallback = staticFallback,
            )
        }
    }
}

/**
 * Specular Liquid Glass surface fill & directional Fresnel rim for cards, settings groups, and popup sheets.
 * Zero per-card GPU blur passes -> stays locked at 120fps on scrolling lists while visually matching the
 * refractive Liquid Glass Dock and Mini-Player.
 */
internal val LiquidGlassCardFillBrush = Brush.verticalGradient(
    0f to Color(0xFF282936).copy(alpha = 0.64f),
    0.35f to Color(0xFF181922).copy(alpha = 0.58f),
    1f to Color(0xFF12131A).copy(alpha = 0.66f),
)

internal val LiquidGlassCardSheenBrush = Brush.verticalGradient(
    0f to Color.White.copy(alpha = 0.085f),
    0.38f to Color.Transparent,
    0.85f to Color.Transparent,
    1f to Color.White.copy(alpha = 0.03f),
)

internal val LiquidGlassCardRimBrush = Brush.verticalGradient(
    0f to Color.White.copy(alpha = 0.28f),
    0.45f to Color.White.copy(alpha = 0.08f),
    1f to Color.White.copy(alpha = 0.16f),
)

internal val LiquidGlassSheetRimBrush = Brush.verticalGradient(
    0f to Color.White.copy(alpha = 0.32f),
    0.35f to Color.White.copy(alpha = 0.10f),
    1f to Color.White.copy(alpha = 0.06f),
)

/** Applies crystal Liquid Glass background, top sheen, and beveled Fresnel border when [UiCustomTheme.liquidGlassSurfaces] is on. */
fun Modifier.liquidGlassCard(
    shape: Shape,
    fallbackBackground: Color,
    borderWidth: Dp = 1.dp,
): Modifier = if (UiCustomTheme.liquidGlassSurfaces) {
    this
        .background(LiquidGlassCardFillBrush, shape)
        .drawWithContent {
            drawContent()
            drawRect(LiquidGlassCardSheenBrush)
        }
        .border(borderWidth, LiquidGlassCardRimBrush, shape)
} else {
    this.background(fallbackBackground, shape)
}
