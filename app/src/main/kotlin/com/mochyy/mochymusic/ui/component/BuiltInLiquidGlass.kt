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

    // Distinguish circular orbs ([Active Orb], [Search Orb]) from wide capsules ([4-Tab Dock], [Mini-Player])
    // so circular orbs bend like spherical water droplets while capsules bend like thick crystal glass cylinders.
    float isOrb = clamp(1.0 - abs(halfBar.x - halfBar.y) / max(maxR, 1.0), 0.0, 1.0);
    float refractAmt = clamp(uRefract, 0.0, 1.8);

    // Outer curved crystal bevel: strong Snell-like inward bend around the rim (matches iOS 27 Liquid Glass)
    float bevelW = mix(
        clamp(20.0 * max(density, 1.0), 15.0, maxR * 0.94),
        maxR * 0.82,
        isOrb
    );
    float bevelT = clamp(1.0 - edgeDist / max(bevelW, 1.0), 0.0, 1.0);
    float dome = bevelT * bevelT * (3.0 - 2.0 * bevelT);
    float steepRim = pow(bevelT, 1.55);

    // Subtle interior convex lens magnification: orbs magnify radially; capsules bow vertically like a glass rod
    float2 orbMag = -local * (0.11 * refractAmt * (1.0 - steepRim * 0.35));
    float2 capsuleBow = float2(-local.x * 0.012, -local.y * 0.075) * refractAmt;
    float2 interiorShift = capsuleBow * (1.0 - isOrb) + orbMag * isOrb;

    float edgeStrength = mix(20.5, 24.0, isOrb);
    float2 refractShift = interiorShift + n * (steepRim * edgeStrength * max(density, 1.0) * refractAmt);

    // Magnifying iOS 27 liquid lens droplet for the active / dragged nav pill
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
            float2 pn = sdfNormal(pLocal, pb, pr);
            float pBevelW = clamp(12.0 * max(density, 1.0), 7.0, pr);
            float pBevelT = clamp(1.0 - pEdge / max(pBevelW, 1.0), 0.0, 1.0);
            float pDome = pow(pBevelT, 1.5);
            // Real optical convex magnification inside the active tab droplet + curved edge refraction
            float mag = (0.16 + 0.14 * lift) * refractAmt;
            pillShift = (-pLocal * mag + pn * (pDome * 11.0 * max(density, 1.0) * refractAmt)) * pillMask;
            pillRim = smoothstep(3.0 * max(density, 1.0), 0.0, pEdge) * pillMask;
            float pTop = clamp(dot(pn, normalize(float2(-0.30, -0.95))), 0.0, 1.0);
            float pBot = clamp(dot(pn, normalize(float2(0.25, 0.96))), 0.0, 1.0);
            pillTopSpec = pillRim * (0.40 + 0.56 * pTop + 0.28 * pBot);
        }
    }

    float2 samplePos = fragCoord + refractShift + pillShift;

    // Sample refracted backdrop with vivid prismatic RGB dispersion along curved glass bevels
    float3 bg;
    if (quality > 0.5 && refractAmt > 0.15) {
        float disp = (steepRim * mix(2.8, 3.6, isOrb) + pillRim * 1.45) * max(density, 1.0) * refractAmt;
        float2 dispVec = n * disp;
        float rCh = sampleClamped(samplePos + dispVec).r;
        float gCh = sampleClamped(samplePos).g;
        float bCh = sampleClamped(samplePos - dispVec).b;
        bg = float3(rCh, gCh, bCh);
    } else {
        bg = sampleClamped(samplePos);
    }

    // Crystal optical clarity lift so refracted album artwork pops vibrantly through the glass
    bg = bg * 1.09;

    // Ultra-clear crystal glass tint (keeps refracted colors vivid rather than milky fog)
    float3 chromeCol = float3(chrome.rgb);
    float tintA = clamp(uTintAlpha, 0.04, 0.34);
    float3 col = mix(bg, chromeCol, tintA);

    // Subtle glass top-specular sheen & bottom caustic bounce
    float vFrac = clamp((fragCoord.y - margin) / max(halfBar.y * 2.0, 1.0), 0.0, 1.0);
    float topSheen = (1.0 - smoothstep(0.0, 0.44, vFrac)) * 0.105;
    float bottomBounce = smoothstep(0.74, 1.0, vFrac) * 0.055;
    col = col + float3(topSheen + bottomBounce);

    // Subtle dark total-internal-reflection band right behind the curved edge for thick glass depth
    float innerShadow = smoothstep(0.0, 3.2 * max(density, 1.0), edgeDist) *
        (1.0 - smoothstep(3.2 * max(density, 1.0), 10.5 * max(density, 1.0), edgeDist));
    col = col * (1.0 - innerShadow * 0.12);

    // Active / dragged dock pill liquid glass interior tint + specular rim
    float3 accentCol = float3(accent.rgb);
    if (pillMask > 0.005) {
        float liftGlow = clamp(pillLift, 0.0, 1.25);
        float3 pillTint = mix(float3(1.0, 1.0, 1.0), accentCol, 0.24);
        col = col + pillTint * (0.11 + 0.09 * liftGlow) * pillMask;
        col = col + mix(float3(1.0, 1.0, 1.0), accentCol, 0.18) * pillTopSpec * (0.62 + 0.30 * liftGlow);
    }

    // Physically-lit outer Fresnel specular bevel rim (always crisp even over pure AMOLED black)
    float rimWidth = clamp(3.2 * max(density, 1.0), 2.2, 8.0);
    float rimBand = smoothstep(rimWidth, 0.0, edgeDist);
    float crispEdge = smoothstep(1.45 * max(density, 1.0), 0.0, edgeDist);

    float topLight = clamp(dot(n, normalize(float2(-0.34, -0.94))), 0.0, 1.0);
    float botLight = clamp(dot(n, normalize(float2(0.26, 0.96))), 0.0, 1.0);
    float sideFresnel = pow(1.0 - abs(n.y), 2.0) * 0.28;

    float specStrength = rimBand * (0.18 + 0.42 * pow(topLight, 1.30) + 0.24 * pow(botLight, 1.45) + sideFresnel)
        + crispEdge * (0.18 + 0.30 * topLight);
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
        // Map user glass opacity (0.32..0.92) to ultra-clear crystal water-glass tint (0.04..0.24)
        val rawOpacity = UiCustomTheme.glassOpacity.coerceIn(0.32f, 0.92f)
        val tintAlpha = (((rawOpacity - 0.32f) / 0.60f) * 0.20f + 0.04f).let { (it * 100f).roundToInt() / 100f }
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
                // Ultra-crisp optical glass (2.4dp micro-softness) so curved bevels refract artwork sharply like water/glass
                blurDp = 2.4f,
                marginDp = 24f,
                uniforms = mapOf(
                    "uRefract" to refract,
                    "uTintAlpha" to tintAlpha,
                    "uCornerDp" to cornerDp,
                    "uDynamicRim" to dynamicRim,
                ),
                // The shader draws its own physically-lit Fresnel bevel rim & magnifying nav pill droplet
                outline = false,
                shadow = true,
                drawsPill = shader != null,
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
