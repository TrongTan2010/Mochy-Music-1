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
 * Authentic Apple iOS 26 Liquid Glass AGSL shader compatible with both Android 13+ RuntimeShader (SkSL)
 * and Mochy's GLES 3.00 AgslTranspiler (Android 10-12).
 *
 * Optical pipeline:
 *  - C2-continuous convex squircle meniscus bevel bending blurred backdrop light around the outer rim
 *  - Quadratic prismatic RGB chromatic dispersion concentrated on the steep curved bevel (High quality)
 *  - Luminous optical color vibrance (+34%) + adaptive light/dark legibility glass body
 *  - Internal total-internal-reflection thickness band + backdrop-colored caustic rim bounce
 *  - Apple's signature dual-diagonal opposing specular rim (top-left key + bottom-right counter arc)
 *  - Live liquid glass active tab pill refraction (pill, pillShown, pillLift)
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
    float e = max(0.5, 0.75 * max(density, 0.25));
    float dx = sdRoundedBox(p + float2(e, 0.0), b, r) - sdRoundedBox(p - float2(e, 0.0), b, r);
    float dy = sdRoundedBox(p + float2(0.0, e), b, r) - sdRoundedBox(p - float2(0.0, e), b, r);
    float len = max(length(float2(dx, dy)), 0.0001);
    return float2(dx, dy) / len;
}

float3 sampleClamped(float2 pos, float2 fallbackPos) {
    float2 lo = float2(1.0, 1.0);
    float2 hi = max(size - float2(1.0, 1.0), float2(2.0, 2.0));
    float2 p = clamp(pos, lo, hi);
    half4 s = content.eval(p);
    if (s.a >= 0.985) {
        return float3(s.rgb);
    }
    half4 fb = content.eval(clamp(fallbackPos, lo, hi));
    float3 fbRgb = fb.a > 0.01 ? float3(fb.rgb) / max(float(fb.a), 0.01) : float3(0.0);
    float3 sRgb = s.a > 0.01 ? float3(s.rgb) / max(float(s.a), 0.01) : fbRgb;
    return mix(fbRgb, sRgb, clamp(float(s.a), 0.0, 1.0));
}

half4 main(float2 fragCoord) {
    float dScale = max(density, 0.25);
    float2 center = size * 0.5;
    float2 halfBar = max(center - float2(margin), float2(2.0));
    float maxR = min(halfBar.x, halfBar.y);

    // Circular orbs (dock orbs, player glass buttons) stay true spheres regardless of dockCornerDp
    float isOrb = clamp(1.0 - abs(halfBar.x - halfBar.y) / max(maxR, 1.0), 0.0, 1.0);
    float rectR = clamp(min(radius, uCornerDp * dScale), 1.0, maxR);
    float r = mix(rectR, maxR, smoothstep(0.75, 0.98, isOrb));

    float2 local = fragCoord - center;
    float d = sdRoundedBox(local, halfBar, r);
    // Skip pixels completely outside the clipped glass shape (~53% of capsules, ~79% of orbs)
    if (d > 2.0) {
        return half4(0.0);
    }
    float edgeDist = max(-d, 0.0);
    float2 n = sdfNormal(local, halfBar, r);
    float refractAmt = clamp(uRefract, 0.0, 1.8);

    // Apple iOS 26 convex squircle meniscus: optically flat core, steep refractive crystal bevel at the edge
    float bevelW = mix(
        clamp(20.0 * dScale, 10.0, maxR * 0.92),
        maxR * 0.72,
        isOrb
    );
    float bevelT = clamp(1.0 - edgeDist / max(bevelW, 1.0), 0.0, 1.0);
    float t2 = bevelT * bevelT;
    float squircleDome = 1.0 - sqrt(max(1.0 - t2 * t2, 0.0));
    float meniscus = squircleDome * 0.74 + (t2 * bevelT) * 0.26;

    // Gentle convex water-drop interior curvature for orbs, calm optical clarity for wide capsules/cards
    float2 orbMag = -local * (0.14 * refractAmt * (1.0 - meniscus * 0.38));
    float2 capsuleBow = float2(-local.x * 0.008, -local.y * 0.032) * refractAmt;
    float2 interiorShift = capsuleBow * (1.0 - isOrb) + orbMag * isOrb;

    float maxSafeOut = max(margin - 2.0 * dScale, 4.0);
    float edgeStrength = min(mix(19.5, 23.5, isOrb) * dScale * refractAmt, maxSafeOut * 0.85);
    float2 refractShift = interiorShift + n * (meniscus * edgeStrength);

    // Embedded active tab Liquid Glass pill (rests smoothly inside the dock; lifts into foreground lens on drag)
    float pillMask = 0.0;
    float pillRim = 0.0;
    float pillSpec = 0.0;
    float2 pillShift = float2(0.0, 0.0);
    if (pillShown > 0.01 && pill.z > pill.x + 2.0 && pill.w > pill.y + 2.0) {
        float2 pc = (pill.xy + pill.zw) * 0.5;
        float2 pb = max((pill.zw - pill.xy) * 0.5, float2(2.0));
        float pr = min(pb.x, pb.y);
        float2 pLocal = fragCoord - pc;
        float pd = sdRoundedBox(pLocal, pb, pr);
        float pEdge = max(-pd, 0.0);
        pillMask = (1.0 - smoothstep(-1.0, 1.0, pd)) * clamp(pillShown, 0.0, 1.0);

        if (pillMask > 0.005) {
            float2 pn = sdfNormal(pLocal, pb, pr);
            float pBevelW = clamp(10.5 * dScale, 5.0, pr);
            float pBevelT = clamp(1.0 - pEdge / max(pBevelW, 1.0), 0.0, 1.0);
            float pT2 = pBevelT * pBevelT;
            float pMeniscus = (1.0 - sqrt(max(1.0 - pT2 * pT2, 0.0))) * 0.72 + (pT2 * pBevelT) * 0.28;
            pillShift = (-pLocal * (0.06 * refractAmt) + pn * (pMeniscus * 8.5 * dScale * refractAmt)) * pillMask;
            pillRim = (1.0 - smoothstep(0.0, 2.6 * dScale, pEdge)) * pillMask;
            float pKey = clamp(dot(pn, normalize(float2(-0.58, -0.81))), 0.0, 1.0);
            float pCounter = clamp(dot(pn, normalize(float2(0.58, 0.81))), 0.0, 1.0);
            pillSpec = pillRim * (0.18 + 0.62 * pow(max(pKey, 0.0001), 1.5) + 0.40 * pow(max(pCounter, 0.0001), 1.7));
        }
    }

    float2 samplePos = fragCoord + refractShift + pillShift;

    // Quadratic prismatic RGB dispersion strictly along the steep glass bevel (flat center stays razor-sharp)
    float3 bg;
    if (quality > 0.5 && refractAmt > 0.15) {
        float disp = min((meniscus * meniscus * mix(3.4, 4.4, isOrb) + pillRim * 1.5) * dScale * refractAmt, maxSafeOut * 0.15);
        float2 dispVec = n * disp;
        float rCh = sampleClamped(samplePos + dispVec, fragCoord).r;
        float gCh = sampleClamped(samplePos, fragCoord).g;
        float bCh = sampleClamped(samplePos - dispVec, fragCoord).b;
        bg = float3(rCh, gCh, bCh);
    } else {
        bg = sampleClamped(samplePos, fragCoord);
    }

    // Luminous optical saturation lift: light concentrated through crystal glass stays jewel-vivid
    float bgLuma = dot(bg, float3(0.2126, 0.7152, 0.0722));
    bg = mix(float3(bgLuma), bg, 1.34);
    bg = clamp(bg * 1.06, 0.0, 1.0);

    // Apple adaptive glass legibility: clear over balanced art, gently shaded over blinding white, softly lifted over AMOLED black
    float brightScrim = smoothstep(0.46, 0.92, bgLuma);
    float darkLift = 1.0 - smoothstep(0.0, 0.22, bgLuma);
    float3 chromeCol = float3(chrome.rgb);
    float tintA = clamp(uTintAlpha * 0.86 + brightScrim * 0.24, 0.06, 0.44);
    float3 col = mix(bg, chromeCol, tintA);
    col = col + float3(0.048, 0.052, 0.062) * darkLift;

    // Soft top dome specular crescent + subtle bottom internal bounce
    float vFrac = clamp((fragCoord.y - margin) / max(halfBar.y * 2.0, 1.0), 0.0, 1.0);
    float topCrescent = (1.0 - smoothstep(0.0, 0.36, vFrac)) * 0.088;
    float bottomBounce = smoothstep(0.76, 1.0, vFrac) * 0.042;
    col = col + float3(topCrescent + bottomBounce);

    // Total-internal-reflection dark thickness band right behind the curved bevel for 3D poured-glass depth
    float innerThickness = smoothstep(0.0, 2.8 * dScale, edgeDist) *
        (1.0 - smoothstep(2.8 * dScale, 9.6 * dScale, edgeDist));
    col = col * (1.0 - innerThickness * 0.14);

    // Active dock pill crystal surface tint & dual-diagonal micro-rim
    float3 accentCol = float3(accent.rgb);
    if (pillMask > 0.005) {
        float liftGlow = clamp(pillLift, 0.0, 1.25);
        float3 pillTint = mix(float3(1.0, 1.0, 1.0), accentCol, 0.16);
        col = col + pillTint * (0.12 + 0.08 * liftGlow) * pillMask;
        col = col + mix(float3(1.0, 1.0, 1.0), accentCol, 0.14) * pillSpec * (0.64 + 0.26 * liftGlow);
    }

    // Apple iOS 26 signature dual-diagonal opposing specular rim (top-left key + bottom-right counter arc)
    // paired with subtle backdrop-colored caustic bounce along the inner bevel.
    float rimGlowBand = 1.0 - smoothstep(0.0, 4.0 * dScale, edgeDist);
    float crispEdge = 1.0 - smoothstep(0.0, 1.35 * dScale, edgeDist);

    float keySpec = clamp(dot(n, normalize(float2(-0.58, -0.81))), 0.0, 1.0);
    float counterSpec = clamp(dot(n, normalize(float2(0.58, 0.81))), 0.0, 1.0);
    float endFresnel = pow(max(1.0 - abs(n.y), 0.0001), 2.2) * 0.24;

    float glowStrength = rimGlowBand * (
        0.09 +
        0.34 * pow(max(keySpec, 0.0001), 1.40) +
        0.22 * pow(max(counterSpec, 0.0001), 1.60) +
        endFresnel
    );
    float edgeStrengthSpec = crispEdge * (
        0.13 +
        0.64 * pow(max(keySpec, 0.0001), 1.65) +
        0.44 * pow(max(counterSpec, 0.0001), 1.85)
    );

    // Colored caustic bounce: vivid art under the glass softly tints the inner bevel glow
    float3 causticTint = mix(float3(1.0, 1.0, 1.0), clamp(bg * 1.42, 0.0, 1.0), 0.28);
    float3 rimColor = mix(causticTint, accentCol, clamp(uDynamicRim, 0.0, 0.50));
    col = col + rimColor * glowStrength + mix(float3(1.0, 1.0, 1.0), accentCol, clamp(uDynamicRim * 0.5, 0.0, 0.3)) * edgeStrengthSpec;

    return half4(clamp(col, 0.0, 1.0), 1.0);
}
"""

/**
 * Foreground optical Liquid Glass magnifying lens shader applied directly over the expanded dock
 * (capsule + tab icons + text labels) while the user holds or scrubs across the dock bar.
 * Refracts, magnifies, and prismatically bends the actual tab icons, labels, and dock borders
 * through a raised crystal droplet with Apple iOS 26 dual-diagonal specular rim lighting.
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
    float e = max(0.5, 0.75 * max(density, 0.25));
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

    float dScale = max(density, 0.25);
    float2 pc = (pill.xy + pill.zw) * 0.5;
    float2 baseHalf = max((pill.zw - pill.xy) * 0.5, float2(2.0));
    float speed = clamp(abs(velX), 0.0, 1.0);
    // Overflow cleanly above & below the 64dp dock capsule when lifted under a finger
    float growX = (8.0 + 3.5 * speed) * dScale * l;
    float growY = (9.2 - 1.4 * speed) * dScale * l;
    float2 pb = baseHalf + float2(growX, growY);
    float pr = min(pb.x, pb.y);

    float2 pLocal = fragCoord - pc;
    float d = sdRoundedBox(pLocal, pb, pr);
    float mask = 1.0 - smoothstep(-0.85, 0.85, d);

    // Soft ambient shadow cast onto the dock outside the floating glass lens
    if (mask <= 0.001) {
        float shadowDist = sdRoundedBox(pLocal - float2(0.0, 2.6 * dScale * l), pb, pr);
        float shadow = (1.0 - smoothstep(0.0, 8.5 * dScale, max(shadowDist, 0.0))) * 0.30 * clamp(l, 0.0, 1.0);
        if (shadow > 0.001) {
            float3 darkened = base.rgb * (1.0 - shadow * 0.65);
            float outA = clamp(base.a + shadow * 0.35 * (1.0 - base.a), 0.0, 1.0);
            return half4(clamp(darkened, float3(0.0), float3(outA)), outA);
        }
        return base;
    }

    float edgeDist = max(-d, 0.0);
    float2 n = sdfNormal(pLocal, pb, pr);

    // Convex squircle dome magnification in the center + steep Snell meniscus bend along the curved edge
    float bevelW = clamp(15.5 * dScale, 10.0, pr * 0.92);
    float bevelT = clamp(1.0 - edgeDist / max(bevelW, 1.0), 0.0, 1.0);
    float t2 = bevelT * bevelT;
    float rimCurve = (1.0 - sqrt(max(1.0 - t2 * t2, 0.0))) * 0.72 + (t2 * bevelT) * 0.28;
    float refScale = clamp(refract, 0.30, 1.60);
    float lClamped = clamp(l, 0.0, 1.0);

    float2 magShift = -pLocal * (0.145 * lClamped * refScale * (1.0 - rimCurve * 0.45));
    float2 edgeBend = -n * (rimCurve * 14.5 * dScale * lClamped * refScale);
    float2 samplePos = fragCoord + magShift + edgeBend;

    // Quadratic prismatic RGB chromatic dispersion along the thick curved glass bevel
    float disp = rimCurve * rimCurve * 2.6 * dScale * lClamped * refScale;
    half4 sR = sampleSafe(samplePos + n * disp);
    half4 sG = sampleSafe(samplePos);
    half4 sB = sampleSafe(samplePos - n * disp);
    float3 refrRgb = float3(sR.r, sG.g, sB.b);
    float refrA = clamp(max(sG.a, max(sR.a, sB.a)), 0.0, 1.0);

    // Ultra-clear crystal water-glass body so refracted icons/text stay sharp while overhanging edges stay glassy
    float glassA = clamp(0.14 * lClamped, 0.0, 0.19);
    float3 glassTint = float3(0.94, 0.96, 1.0) * glassA;
    float3 bodyRgb = refrRgb * (1.0 + 0.09 * lClamped) + glassTint * (1.0 - refrA * 0.55);
    float bodyA = clamp(refrA + glassA * (1.0 - refrA), 0.0, 1.0);

    // Subtle total-internal-reflection dark band right inside the curved rim for glass depth
    float tirBand = smoothstep(0.0, 2.6 * dScale, edgeDist) *
        (1.0 - smoothstep(2.6 * dScale, 7.6 * dScale, edgeDist));
    bodyRgb = bodyRgb * (1.0 - tirBand * 0.15 * lClamped);

    // Apple iOS 26 dual-diagonal opposing specular rim (top-left + bottom-right) + soft top dome crescent
    float rimBand = 1.0 - smoothstep(0.0, 3.2 * dScale, edgeDist);
    float crispRim = 1.0 - smoothstep(0.0, 1.3 * dScale, edgeDist);
    float keySpec = clamp(dot(n, normalize(float2(-0.58, -0.81))), 0.0, 1.0);
    float counterSpec = clamp(dot(n, normalize(float2(0.58, 0.81))), 0.0, 1.0);
    float endFresnel = pow(max(1.0 - abs(n.y), 0.0001), 2.2) * 0.28;

    float vFrac = clamp((pLocal.y + pb.y) / max(pb.y * 2.0, 1.0), 0.0, 1.0);
    float topSheen = (1.0 - smoothstep(0.0, 0.34, vFrac)) * 0.09 * lClamped;

    float spec = (
        rimBand * (0.12 + 0.44 * pow(max(keySpec, 0.0001), 1.4) + 0.28 * pow(max(counterSpec, 0.0001), 1.6) + endFresnel) +
        crispRim * (0.18 + 0.60 * pow(max(keySpec, 0.0001), 1.65) + 0.42 * pow(max(counterSpec, 0.0001), 1.85)) +
        topSheen
    ) * lClamped;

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

    /** Pre-compiles or transpiles the Liquid Glass shaders on a background thread so cold start & first dock drag never stall the main thread. */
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
                // Silky Apple iOS 26 Regular Liquid Glass blur (5.2dp): softens scrolling text into clean luminous
                // pools while keeping album colors vivid and curved bevel edges sharply refractive.
                blurDp = 5.2f,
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
    0f to Color(0xFF262936).copy(alpha = 0.66f),
    0.34f to Color(0xFF171922).copy(alpha = 0.60f),
    1f to Color(0xFF11131B).copy(alpha = 0.68f),
)

internal val LiquidGlassCardSheenBrush = Brush.verticalGradient(
    0f to Color.White.copy(alpha = 0.11f),
    0.32f to Color.Transparent,
    0.84f to Color.Transparent,
    1f to Color.White.copy(alpha = 0.035f),
)

internal val LiquidGlassCardRimBrush = Brush.linearGradient(
    0f to Color.White.copy(alpha = 0.44f),
    0.45f to Color.White.copy(alpha = 0.07f),
    1f to Color.White.copy(alpha = 0.28f),
)

internal val LiquidGlassSheetRimBrush = Brush.linearGradient(
    0f to Color.White.copy(alpha = 0.48f),
    0.38f to Color.White.copy(alpha = 0.09f),
    1f to Color.White.copy(alpha = 0.20f),
)

private class NavPillLensEffectCache {
    var width = -1f
    var height = -1f
    var leftQ = Int.MIN_VALUE
    var topQ = Int.MIN_VALUE
    var rightQ = Int.MIN_VALUE
    var bottomQ = Int.MIN_VALUE
    var liftQ = Int.MIN_VALUE
    var velQ = Int.MIN_VALUE
    var refractQ = Int.MIN_VALUE
    var density = -1f
    var effect: androidx.compose.ui.graphics.RenderEffect? = null
}

/**
 * Applies the foreground optical magnifying Liquid Glass lens directly over the dock stage
 * (Android 13+ AGSL RenderEffect refracting the actual tab icons, labels, and dock borders;
 * unclipped translucent crystal glass overlay fallback on older Android).
 * At rest (pill.lift == 0f), renderEffect is null so there is zero extra GPU overhead.
 */
@Composable
internal fun Modifier.navPillLensOverlay(
    pill: NavPillState,
    tabCount: Int,
    horizontalStageInset: Dp,
    verticalStageInset: Dp,
    rowPadding: Dp,
    enabled: () -> Boolean,
): Modifier = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
    val cache = remember { NavPillLensEffectCache() }
    navPillLensRenderEffect(
        pill = pill,
        tabCount = tabCount,
        horizontalStageInset = horizontalStageInset,
        verticalStageInset = verticalStageInset,
        rowPadding = rowPadding,
        enabled = enabled,
        cache = cache,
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
    cache: NavPillLensEffectCache,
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
    val velX = pill.dragVelocity.value.coerceIn(-1f, 1f)
    val refract = UiCustomTheme.liquidGlassRefraction.coerceIn(0.30f, 1.60f)
    val leftQ = (rect.left * 2f).roundToInt()
    val topQ = (rect.top * 2f).roundToInt()
    val rightQ = (rect.right * 2f).roundToInt()
    val bottomQ = (rect.bottom * 2f).roundToInt()
    val liftQ = (lift * 100f).roundToInt()
    val velQ = (velX * 50f).roundToInt()
    val refractQ = (refract * 100f).roundToInt()
    if (
        cache.effect == null ||
        cache.width != size.width ||
        cache.height != size.height ||
        cache.density != density ||
        cache.leftQ != leftQ ||
        cache.topQ != topQ ||
        cache.rightQ != rightQ ||
        cache.bottomQ != bottomQ ||
        cache.liftQ != liftQ ||
        cache.velQ != velQ ||
        cache.refractQ != refractQ
    ) {
        shader.setAgslUniform("size", size.width, size.height)
        shader.setAgslUniform("pill", rect.left, rect.top, rect.right, rect.bottom)
        shader.setAgslUniform("lift", lift)
        shader.setAgslUniform("density", density)
        shader.setAgslUniform("velX", velX)
        shader.setAgslUniform("refract", refract)
        cache.effect = agslRenderEffect(shader, "content").asComposeRenderEffect()
        cache.width = size.width
        cache.height = size.height
        cache.density = density
        cache.leftQ = leftQ
        cache.topQ = topQ
        cache.rightQ = rightQ
        cache.bottomQ = bottomQ
        cache.liftQ = liftQ
        cache.velQ = velQ
        cache.refractQ = refractQ
    }
    renderEffect = cache.effect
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
    borderWidth: Dp = com.mochyy.mochymusic.ui.utils.MochyMotionTokens.LiquidGlassSpecularBorderWidth,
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
