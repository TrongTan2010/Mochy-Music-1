// Built-in iOS 26 Liquid Glass optical refraction shader & crystal surface styling.
// Runs natively via AGSL RuntimeShader on Android 13+, transpiled GLES 3.0 on Android 10-12,
// and clean translucent crystal fallback on Android 7-9.

package com.mochyy.mochymusic.ui.component

import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mochyy.mochymusic.modules.skin.ActiveGlass
import com.mochyy.mochymusic.modules.skin.SkinGlassFallback
import kotlinx.coroutines.launch
import kotlin.math.abs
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
        // Fade out the background resting pill as the foreground magnifying glass lens lifts over the tabs
        float restWeight = clamp(1.0 - lift * 1.45, 0.0, 1.0);
        pillMask = (1.0 - smoothstep(-1.0, 1.0, pd)) * clamp(pillShown, 0.0, 1.0) * restWeight;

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

/**
 * Foreground optical Liquid Glass magnifying lens shader applied directly over the expanded dock
 * (capsule + tab icons + text labels) while the user holds or scrubs across the dock bar.
 * Refracts, magnifies, and prismatically bends the actual tab icons, labels, and dock borders
 * through a raised crystal droplet that overflows above and below the dock capsule.
 */
private const val NavPillLensAgslSource = """
uniform shader content;
uniform float2 size;
uniform float4 pill;
uniform float lift;
uniform float density;
uniform float velX;
uniform float refract;

float sdRoundedBox(float2 p, float2 b, float r) {
    float2 q = abs(p) - b + float2(r);
    return length(max(q, float2(0.0))) + min(max(q.x, q.y), 0.0) - r;
}

float2 sdfNormal(float2 p, float2 b, float r) {
    float e = max(1.0, 0.75 * density);
    float dx = sdRoundedBox(p + float2(e, 0.0), b, r) - sdRoundedBox(p - float2(e, 0.0), b, r);
    float dy = sdRoundedBox(p + float2(0.0, e), b, r) - sdRoundedBox(p - float2(0.0, e), b, r);
    return float2(dx, dy) / max(length(float2(dx, dy)), 0.0001);
}

half4 sampleSafe(float2 pos) {
    float2 p = clamp(pos, float2(0.5, 0.5), max(size - float2(0.5, 0.5), float2(1.0, 1.0)));
    return content.eval(p);
}

half4 main(float2 fragCoord) {
    half4 base = content.eval(fragCoord);
    float l = clamp(lift, 0.0, 1.15);
    if (l <= 0.005 || pill.z <= pill.x + 2.0 || pill.w <= pill.y + 2.0) {
        return base;
    }

    float2 pc = (pill.xy + pill.zw) * 0.5;
    float2 baseHalf = max((pill.zw - pill.xy) * 0.5, float2(2.0));
    float speed = clamp(abs(velX), 0.0, 1.0);
    // Overflow cleanly above & below the 64dp dock capsule when lifted under a finger
    float growX = (8.0 + 3.5 * speed) * density * l;
    float growY = (9.2 - 1.4 * speed) * density * l;
    float2 pb = baseHalf + float2(growX, growY);
    float pr = min(pb.x, pb.y);

    float2 pLocal = fragCoord - pc;
    float d = sdRoundedBox(pLocal, pb, pr);
    float mask = 1.0 - smoothstep(-0.85, 0.85, d);

    // Soft ambient shadow cast onto the dock outside the floating glass lens
    if (mask <= 0.001) {
        float shadowDist = sdRoundedBox(pLocal - float2(0.0, 2.4 * density * l), pb, pr);
        float shadow = (1.0 - smoothstep(0.0, 8.0 * density, max(shadowDist, 0.0))) * 0.28 * clamp(l, 0.0, 1.0);
        if (shadow > 0.001) {
            float3 darkened = base.rgb * (1.0 - shadow * 0.65);
            float outA = clamp(base.a + shadow * 0.35 * (1.0 - base.a), 0.0, 1.0);
            return half4(clamp(darkened, float3(0.0), float3(outA)), outA);
        }
        return base;
    }

    float edgeDist = max(-d, 0.0);
    float2 n = sdfNormal(pLocal, pb, pr);

    // Convex dome magnification in the center + Snell meniscus bevel bend along the curved edge
    float bevelW = clamp(15.5 * density, 10.0, pr * 0.92);
    float bevelT = clamp(1.0 - edgeDist / max(bevelW, 1.0), 0.0, 1.0);
    float rimCurve = pow(bevelT, 1.7);
    float refScale = clamp(refract, 0.55, 1.6);
    float lClamped = clamp(l, 0.0, 1.0);

    float2 magShift = -pLocal * (0.145 * lClamped * refScale * (1.0 - rimCurve * 0.45));
    float2 edgeBend = -n * (rimCurve * 14.0 * density * lClamped * refScale);
    float2 samplePos = fragCoord + magShift + edgeBend;

    // Subtle prismatic RGB chromatic dispersion along the thick curved glass bevel
    float disp = rimCurve * 1.9 * density * lClamped * refScale;
    half4 sR = sampleSafe(samplePos + n * disp);
    half4 sG = sampleSafe(samplePos);
    half4 sB = sampleSafe(samplePos - n * disp);
    float3 refrRgb = float3(sR.r, sG.g, sB.b);
    float refrA = clamp(max(sG.a, max(sR.a, sB.a)), 0.0, 1.0);

    // Ultra-clear crystal water-glass body so refracted icons/text stay sharp while overhanging edges stay glassy
    float glassA = clamp(0.15 * lClamped, 0.0, 0.20);
    float3 glassTint = float3(0.92, 0.94, 0.98) * glassA;
    float3 bodyRgb = refrRgb * (1.0 + 0.08 * lClamped) + glassTint * (1.0 - refrA * 0.55);
    float bodyA = clamp(refrA + glassA * (1.0 - refrA), 0.0, 1.0);

    // Subtle total-internal-reflection dark band right inside the curved rim for glass depth
    float tirBand = smoothstep(0.0, 2.5 * density, edgeDist) *
        (1.0 - smoothstep(2.5 * density, 7.2 * density, edgeDist));
    bodyRgb = bodyRgb * (1.0 - tirBand * 0.14 * lClamped);

    // Directional top-left & bottom-right Fresnel specular rim + subtle top dome sheen
    float rimBand = smoothstep(2.6 * density, 0.0, edgeDist);
    float crispRim = smoothstep(1.25 * density, 0.0, edgeDist);
    float topLight = clamp(dot(n, normalize(float2(-0.24, -0.97))), 0.0, 1.0);
    float botLight = clamp(dot(n, normalize(float2(0.20, 0.98))), 0.0, 1.0);
    float sideFresnel = pow(1.0 - abs(n.y), 2.0) * 0.36;

    float vFrac = clamp((pLocal.y + pb.y) / max(pb.y * 2.0, 1.0), 0.0, 1.0);
    float topSheen = (1.0 - smoothstep(0.0, 0.36, vFrac)) * 0.095 * lClamped;

    float spec = (rimBand * (0.20 + 0.50 * pow(topLight, 1.35) + 0.30 * pow(botLight, 1.45) + sideFresnel)
        + crispRim * (0.28 + 0.38 * topLight) + topSheen) * lClamped;

    float outA = clamp(bodyA + spec * (1.0 - bodyA), 0.0, 1.0);
    float3 outRgb = clamp(bodyRgb + float3(spec), float3(0.0), float3(outA));

    half4 lensColor = half4(outRgb, outA);
    return mix(base, lensColor, half(mask));
}
"""

internal object BuiltInLiquidGlass {
    private val compiledNativeShader: Any? by lazy {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching { createAgslShader(LiquidGlassAgslSource) }.getOrNull()
        } else null
    }

    internal val navPillLensShader: Any? by lazy {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching { createAgslShader(NavPillLensAgslSource) }.getOrNull()
        } else null
    }

    private val compiledFallbackShader: TranspiledAgsl? by lazy {
        if (Build.VERSION.SDK_INT in Build.VERSION_CODES.Q..Build.VERSION_CODES.S_V2) {
            runCatching { AgslTranspiler.transpile(LiquidGlassAgslSource) }.getOrNull()
        } else null
    }

    private val staticFallback = SkinGlassFallback(sheen = 0.14f)

    /** Pre-compiles or transpiles the Liquid Glass shaders on a background thread so cold start never stalls the first frame. */
    fun warmUp(scope: kotlinx.coroutines.CoroutineScope) {
        scope.launch(kotlinx.coroutines.Dispatchers.Default) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                compiledNativeShader
                navPillLensShader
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

/**
 * Applies the foreground optical magnifying Liquid Glass lens directly over the dock stage
 * (Android 13+ AGSL RenderEffect refracting the actual tab icons, labels, and dock borders;
 * unclipped translucent crystal glass overlay fallback on older Android).
 * At rest (pill.lift == 0f), renderEffect is null so there is zero extra GPU overhead.
 */
internal fun Modifier.navPillLensOverlay(
    pill: NavPillState,
    tabCount: Int,
    horizontalStageInset: Dp,
    verticalStageInset: Dp,
    rowPadding: Dp,
    enabled: () -> Boolean,
): Modifier = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
    navPillLensRenderEffect(
        pill = pill,
        tabCount = tabCount,
        horizontalStageInset = horizontalStageInset,
        verticalStageInset = verticalStageInset,
        rowPadding = rowPadding,
        enabled = enabled,
    )
} else {
    navPillLensFallbackOverlay(
        pill = pill,
        tabCount = tabCount,
        horizontalStageInset = horizontalStageInset,
        verticalStageInset = verticalStageInset,
        rowPadding = rowPadding,
        enabled = enabled,
    )
}

@RequiresApi(33)
private fun Modifier.navPillLensRenderEffect(
    pill: NavPillState,
    tabCount: Int,
    horizontalStageInset: Dp,
    verticalStageInset: Dp,
    rowPadding: Dp,
    enabled: () -> Boolean,
): Modifier = graphicsLayer {
    val shader = BuiltInLiquidGlass.navPillLensShader
    val lift = pill.lift.value
    if (shader == null || !enabled() || lift <= 0.005f || pill.shown.value <= 0.005f || size.width <= 1f || size.height <= 1f) {
        renderEffect = null
        return@graphicsLayer
    }
    val hInset = horizontalStageInset.toPx()
    val vInset = verticalStageInset.toPx()
    val rowPad = rowPadding.toPx()
    val rowSize = Size(
        width = (size.width - (hInset + rowPad) * 2f).coerceAtLeast(1f),
        height = (size.height - vInset * 2f).coerceAtLeast(1f),
    )
    val rect = pill.rect(rowSize, tabCount, this)?.translate(hInset + rowPad, vInset)
    if (rect == null) {
        renderEffect = null
        return@graphicsLayer
    }
    shader.setAgslUniform("size", size.width, size.height)
    shader.setAgslUniform("pill", rect.left, rect.top, rect.right, rect.bottom)
    shader.setAgslUniform("lift", lift)
    shader.setAgslUniform("density", density)
    shader.setAgslUniform("velX", pill.dragVelocity.value.coerceIn(-1f, 1f))
    shader.setAgslUniform("refract", UiCustomTheme.liquidGlassRefraction.coerceIn(0.65f, 1.55f))
    renderEffect = agslRenderEffect(shader, "content").asComposeRenderEffect()
}

private fun Modifier.navPillLensFallbackOverlay(
    pill: NavPillState,
    tabCount: Int,
    horizontalStageInset: Dp,
    verticalStageInset: Dp,
    rowPadding: Dp,
    enabled: () -> Boolean,
): Modifier = drawWithContent {
    drawContent()
    val lift = pill.lift.value.coerceIn(0f, 1.15f)
    if (!enabled() || lift <= 0.005f || pill.shown.value <= 0.005f) return@drawWithContent
    val hInset = horizontalStageInset.toPx()
    val vInset = verticalStageInset.toPx()
    val rowPad = rowPadding.toPx()
    val rowSize = Size(
        width = (size.width - (hInset + rowPad) * 2f).coerceAtLeast(1f),
        height = (size.height - vInset * 2f).coerceAtLeast(1f),
    )
    val rect = pill.rect(rowSize, tabCount, this)?.translate(hInset + rowPad, vInset) ?: return@drawWithContent
    val speed = abs(pill.dragVelocity.value).coerceIn(0f, 1f)
    val growX = (8.dp + 3.5.dp * speed).toPx() * lift
    val growY = (9.2.dp - 1.4.dp * speed).toPx() * lift
    val topLeft = Offset(rect.left - growX, rect.top - growY)
    val pillSize = Size(rect.width + growX * 2f, rect.height + growY * 2f)
    val cr = CornerRadius(pillSize.height / 2f)

    drawRoundRect(
        brush = Brush.verticalGradient(
            0f to Color.White.copy(alpha = 0.20f * lift.coerceAtMost(1f)),
            0.5f to Color.White.copy(alpha = 0.07f * lift.coerceAtMost(1f)),
            1f to Color.White.copy(alpha = 0.14f * lift.coerceAtMost(1f)),
            startY = topLeft.y,
            endY = topLeft.y + pillSize.height,
        ),
        topLeft = topLeft,
        size = pillSize,
        cornerRadius = cr,
    )
    val strokePx = 1.35.dp.toPx()
    val half = strokePx / 2f
    drawRoundRect(
        brush = Brush.verticalGradient(
            0f to Color.White.copy(alpha = 0.72f * lift.coerceAtMost(1f)),
            0.5f to Color.White.copy(alpha = 0.14f * lift.coerceAtMost(1f)),
            1f to Color.White.copy(alpha = 0.42f * lift.coerceAtMost(1f)),
            startY = topLeft.y,
            endY = topLeft.y + pillSize.height,
        ),
        topLeft = Offset(topLeft.x + half, topLeft.y + half),
        size = Size((pillSize.width - strokePx).coerceAtLeast(0f), (pillSize.height - strokePx).coerceAtLeast(0f)),
        cornerRadius = CornerRadius((cr.x - half).coerceAtLeast(0f)),
        style = Stroke(strokePx),
    )
}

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
