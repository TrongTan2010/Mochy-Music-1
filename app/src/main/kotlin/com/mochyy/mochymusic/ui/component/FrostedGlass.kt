// FrostedGlass.kt

package com.mochyy.mochymusic.ui.component

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.unit.dp
import com.mochyy.mochymusic.constants.ChromeGlassStyle
import com.mochyy.mochymusic.constants.ChromeGlassStyleKey
import com.mochyy.mochymusic.constants.DisableBlurKey
import com.mochyy.mochymusic.ui.theme.LookShapes
import com.mochyy.mochymusic.ui.theme.LookTheme
import com.mochyy.mochymusic.ui.utils.MochyMotionTokens
import com.mochyy.mochymusic.utils.rememberEnumPreference
import com.mochyy.mochymusic.utils.rememberPreference

/*
 * Apple Music iOS 18 / Liquid Glass floating chrome for the nav dock and the mini player:
 * translucent obsidian-slate glass (#16161E at 68% alpha), directional top-to-bottom specular
 * rim and inner sheen, and a deeper floating shadow beneath both capsules.
 */

/** How much of the chrome colour covers the blurred app (crystal-clear iOS 26 / ColorOS 17 glass). */
private const val FrostTintAlpha = 0.50f

/** Minimum dark translucent tint alpha when blur is unavailable (API < 31 or blur off) so text keeps >= 4.5:1 WCAG contrast. */
private const val FallbackHighContrastAlpha = 0.86f

/** Specular rim thickness (1.dp) for floating Liquid Glass capsules, with a single cached Stroke per density. */
private val ChromeOutlineWidth = 1.dp
private var cachedOutlineWidthPx = -1f
private var cachedOutlineStroke = Stroke(3f)
private fun chromeOutlineStrokeFor(widthPx: Float): Stroke {
    if (widthPx != cachedOutlineWidthPx) {
        cachedOutlineWidthPx = widthPx
        cachedOutlineStroke = Stroke(widthPx)
    }
    return cachedOutlineStroke
}
private val ChromeOutlineBrush = Brush.verticalGradient(
    0f to Color.White.copy(alpha = 0.60f),
    0.42f to Color.White.copy(alpha = 0.14f),
    1f to Color.White.copy(alpha = 0.32f),
)

/** Inner top specular refraction sheen across the curved Liquid Glass surface. */
private val LiquidGlassSheenBrush = Brush.verticalGradient(
    0f to Color.White.copy(alpha = 0.20f),
    0.34f to Color.Transparent,
    0.82f to Color.Transparent,
    1f to Color.White.copy(alpha = 0.07f),
)

/** Lifts the floating Liquid Glass dock and mini-player capsules off the page. */
val ChromeShadow = Shadow(radius = 22.dp, color = Color.Black.copy(alpha = 0.42f), spread = 2.dp)

/** The lit tab's pill in the nav bar, and the round press behind the mini player's buttons. */
val ChromeHighlightColor: Color get() = if (LookTheme.pureOutline || LookTheme.noGrey) Color.Transparent else Color.White.copy(alpha = 0.18f)

// a faint grain over the glass, a dark blur only has a few shades to work with so without it the glass shows bands, this breaks them up and is too faint to see as grain
private const val FrostGrainAlpha = 0.035f
private const val FrostGrainTileSize = 64

/** A small tile of grain, half lighter and half darker pixels, repeated over the glass. Made once. */
private val FrostGrainBrush: ShaderBrush by lazy {
    val random = java.util.Random(0x6A55)
    val pixels = IntArray(FrostGrainTileSize * FrostGrainTileSize) {
        val alpha = random.nextInt(256) shl 24
        if (random.nextBoolean()) alpha or 0xFFFFFF else alpha
    }
    val tile = android.graphics.Bitmap.createBitmap(
        pixels, FrostGrainTileSize, FrostGrainTileSize, android.graphics.Bitmap.Config.ARGB_8888,
    )
    ShaderBrush(ImageShader(tile.asImageBitmap(), TileMode.Repeated, TileMode.Repeated))
}

// the frosted glass behind the nav bar and the mini player, the blur reads a margin of the app around the glass becuase it used to repeat the edge row and smear anything bright touching an edge across the whole bar, the parent has to clip it to its shape
@Composable
fun FrostedChromeGlass(
    state: GlassState,
    pureBlack: Boolean,
    accentWash: (() -> Color)?,
    modifier: Modifier = Modifier,
    // which bar this is, so a look's glass shader can draw each one its own way
    surface: ChromeSurface = ChromeSurface.NavBar,
    // the lit tab's pill for a glass that draws it, given the bar's size; read while drawing
    pill: ((Size) -> ChromePill?)? = null,
    // enables live gpu fallback blur on android 10-11 whenever blur is on
    fallbackBlur: Boolean = true,
    // lets chrome bars outside LocalAppContentObscured pause fallback captures behind the open player
    obscured: (() -> Boolean)? = null,
) {
    if (LookTheme.noBlur) {
        Box(modifier = modifier.fillMaxSize().background(LookTheme.cardFill(Color.Black)))
        return
    }
    val moduleGlass = rememberChromeModuleGlass()
    if (moduleGlass != null) {
        if (moduleGlass.isNative && moduleGlass.shader != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ModuleChromeGlass(state, moduleGlass, pureBlack, accentWash, surface, modifier, pill)
            return
        }
        val transpiled = moduleGlass.shader as? TranspiledAgsl
        if (!moduleGlass.isNative && transpiled != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            var glFailed by remember(moduleGlass) { mutableStateOf(false) }
            if (!glFailed) {
                FallbackModuleChromeGlass(
                    state = state,
                    glass = moduleGlass,
                    transpiled = transpiled,
                    pureBlack = pureBlack,
                    accentWash = accentWash,
                    surface = surface,
                    onFailed = { glFailed = true },
                    modifier = modifier,
                    pill = pill,
                    obscuredOverride = obscured,
                )
                return
            }
        }
        moduleGlass.fallback?.let { staticFallback ->
            StaticFallbackChromeGlass(staticFallback, pureBlack, accentWash, modifier)
            return
        }
    }
    val color = if (pureBlack) Color.Black else GlassChromeColor
    // the grain only matters on the finer, high quality glass
    val grain = LocalBlurQuality.current == com.mochyy.mochymusic.constants.BlurQuality.HIGH
    val (blurOff) = rememberPreference(DisableBlurKey, defaultValue = false)
    val liveBlurActive = !blurOff && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val tintAlpha = if (liveBlurActive) {
        UiCustomTheme.glassOpacity.coerceIn(0.32f, 0.92f)
    } else {
        // Older APIs / blur disabled: translucent dark fallback guaranteeing >= 4.5:1 contrast for icons & labels
        maxOf(UiCustomTheme.glassOpacity, FallbackHighContrastAlpha).coerceIn(FallbackHighContrastAlpha, 0.94f)
    }
    Box(
        modifier = modifier.drawWithContent {
            drawContent()
            drawRect(brush = LiquidGlassSheenBrush)
            if (grain && liveBlurActive) drawRect(brush = FrostGrainBrush, alpha = FrostGrainAlpha)
        }
    ) {
        GlassPillBackground(
            state = state,
            // Fixed blur radius on API 31+ (never animated per frame)
            blurRadius = { GlassChromeBlurRadius },
            tint = color.copy(alpha = tintAlpha),
            foundationColor = if (liveBlurActive) color else color.copy(alpha = FallbackHighContrastAlpha),
            accentWash = accentWash,
            // Only reaches the margin's outer edge now, too far out to show.
            tileMode = android.graphics.Shader.TileMode.CLAMP,
            bleed = true,
            fallbackBlur = fallbackBlur,
            obscured = obscured,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

/** the active optical glass for floating chrome bars (built-in iOS 26 Liquid Glass or an active look module's shader); null for classic Frosted chrome */
@Composable
internal fun rememberChromeModuleGlass(): com.mochyy.mochymusic.modules.skin.ActiveGlass? {
    // android 13+ runs native agsl, 10-12 runs the gles 3.0 fallback, and 7-9 uses an optional static fallback; blur off keeps plain chrome
    val (style) = rememberEnumPreference(ChromeGlassStyleKey, defaultValue = ChromeGlassStyle.LIQUID_GLASS)
    val (blurOff) = rememberPreference(DisableBlurKey, defaultValue = false)
    if (blurOff || LookTheme.noBlur) return null

    val glass = when (style) {
        ChromeGlassStyle.LIQUID_GLASS -> BuiltInLiquidGlass.rememberActiveGlass()
        ChromeGlassStyle.MODULE -> com.mochyy.mochymusic.modules.skin.ActiveSkin.glass
        ChromeGlassStyle.FROSTED -> null
    } ?: return null

    val liveSupported = when {
        glass.isNative -> glass.shader != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
        else -> glass.shader is TranspiledAgsl && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
    }
    return glass.takeIf { liveSupported || it.fallback != null }
}

/** the bars that share the chrome glass; [kind] is the number a look's glass shader gets for each */
enum class ChromeSurface(val kind: Float) { NavBar(0f), MiniPlayer(1f), WideBar(2f) }

/**
 * The chrome's specular Liquid Glass rim round a rounded rect, kept just inside it so the parent's
 * clip can't shave half of it off. [alpha] fades it, for the mini player as it opens.
 */
fun DrawScope.drawChromeOutline(
    topLeft: Offset,
    size: Size,
    cornerRadius: Float,
    alpha: Float = 1f,
) {
    val safeAlpha = alpha.coerceIn(0f, 1f)
    val line = LookTheme.line?.takeIf { LookTheme.outline > 0.dp }
    val outlineWidthPx = if (line != null) LookTheme.outline.toPx() else ChromeOutlineWidth.toPx()
    if (safeAlpha <= 0f || size.width <= outlineWidthPx || size.height <= outlineWidthPx) return
    val half = outlineWidthPx / 2f
    val outlineStroke = if (line != null) Stroke(outlineWidthPx) else chromeOutlineStrokeFor(outlineWidthPx)
    val outlineTopLeft = Offset(topLeft.x + half, topLeft.y + half)
    val outlineSize = Size(size.width - outlineWidthPx, size.height - outlineWidthPx)
    val outlineCorner = CornerRadius(if (LookShapes.square) 0f else (cornerRadius - half).coerceAtLeast(0f))
    if (line != null) {
        drawRoundRect(
            color = line,
            topLeft = outlineTopLeft,
            size = outlineSize,
            cornerRadius = outlineCorner,
            style = outlineStroke,
            alpha = safeAlpha,
        )
        return
    }
    drawRoundRect(
        brush = ChromeOutlineBrush,
        topLeft = outlineTopLeft,
        size = outlineSize,
        cornerRadius = outlineCorner,
        style = outlineStroke,
        alpha = safeAlpha,
    )
    if (UiCustomTheme.dynamicDockColor && UiCustomTheme.detectedSongDockTint != null) {
        val rimColor = UiCustomTheme.detectedSongAccent ?: UiCustomTheme.animatedAccentColor
        val rimAlpha = (0.34f * UiCustomTheme.dockColorIntensity.coerceIn(0.20f, 0.85f) * safeAlpha).coerceIn(0f, 0.42f)
        drawRoundRect(
            color = rimColor.copy(alpha = rimAlpha),
            topLeft = outlineTopLeft,
            size = outlineSize,
            cornerRadius = outlineCorner,
            style = outlineStroke,
        )
    }
}
