// customize's animation and element blur settings, mirrored here by mainactivity so draw code and nav lambdas can read them

package com.mochyy.mochymusic.ui.utils

import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.MotionDurationScale
import androidx.navigation.NavBackStackEntry
import com.mochyy.mochymusic.ui.theme.FlickerEnter
import com.mochyy.mochymusic.ui.theme.FlickerExit
import com.mochyy.mochymusic.ui.theme.LookTheme

// the speeds the animation slider stops at, slowest to fastest
val AnimationSpeeds = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)

object AppMotion {
    /** false: nothing animates, every compose animation jumps straight to its end */
    var enabled by mutableStateOf(true)

    /** Active transition motion physics preset: HyperOS (Folme smooth) or ColorOS (Luminous elastic). */
    var motionStyle by mutableStateOf(com.mochyy.mochymusic.constants.TransitionMotionStyle.HYPEROS)

    /** Toggle 1: app-wide navigation, tabs, settings, library, search and dialogs transitions. */
    var appTransitionsEnabled by mutableStateOf(true)

    /** Toggle 2: Player <-> Lyrics and Queue 3D card transitions. */
    var playerLyricsTransitionsEnabled by mutableStateOf(true)

    /** how much faster than android's own animation speed things move, 1 is just android's */
    var speed by mutableFloatStateOf(1f)

    /** false: lyric lines, title morphs, menus and page wipes stay sharp, glass blur isn't touched */
    private var _elementBlur by mutableStateOf(true)
    var elementBlur: Boolean
        get() = _elementBlur && !LookTheme.noBlur
        set(value) { _elementBlur = value }

    private var systemScale by mutableFloatStateOf(1f)

    /** true when Android's ANIMATOR_DURATION_SCALE is turned off (0f). */
    val isSystemReducedMotion: Boolean
        get() = systemScale <= 0f

    /** true when either in-app animations are disabled or system ANIMATOR_DURATION_SCALE == 0f. */
    val isReducedMotion: Boolean
        get() = !enabled || systemScale <= 0f

    /** true when full app-wide spatial transitions should run. */
    val appTransitionsActive: Boolean
        get() = enabled && appTransitionsEnabled && !isSystemReducedMotion

    /** true when full Player <-> Lyrics / Queue spatial transitions should run. */
    val playerLyricsTransitionsActive: Boolean
        get() = enabled && playerLyricsTransitionsEnabled && !isSystemReducedMotion

    /** handed to the window's recomposer, so every animation in the app reads it each frame */
    val durationScale: MotionDurationScale = object : MotionDurationScale {
        override val scaleFactor: Float
            get() = when {
                !enabled -> 0f
                // When the system disables animations (ANIMATOR_DURATION_SCALE == 0f), keep a
                // 1f scale for our explicit 120ms reduced-motion crossfades in MochyMotionTokens
                // while skipping spatial bounces/slides everywhere else.
                systemScale <= 0f -> 1f
                else -> systemScale / speed.coerceAtLeast(0.1f)
            }
    }

    // keeps android's animator duration scale in step, the way compose's own scale did before we replaced it
    fun followSystemScale(context: Context): ContentObserver {
        val resolver = context.contentResolver
        fun read() = Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        systemScale = read()
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                systemScale = read()
            }
        }
        resolver.registerContentObserver(Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE), false, observer)
        return observer
    }
}

/** how a speed reads on screen: 1x, 1.25x, 0.5x */
fun animationSpeedLabel(speed: Float): String {
    val text = if (speed % 1f == 0f) speed.toInt().toString() else speed.toString().trimEnd('0')
    return "${text}x"
}

private fun reducedFadeIn(): EnterTransition =
    fadeIn(tween(MochyMotionTokens.ReducedMotionCrossfadeMillis, easing = FastOutSlowInEasing))

private fun reducedFadeOut(): ExitTransition =
    fadeOut(tween(MochyMotionTokens.ReducedMotionCrossfadeMillis, easing = FastOutSlowInEasing))

/** [transition], a look theme's flicker, a fast 120ms crossfade under system reduced motion, or none while app transitions are off */
fun AnimatedContentTransitionScope<NavBackStackEntry>.motionEnter(
    transition: AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition?,
): EnterTransition? = when {
    !AppMotion.enabled || !AppMotion.appTransitionsEnabled -> EnterTransition.None
    LookTheme.flickerMotion -> FlickerEnter
    AppMotion.isSystemReducedMotion -> reducedFadeIn()
    else -> transition()
}

/** [transition], a look theme's flicker, a fast 120ms crossfade under system reduced motion, or none while app transitions are off */
fun AnimatedContentTransitionScope<NavBackStackEntry>.motionExit(
    transition: AnimatedContentTransitionScope<NavBackStackEntry>.() -> ExitTransition?,
): ExitTransition? = when {
    !AppMotion.enabled || !AppMotion.appTransitionsEnabled -> ExitTransition.None
    LookTheme.flickerMotion -> FlickerExit
    AppMotion.isSystemReducedMotion -> reducedFadeOut()
    else -> transition()
}

/** The NavHost's own defaults, which can't be null: [transition], a look theme's flicker, 120ms crossfade on reduced motion, or none while app transitions are off */
fun AnimatedContentTransitionScope<NavBackStackEntry>.defaultMotionEnter(
    transition: AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition,
): EnterTransition = when {
    !AppMotion.enabled || !AppMotion.appTransitionsEnabled -> EnterTransition.None
    LookTheme.flickerMotion -> FlickerEnter
    AppMotion.isSystemReducedMotion -> reducedFadeIn()
    else -> transition()
}

/** The NavHost's own defaults, which can't be null: [transition], a look theme's flicker, 120ms crossfade on reduced motion, or none while app transitions are off */
fun AnimatedContentTransitionScope<NavBackStackEntry>.defaultMotionExit(
    transition: AnimatedContentTransitionScope<NavBackStackEntry>.() -> ExitTransition,
): ExitTransition = when {
    !AppMotion.enabled || !AppMotion.appTransitionsEnabled -> ExitTransition.None
    LookTheme.flickerMotion -> FlickerExit
    AppMotion.isSystemReducedMotion -> reducedFadeOut()
    else -> transition()
}
