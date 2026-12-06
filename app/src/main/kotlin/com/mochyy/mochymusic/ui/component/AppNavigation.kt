// AppNavigation.kt

package com.mochyy.mochymusic.ui.component

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalHapticFeedback
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.sin
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.sp
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import androidx.navigation.NavGraph.Companion.findStartDestination
import com.mochyy.mochymusic.ui.screens.Screens
import androidx.compose.runtime.getValue
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp as floatLerp
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.size
import com.mochyy.mochymusic.LocalGlassState
import com.mochyy.mochymusic.ui.utils.MochyMotionTokens

@Immutable
private data class NavItemState(
    val isSelected: Boolean,
    val iconRes: Int
)

/**
 * Navigates to a top-level tab exactly the way the navigation bar does.
 *
 * Anything that jumps to a tab from inside another tab MUST use this rather than a plain
 * `navigate(route)`, and the reason is subtle enough to be worth spelling out.
 *
 * A plain `navigate("settings")` from the profile menu pushes Settings on top of the *Home* tab's
 * stack, because that is where you were standing. Tapping Home in the bar then runs
 * `popUpTo(startDestination) { saveState = true }`, which sweeps that pushed Settings entry into
 * the state saved *for Home* — and `restoreState = true` on the very same call immediately puts it
 * back. The result is that tapping Home lands you on Settings, which is precisely the bug this
 * fixes, and it looks like the bar is ignoring you when in fact it is faithfully restoring a stack
 * that Settings should never have been part of.
 *
 * Going through here instead means a tab is always entered *as* a tab, so it never becomes a child
 * of whichever tab happened to be on screen when you left.
 */
fun NavController.navigateToTab(route: String) {
    navigate(route) {
        popUpTo(graph.findStartDestination().id) {
            saveState = true
        }
        launchSingleTop = true
        restoreState = true
    }
}

/**
 * a tap on a tab. another tab: switch to it, back on the page you left it on. the tab you're in:
 * from one of its pages, back to the tab's own page (as every tab bar does); already there, the
 * page scrolls to its top.
 */
fun NavController.onTabTapped(screen: Screens, isSelectedTab: Boolean, scrollToTop: () -> Unit) {
    if (!isSelectedTab) {
        navigateToTab(screen.route)
        return
    }
    if (currentDestination?.route == screen.route) {
        currentBackStackEntry?.savedStateHandle?.set("scrollToTop", true)
        scrollToTop()
        return
    }
    if (!popBackStack(screen.route, inclusive = false)) navigateToTab(screen.route)
}

@Stable
private fun isRouteSelected(currentRoute: String?, screenRoute: String, navigationItems: List<Screens>): Boolean {
    if (currentRoute == null) return false
    if (currentRoute == screenRoute) return true
    return navigationItems.any { it.route == screenRoute } &&
           currentRoute.startsWith("$screenRoute/")
}

private val RouteOwners: List<Pair<String, String>> = listOf(
    "search/" to "search_input",
    "genre/" to "search_input",
    "youtube_browse/" to "search_input",
    "browse/" to "search_input",
    "library/" to "library",
    "cipher_settings" to "settings",
    "playback_diagnostics" to "settings",
    "mochy_settings" to "settings",
    "general_settings" to "settings",
    "playback_settings" to "settings",
    "now_playing_settings" to "settings",
    "experimental_settings" to "settings",
    "developer_space" to "settings",
    "developer_playground" to "settings",
    "storage_settings" to "settings",
    "import_sync" to "settings",
    "import_providers" to "settings",
    "import_tunemymusic" to "settings",
    "import_progress" to "settings",
    "youtube_sync" to "settings",
    "account_import/" to "settings",
    "equalizer" to "settings",
)

private fun owningTabRoute(currentRoute: String?, navigationItems: List<Screens>): String? {
    if (currentRoute == null) return null
    navigationItems.firstOrNull { isRouteSelected(currentRoute, it.route, navigationItems) }
        ?.let { return it.route }
    RouteOwners.firstOrNull { (prefix, _) ->
        currentRoute == prefix || currentRoute.startsWith(prefix)
    }?.let { return it.second }

    // Catch-all so RouteOwners does not have to stay exhaustive: every settings sub-screen is
    // owned by the settings tab without anyone having to list it. Only a fallback now; the back
    // stack decides the tab whenever it has a tab page in it (see owningTab).
    if (currentRoute.endsWith("_settings") || currentRoute.startsWith("settings")) return "settings"
    return null
}

/**
 * the tab the page on screen belongs to: the nearest tab page under it in the back stack.
 *
 * the bar used to remember the last tab it could name from the current route alone, and keep it
 * for routes no tab claims (albums, playlists, artists). that went wrong two ways: switching back
 * to a tab restores the page you left it on, so coming back to the Library's album kept Home lit;
 * and the remembered value was dropped whenever the bar left the screen (the player's full view,
 * the recap), so it came back as Home. the back stack always knows: a tab is entered with
 * [navigateToTab], so every page sits above the tab page it was opened from.
 */
fun owningTab(backStack: List<NavBackStackEntry>, navigationItems: List<Screens>): String {
    val tabRoutes = navigationItems.mapTo(HashSet()) { it.route }
    backStack.asReversed().firstOrNull { it.destination.route in tabRoutes }
        ?.destination?.route
        ?.let { return it }
    // a stack without a tab page under it (a deep link): go by the route, else the first tab
    return owningTabRoute(backStack.lastOrNull()?.destination?.route, navigationItems)
        ?: navigationItems.firstOrNull()?.route.orEmpty()
}

/**
 * which tab each page belongs to, kept by entry so a page that has already left the stack (the
 * one a tab switch saved away) can still be placed. the tab slide reads this: an album open in
 * the Library slides like the Library, not like a page no tab owns.
 */
class TabOwnership(private val navigationItems: List<Screens>) {
    private val tabRoutes = navigationItems.map { it.route }
    private val owners = HashMap<String, String>()

    fun update(backStack: List<NavBackStackEntry>) {
        var owner: String? = null
        backStack.forEach { entry ->
            val route = entry.destination.route
            if (route != null && route in tabRoutes) owner = route
            owner?.let { owners[entry.id] = it }
        }
        // saved tab stacks keep their entries' ids, so only trim when it has clearly grown stale
        if (owners.size > 400) {
            val live = backStack.mapTo(HashSet()) { it.id }
            owners.keys.retainAll(live)
        }
    }

    /** the tab's position in the bar, or -1 when nothing places it */
    fun indexOf(entry: NavBackStackEntry, backStack: List<NavBackStackEntry>): Int {
        update(backStack)
        val owner = owners[entry.id] ?: entry.destination.route?.takeIf { it in tabRoutes }
            ?: owningTabRoute(entry.destination.route, navigationItems)
        return tabRoutes.indexOf(owner)
    }
}

/** The Apple Music iOS 26 floating split pill dock height, detached Search orb gap, and capsule shape. */
internal val NavBarHeight = 64.dp
internal val NavBarShape = RoundedCornerShape(50)
private val DockSearchGap = 10.dp

/** How bright an unlit tab's icon and label are (high readability on translucent iOS 26 dark glass). */
private const val UnlitIconAlpha = 0.72f

/** Reusable mutable rounded-rect clip shape so the left 3-tab dock morphs into the 58dp Home orb purely on GPU with 0 layout passes & 0 RenderEffect rebuilds. */
private class MutableDockClipShape : androidx.compose.ui.graphics.Shape {
    var widthPx: Float = 0f
    var topPx: Float = 0f
    var heightPx: Float = 0f
    var cornerPx: Float = 0f

    override fun createOutline(
        size: Size,
        layoutDirection: androidx.compose.ui.unit.LayoutDirection,
        density: androidx.compose.ui.unit.Density,
    ): androidx.compose.ui.graphics.Outline {
        val w = widthPx.coerceIn(1f, size.width.coerceAtLeast(1f))
        val h = heightPx.coerceIn(1f, size.height.coerceAtLeast(1f))
        val r = minOf(cornerPx, w / 2f, h / 2f)
        return androidx.compose.ui.graphics.Outline.Rounded(
            androidx.compose.ui.geometry.RoundRect(
                left = 0f,
                top = topPx,
                right = w,
                bottom = topPx + h,
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(r, r),
            )
        )
    }
}

@Composable
fun AppNavigationBar(
    navigationItems: List<Screens>,
    currentRoute: String?,
    /** from [owningTab]: the tab the page on screen belongs to */
    selectedTabRoute: String,
    onItemClick: (Screens, Boolean) -> Unit,
    modifier: Modifier = Modifier,
    pureBlack: Boolean = false,
    slimNav: Boolean = false,
    /** a second quick tap on Search: straight into typing */
    onSearchDoubleTap: (() -> Unit)? = null,
    /** "module/page" while one of a module's pages is on screen, so a look's bar can light its tab */
    currentPage: String? = null,
    /** opens a look's own tab page */
    onOpenRoute: (String) -> Unit = {},
    /** the player is over the app, so a look's moving bar can rest */
    obscured: () -> Boolean = { false },
    /** iOS 27 scroll morph progress: 0f = full 4-tab capsule, 1f = collapsed orbs */
    collapseProgress: () -> Float = { 0f },
    /** Swiping down directly on the expanded 4-tab dock collapses it into the 2 Liquid Glass orbs */
    onCollapseDock: () -> Unit = {},
    /** Swiping up/inward on the collapsed orbs expands the 4-tab dock back open */
    onExpandDock: () -> Unit = {},
    /** When true, scrolling down shows [Home Orb] [Music Pill] [Search Orb]; when false, [Dock Orb] [Music Pill] */
    showCollapsedSearch: Boolean = true,
    /** Tapping the collapsed right Search orb jumps directly into Search */
    onSearchOrbClick: () -> Unit = {},
) {
    // a look with a nav bar of its own draws it in this one's place
    val moduleBar = com.mochyy.mochymusic.modules.skin.ActiveSkin.bar
    if (moduleBar != null) {
        ModuleNavBar(
            active = moduleBar,
            navigationItems = navigationItems,
            selectedTabRoute = selectedTabRoute,
            currentPage = currentPage,
            onItemClick = onItemClick,
            onOpenRoute = onOpenRoute,
            onSearchDoubleTap = onSearchDoubleTap,
            pureBlack = pureBlack,
            obscured = obscured,
            modifier = modifier,
        )
        return
    }
    val glassState = LocalGlassState.current ?: remember { GlassState() }
    val accentWash = rememberChromeAccentWash()
    // Unified iOS 27 Liquid Glass 4-Tab Capsule when expanded ([Home · Library · Settings · Search]),
    // morphing smoothly on scroll into two spherical Liquid Glass orbs:
    // [Active Tab Red Orb] [Mini-Player Pill] [Search Orb] with true 360° lens refraction & jelly press.
    val hasSearchTab = remember(navigationItems) { navigationItems.any { it == Screens.Search } }
    val capsuleItems = navigationItems
    val selectedIndex = capsuleItems.indexOfFirst { it.route == selectedTabRoute }
    val tabCount = capsuleItems.size
    val pill = rememberNavPill(selectedIndex)
    // a look's glass can draw its own edge, and then mochy leaves its hairline or shadow out
    val moduleGlass = rememberChromeModuleGlass()
    // Left collapsed orb always reflects the currently active tab in vivid Apple Music red
    // (or Home if currently sitting on Search so the two orbs never duplicate the magnifying glass).
    val leftOrbScreen = capsuleItems.getOrNull(selectedIndex.coerceAtLeast(0))
        ?.takeUnless { showCollapsedSearch && it == Screens.Search }
        ?: Screens.Home
    val orbIconPainter = coil3.compose.rememberAsyncImagePainter(model = leftOrbScreen.iconIdActive)
    val searchOrbPainter = coil3.compose.rememberAsyncImagePainter(model = Screens.Search.iconIdActive)
    val tabsInteractive by remember(collapseProgress) {
        androidx.compose.runtime.derivedStateOf { collapseProgress() < 0.35f }
    }
    val orbClickable by remember(collapseProgress) {
        androidx.compose.runtime.derivedStateOf { collapseProgress() >= 0.45f }
    }
    val searchOrbInteractive by remember(collapseProgress, showCollapsedSearch) {
        androidx.compose.runtime.derivedStateOf { showCollapsedSearch && collapseProgress() >= 0.45f }
    }
    // Skip composing/drawing hidden FrostedChromeGlass AGSL passes at rest and avoid spring-settle flashing near 0f/1f
    val showExpandedCapsule by remember(collapseProgress) {
        androidx.compose.runtime.derivedStateOf { collapseProgress() < 0.90f }
    }
    val showCollapsedOrbs by remember(collapseProgress) {
        androidx.compose.runtime.derivedStateOf { collapseProgress() > 0.20f }
    }
    // Draw the concave liquid meniscus bridge ONLY in the open gap mid-split/merge (zero GPU cost at rest)
    val showLiquidBridge by remember(collapseProgress, hasSearchTab, showCollapsedSearch) {
        androidx.compose.runtime.derivedStateOf {
            hasSearchTab && showCollapsedSearch && collapseProgress().let { it > 0.20f && it < 0.85f }
        }
    }

    val density = LocalDensity.current
    val customDockCorner = UiCustomTheme.dockCornerDp.dp
    // Two pre-allocated mutable clip shapes alternated on morph frames so GPU outline updates with 0 allocations and 0 layout passes
    val dockShapeA = remember { MutableDockClipShape() }
    val dockShapeB = remember { MutableDockClipShape() }
    val dockShapeToggle = remember { booleanArrayOf(false) }

    val searchInteractionSource = remember { MutableInteractionSource() }
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    val isOnSearch = selectedTabRoute == Screens.Search.route
    val searchLit = animateFloatAsState(
        targetValue = if (isOnSearch) 1f else 0f,
        animationSpec = MochyMotionTokens.floatSpec(MochyMotionTokens.DockTabPopSpring),
        label = "search_orb_lit",
    )

    Box(modifier = modifier.fillMaxWidth()) {
        // Concave Liquid Glass metaball meniscus bridge connecting the shrinking Full Dock capsule
        // and the detaching/merging Search droplet mid-morph (pure Canvas with reused Path, 0 allocs/frame).
        if (showLiquidBridge) {
            LiquidDropletMeniscusBridge(
                collapseProgress = collapseProgress,
                pureBlack = pureBlack,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Horizontal))
                    .padding(start = 22.dp, end = 22.dp, top = 8.dp)
                    .height(NavBarHeight),
            )
        }

        // Unified 4-Tab Crystal Liquid Glass Capsule wrapped in an unclipped foreground lens stage:
        // at rest renderEffect is null (zero GPU cost), while holding (>= 95ms) or scrubbing lifts
        // an authentic Apple iOS 26 magnifying Liquid Glass droplet overflowing above & below the dock.
        if (showExpandedCapsule) {
            val stageHInset = 14.dp
            val stageVInset = 11.dp
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Horizontal))
                    .padding(start = 22.dp - stageHInset, end = 22.dp - stageHInset)
                    .offset(y = 8.dp - stageVInset)
                    .height(NavBarHeight + stageVInset * 2)
                    .navPillLensOverlay(
                        pill = pill,
                        tabCount = tabCount,
                        horizontalStageInset = stageHInset,
                        verticalStageInset = stageVInset,
                        rowPadding = NavRowPadding,
                        enabled = {
                            moduleGlass != null &&
                                UiCustomTheme.chromeGlassStyle == com.mochyy.mochymusic.constants.ChromeGlassStyle.LIQUID_GLASS &&
                                collapseProgress() < 0.25f
                        },
                    )
            ) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(horizontal = stageHInset)
                    .fillMaxWidth()
                    .height(NavBarHeight)
                    .press3D(maxTilt = 2.0f, pressedScale = 0.99f, enabled = tabsInteractive)
                .graphicsLayer {
                    val raw = collapseProgress()
                    val c = raw.coerceIn(0f, 1f)
                    val wT = dockWidthCollapseT(c)
                    val fullW = size.width
                    val fullH = size.height
                    val orbPx = DockOrbSize.toPx()
                    val targetW = floatLerp(fullW, orbPx, wT).coerceIn(orbPx, fullW.coerceAtLeast(orbPx))
                    // Subtle surface-tension waist pinch as liquid pulls inward into the exact 58dp left droplet
                    val pinch = sin(wT * PI).toFloat()
                    val targetH = (floatLerp(fullH, orbPx, wT) * (1f - 0.055f * pinch)).coerceIn(orbPx * 0.92f, fullH.coerceAtLeast(orbPx))
                    val topPx = (fullH - targetH) / 2f
                    val cornerPx = minOf(targetH / 2f, customDockCorner.toPx())

                    val nextShape = if (dockShapeToggle[0]) dockShapeA else dockShapeB
                    dockShapeToggle[0] = !dockShapeToggle[0]
                    nextShape.widthPx = targetW
                    nextShape.topPx = topPx
                    nextShape.heightPx = targetH
                    nextShape.cornerPx = cornerPx
                    shape = nextShape
                    clip = true

                    // Hand off seamlessly ONLY once the capsule has narrowed to the exact 58dp Left Orb footprint
                    alpha = 1f - smoothDockPhase(c, 0.72f, 0.86f)

                    shadowElevation = if (moduleGlass?.shadow == false) 0f else 18.dp.toPx() * (1f - c)
                    ambientShadowColor = Color.Black.copy(alpha = 0.48f)
                    spotShadowColor = Color.Black.copy(alpha = 0.56f)
                }
                .drawWithContent {
                    drawContent()
                    if (moduleGlass?.outline != false) {
                        val c = collapseProgress().coerceIn(0f, 1f)
                        val wT = dockWidthCollapseT(c)
                        val orbPx = DockOrbSize.toPx()
                        val pinch = sin(wT * PI).toFloat()
                        val w = floatLerp(size.width, orbPx, wT).coerceIn(orbPx, size.width.coerceAtLeast(orbPx))
                        val h = (floatLerp(size.height, orbPx, wT) * (1f - 0.055f * pinch)).coerceIn(orbPx * 0.92f, size.height.coerceAtLeast(orbPx))
                        val top = (size.height - h) / 2f
                        val outlineR = minOf(h / 2f, customDockCorner.toPx())
                        drawChromeOutline(Offset(0f, top), Size(w, h), cornerRadius = outlineR)
                    }
                }
        ) {
            // Real optical AGSL magnifying lens droplet tracks the active / dragged tab inside the shader
            FrostedChromeGlass(
                state = glassState,
                pureBlack = pureBlack,
                accentWash = accentWash,
                modifier = Modifier.fillMaxSize(),
                pill = { barSize ->
                    val c = collapseProgress().coerceIn(0f, 1f)
                    val pillVis = 1f - dockTabFadeCollapseT(c)
                    if (pillVis > 0.01f) {
                        pill.forGlass(barSize, with(density) { NavRowPadding.toPx() }, tabCount, density)?.let { p ->
                            ChromePill(p.rect, p.shown * pillVis, p.lift)
                        }
                    } else null
                },
            )

            // Expanded 4-tab row: inactive tabs & labels fade/scale cleanly in 0..0.45 while the active icon glides into the Mini Dock orb
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = NavRowPadding)
                    .navHighlight(pill, tabCount) { collapseProgress() < 0.42f && moduleGlass?.drawsPill != true }
                    .navPillDrag(
                        pill = pill,
                        tabCount = tabCount,
                        selectedIndex = selectedIndex,
                        enabled = { collapseProgress() < 0.35f },
                        onSwipeDown = onCollapseDock,
                    ) { index ->
                        if (collapseProgress() < 0.35f) {
                            capsuleItems.getOrNull(index)?.let { onItemClick(it, index == selectedIndex) }
                        }
                    },
                verticalAlignment = Alignment.CenterVertically
            ) {
                capsuleItems.forEachIndexed { index, screen ->
                    NavTab(
                        screen = screen,
                        isSelected = screen.route == selectedTabRoute,
                        enabled = tabsInteractive,
                        onItemClick = { s, selected ->
                            if (collapseProgress() < 0.35f) onItemClick(s, selected)
                        },
                        onDoubleTap = onSearchDoubleTap.takeIf { screen == Screens.Search },
                        showLabel = !slimNav,
                        pill = pill,
                        tabIndex = index,
                        collapseProgress = collapseProgress,
                        isMiniOrbHero = screen == leftOrbScreen,
                    )
                }
            }
            }
            }
        }

        // Sibling overlay container for the 2 collapsed spherical Liquid Glass orbs at exact capsule coordinates.
        // Only composed once the dock begins collapsing so startup doesn't run 2 extra invisible AGSL glass shaders.
        if (showCollapsedOrbs) {
        Box(
            modifier = Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Horizontal))
                .padding(start = 22.dp, end = 22.dp, top = 8.dp)
                .height(NavBarHeight)
        ) {

        // Collapsed Left Spherical Liquid Glass Active Orb (58dp): dedicated circular FrostedChromeGlass
        // for true 360° spherical marble refraction + iOS 27 jelly droplet press stretch (unclipped sibling!)
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .align(Alignment.CenterStart)
                .size(DockOrbSize)
                .graphicsLayer {
                    val raw = collapseProgress()
                    val c = raw.coerceIn(0f, 1f)
                    // Crossfade in strictly as the narrowed 58dp capsule hands off (zero double glass / double icon)
                    val vis = smoothDockPhase(c, 0.70f, 0.84f)
                    val bounce = (raw - 1f).coerceIn(-0.08f, 0.10f)
                    val settlePhase = smoothDockPhase(c, 0.72f, 1.0f)
                    val capillary = sin(settlePhase * PI * 1.5).toFloat() * (1f - settlePhase)
                    alpha = vis
                    val base = floatLerp(0.96f, 1f, vis)
                    scaleX = (base - 0.05f * capillary + 0.28f * bounce).coerceIn(0.92f, 1.08f)
                    scaleY = (base + 0.06f * capillary - 0.24f * bounce).coerceIn(0.92f, 1.09f)
                }
                .liquidOrbRubberStretch(
                    enabled = orbClickable,
                    absorbTap = true,
                    onTap = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onExpandDock()
                    },
                )
                .then(if (moduleGlass?.shadow == false) Modifier else Modifier.dropShadow(NavBarShape, ChromeShadow))
                .clip(NavBarShape)
                .drawWithContent {
                    drawContent()
                    if (moduleGlass?.outline != false) {
                        drawChromeOutline(Offset.Zero, size, cornerRadius = size.height / 2f)
                    }
                },
        ) {
            FrostedChromeGlass(
                state = glassState,
                pureBlack = pureBlack,
                accentWash = accentWash,
                modifier = Modifier.fillMaxSize(),
                pill = null,
            )
            Icon(
                painter = orbIconPainter,
                contentDescription = stringResource(leftOrbScreen.titleId),
                tint = AppleMusicAccent,
                modifier = Modifier.size(23.dp),
            )
        }

        // Collapsed Right Spherical Liquid Glass Search Orb (58dp): emerges smoothly from the right end
        // of the 4-tab bar when collapsed, with true 360° spherical refraction + extreme iOS 27 jelly stretch.
        if (hasSearchTab && showCollapsedSearch) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .size(DockOrbSize)
                    .graphicsLayer {
                        val raw = collapseProgress()
                        val c = raw.coerceIn(0f, 1f)
                        // Emerge strictly as the Full Dock's right edge pulls clear of the Search orb (zero overlap!)
                        val vis = smoothDockPhase(c, 0.24f, 0.50f)
                        val bounce = (raw - 1f).coerceIn(-0.08f, 0.10f)
                        alpha = vis
                        val litPop = 1f + 0.03f * searchLit.value
                        val base = floatLerp(0.90f, 1f, vis) * litPop
                        // Smooth liquid teardrop stretch while separating, followed by gentle capillary recoil
                        val teardrop = sin(smoothDockPhase(c, 0.24f, 0.66f) * PI).toFloat()
                        val snapPhase = smoothDockPhase(c, 0.64f, 1.0f)
                        val capillary = sin(snapPhase * PI * 1.5).toFloat() * (1f - snapPhase)
                        scaleX = (base + 0.16f * teardrop - 0.06f * capillary + 0.26f * bounce).coerceIn(0.86f, 1.18f)
                        scaleY = (base - 0.10f * teardrop + 0.07f * capillary - 0.22f * bounce).coerceIn(0.86f, 1.12f)
                        transformOrigin = TransformOrigin(1f, 0.5f)
                        val pullBack = sin(smoothDockPhase(c, 0.24f, 0.66f) * PI).toFloat()
                        translationX = -8.dp.toPx() * pullBack * (1f - snapPhase)
                    }
                    .liquidOrbRubberStretch(
                        enabled = searchOrbInteractive,
                        absorbTap = false,
                    )
                    .then(if (moduleGlass?.shadow == false) Modifier else Modifier.dropShadow(NavBarShape, ChromeShadow))
                    .clip(NavBarShape)
                    .drawWithContent {
                        drawContent()
                        val litV = searchLit.value.coerceIn(0f, 1f)
                        if (litV > 0.01f) {
                            val inset = 4.dp.toPx()
                            val r = (size.minDimension / 2f - inset).coerceAtLeast(1f)
                            drawCircle(
                                color = Color.White.copy(alpha = 0.14f * litV),
                                radius = r,
                                center = center,
                            )
                        }
                        if (moduleGlass?.outline != false) {
                            drawChromeOutline(Offset.Zero, size, cornerRadius = size.height / 2f)
                        }
                    }
                    .then(
                        if (searchOrbInteractive) {
                            Modifier.clickable(
                                interactionSource = searchInteractionSource,
                                indication = RemoteFocus,
                                onClick = {
                                    haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                                    onSearchOrbClick()
                                },
                            )
                        } else Modifier
                    ),
            ) {
                FrostedChromeGlass(
                    state = glassState,
                    pureBlack = pureBlack,
                    accentWash = accentWash,
                    modifier = Modifier.fillMaxSize(),
                    pill = null,
                )
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.graphicsLayer {
                        val c = collapseProgress().coerceIn(0f, 1f)
                        val t = ((c - 0.18f) / 0.60f).coerceIn(0f, 1f)
                        val vis = t * t * (3f - 2f * t)
                        rotationZ = (1f - vis) * -18f
                    },
                ) {
                    Icon(
                        painter = searchOrbPainter,
                        contentDescription = "Tìm kiếm",
                        tint = Color.White,
                        modifier = Modifier
                            .size(23.dp)
                            .graphicsLayer {
                                val t = searchLit.value.coerceIn(0f, 1f)
                                alpha = (0.90f * (1f - t)).coerceIn(0f, 1f)
                                compositingStrategy = CompositingStrategy.ModulateAlpha
                            },
                    )
                    Icon(
                        painter = searchOrbPainter,
                        contentDescription = null,
                        tint = AppleMusicAccent,
                        modifier = Modifier
                            .size(23.dp)
                            .graphicsLayer {
                                val t = searchLit.value.coerceIn(0f, 1f)
                                alpha = t
                                val s = 1f + 0.08f * t
                                scaleX = s
                                scaleY = s
                                compositingStrategy = CompositingStrategy.ModulateAlpha
                            },
                    )
                }
            }
        }
        }
        }
    }
}

/**
 * A tab's tap, or with [onDoubleTap] a second tap close behind the first: the first still goes to
 * the tab at once, the second does [onDoubleTap] instead. [lastTap] holds the time of the one before.
 */
internal fun tabTapped(lastTap: LongArray, doubleTapTimeoutMillis: Long, onDoubleTap: (() -> Unit)?, onTap: () -> Unit) {
    val now = android.os.SystemClock.uptimeMillis()
    if (onDoubleTap != null && now - lastTap[0] < doubleTapTimeoutMillis) {
        lastTap[0] = 0L
        onDoubleTap()
    } else {
        lastTap[0] = now
        onTap()
    }
}

/**
 * One tab of the Apple Music Liquid Glass floating dock. Its icon swaps to the filled one,
 * scales up softly, and glows in Apple Music crimson-pink alongside its label when active.
 */
@Composable
internal fun RowScope.NavTab(
    screen: Screens,
    isSelected: Boolean,
    onItemClick: (Screens, Boolean) -> Unit,
    onDoubleTap: (() -> Unit)?,
    showLabel: Boolean = true,
    pill: NavPillState? = null,
    tabIndex: Int = -1,
    enabled: Boolean = true,
    collapseProgress: () -> Float = { 0f },
    isMiniOrbHero: Boolean = false,
) {
    val viewConfiguration = LocalViewConfiguration.current
    val interactionSource = remember { MutableInteractionSource() }
    val lastTap = remember { longArrayOf(0L) }
    val lit = animateFloatAsState(
        targetValue = if (isSelected) 1f else 0f,
        animationSpec = MochyMotionTokens.floatSpec(MochyMotionTokens.DockTabPopSpring),
        label = "nav_tab_lit"
    )

    // Both icons stay loaded, so lighting a tab never shows an empty frame while its filled icon loads.
    val unlitIcon = coil3.compose.rememberAsyncImagePainter(model = screen.iconIdInactive)
    val litIcon = coil3.compose.rememberAsyncImagePainter(model = screen.iconIdActive)
    val iconSize = if (showLabel) {
        if (screen == Screens.Home || screen == Screens.Search) 20.dp else 21.dp
    } else {
        if (screen == Screens.Home || screen == Screens.Search) 22.dp else 24.dp
    }
    val labelText = when (screen) {
        Screens.Home -> "Trang chủ"
        Screens.Search -> "Tìm kiếm"
        Screens.Library -> "Thư viện"
        Screens.Settings -> "Cài đặt"
    }

    // Live combined highlight: when the glass droplet is lifted, smoothly hand highlight to the focused tab so two tabs never glow red at once.
    // Read exclusively in graphicsLayer/draw scopes so dragging across dock buttons causes ZERO recompositions.
    val combinedLit = remember(pill, tabIndex, lit) {
        {
            val lens = if (pill != null && tabIndex >= 0) pill.focusOf(tabIndex) else 0f
            val liftWeight = if (pill != null) 1f - pill.lift.value.coerceIn(0f, 1f) else 1f
            maxOf(lit.value * liftWeight, lens)
        }
    }

    Box(
        modifier = Modifier
            .weight(1f)
            .fillMaxHeight()
            .graphicsLayer {
                val c = collapseProgress().coerceIn(0f, 1f)
                if (c <= 0.001f) return@graphicsLayer
                if (isMiniOrbHero && tabIndex >= 0) {
                    // Glide the active hero icon smoothly from its tab slot directly to the 58dp Mini Dock orb center
                    val wT = dockWidthCollapseT(c)
                    val orbCenterInRow = DockOrbSize.toPx() * 0.5f - NavRowPadding.toPx()
                    val slotCenterInRow = (tabIndex + 0.5f) * size.width
                    translationX = (orbCenterInRow - slotCenterInRow) * wT
                } else {
                    // Inactive tabs fade out and shrink cleanly (1f -> 0.8f) during 0f..0.45f before capsule narrows
                    val fadeT = dockTabFadeCollapseT(c)
                    alpha = 1f - fadeT
                    val s = floatLerp(1f, 0.80f, fadeT)
                    scaleX = s
                    scaleY = s
                }
            }
            .pressBounce(interactionSource, pressedScale = MochyMotionTokens.TactilePressedScale)
            .then(
                if (enabled) {
                    Modifier.clickable(
                        interactionSource = interactionSource,
                        indication = RemoteFocus,
                        onClick = {
                            tabTapped(lastTap, viewConfiguration.doubleTapTimeoutMillis, onDoubleTap) {
                                onItemClick(screen, isSelected)
                            }
                        }
                    )
                } else Modifier
            ),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier
                .padding(horizontal = 4.dp)
                .graphicsLayer {
                    val t = lit.value.coerceIn(0f, 1.05f)
                    val c = collapseProgress().coerceIn(0f, 1f)
                    val fadeT = if (isMiniOrbHero) dockTabFadeCollapseT(c) else 0f
                    // Active icon centers vertically as its label fades and scales subtly toward the 23dp orb icon
                    val heroGrow = if (isMiniOrbHero) floatLerp(1f, 1.12f, dockWidthCollapseT(c)) else 1f
                    val s = (1f + 0.03f * t) * heroGrow
                    scaleX = s
                    scaleY = s
                    val centerShiftY = if (isMiniOrbHero && showLabel) 6.dp.toPx() * fadeT else 0f
                    translationY = -0.6.dp.toPx() * t + centerShiftY
                }
        ) {
            if (screen == Screens.Library) {
                LibraryDownloadIcon { TabIcons(screen, unlitIcon, litIcon, iconSize, combinedLit) }
            } else {
                TabIcons(screen, unlitIcon, litIcon, iconSize, combinedLit)
            }
            if (showLabel) {
                Spacer(modifier = Modifier.height(2.dp))
                TabLabel(
                    text = labelText,
                    isSelected = isSelected,
                    lit = combinedLit,
                    collapseProgress = collapseProgress,
                )
            }
        }
    }
}

/** Draw-phase label crossfade & first-half collapse fade/scale (0f..0.45f) with zero recompositions. */
@Composable
private fun TabLabel(
    text: String,
    isSelected: Boolean,
    lit: () -> Float,
    collapseProgress: () -> Float = { 0f },
) {
    val weight = if (isSelected) FontWeight.Bold else FontWeight.Medium
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.graphicsLayer {
            val c = collapseProgress().coerceIn(0f, 1f)
            if (c <= 0.001f) return@graphicsLayer
            val fadeT = dockTabFadeCollapseT(c)
            alpha = 1f - fadeT
            val s = floatLerp(1f, 0.80f, fadeT)
            scaleX = s
            scaleY = s
        },
    ) {
        Text(
            text = text,
            fontSize = 10.sp,
            lineHeight = 11.sp,
            fontWeight = weight,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.graphicsLayer {
                alpha = UnlitIconAlpha * (1f - lit().coerceIn(0f, 1f))
                compositingStrategy = CompositingStrategy.ModulateAlpha
            },
        )
        Text(
            text = text,
            fontSize = 10.sp,
            lineHeight = 11.sp,
            fontWeight = FontWeight.Bold,
            color = AppleMusicAccent,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.graphicsLayer {
                alpha = lit().coerceIn(0f, 1f)
                compositingStrategy = CompositingStrategy.ModulateAlpha
            },
        )
    }
}

/** a tab's two icons, the filled Apple Music crimson-pink one fading in over the outline as the tab lights up */
@Composable
private fun TabIcons(
    screen: Screens,
    unlitIcon: androidx.compose.ui.graphics.painter.Painter,
    litIcon: androidx.compose.ui.graphics.painter.Painter,
    iconSize: androidx.compose.ui.unit.Dp,
    lit: () -> Float,
) {
    Box(contentAlignment = Alignment.Center) {
        Icon(
            painter = unlitIcon,
            contentDescription = stringResource(screen.titleId),
            tint = Color.White,
            modifier = Modifier
                .size(iconSize)
                .graphicsLayer {
                    alpha = UnlitIconAlpha * (1f - lit().coerceIn(0f, 1f))
                    compositingStrategy = CompositingStrategy.ModulateAlpha
                }
        )
        Icon(
            painter = litIcon,
            contentDescription = null,
            tint = AppleMusicAccent,
            modifier = Modifier
                .size(iconSize)
                .graphicsLayer {
                    alpha = lit().coerceIn(0f, 1f)
                    compositingStrategy = CompositingStrategy.ModulateAlpha
                }
        )
    }
}

/**
 * iOS 26/27 Liquid Glass rubber-band stretch & elastic spring rebound for the collapsed
 * Home and Search circular orbs.
 *
 * - Pure GPU [graphicsLayer] transforms (translation, area-preserving squash/stretch, subtle 3D tilt):
 *   zero recompositions per drag frame and zero extra RenderEffect passes.
 * - Plain tap applies a subtle 4% press-in (never zooms/enlarges on tap).
 * - Swiping/pulling stretches the glass droplet with logarithmic rubber-band resistance, ticks
 *   haptically past 55% pull, and springs elastically back to rest on release.
 * - When [absorbTap] is true (collapsed Left Home orb), all touches are consumed so taps never leak
 *   through to lists or BottomSheet behind the orb. When false (collapsed Right Search orb), clean
 *   taps still pass to [clickable] while deliberate drags cancel the click and stretch the orb.
 * - Attaches no [pointerInput] node when [enabled] is false so hidden orbs never intercept the 4-tab bar.
 */
@Composable
private fun Modifier.liquidOrbRubberStretch(
    enabled: Boolean,
    absorbTap: Boolean,
    onTap: (() -> Unit)? = null,
): Modifier {
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val currentOnTap by androidx.compose.runtime.rememberUpdatedState(onTap)
    val offsetX = remember { Animatable(0f) }
    val offsetY = remember { Animatable(0f) }
    val press = remember { Animatable(0f) }

    val interactionModifier = if (enabled) {
        Modifier.pointerInput(absorbTap) {
            val baseMaxPullXPx = 12.dp.toPx()
            val baseMaxPullYPx = 10.dp.toPx()
            val resistPx = 42.dp.toPx()
            val dragSlop = viewConfiguration.touchSlop * 0.65f
            val pass = if (absorbTap) PointerEventPass.Main else PointerEventPass.Initial

            fun rubber(delta: Float, maxPull: Float): Float {
                val mag = abs(delta)
                return sign(delta) * maxPull * (1f - 1f / (1f + mag / resistPx))
            }

            var animX: Job? = null
            var animY: Job? = null
            var animPress: Job? = null

            fun cancelAnims() {
                animX?.cancel()
                animY?.cancel()
                animPress?.cancel()
            }

            fun releaseSpring() {
                cancelAnims()
                val bounce = UiCustomTheme.dockOrbBounce.coerceIn(0f, 1.60f)
                // Default bounce=1.0 -> dampingRatio=0.56f; 0.0 -> 0.92f (smooth); 1.6 -> 0.36f (extra bouncy)
                val damping = (0.92f - 0.36f * bounce).coerceIn(0.36f, 0.96f)
                val rebound = MochyMotionTokens.floatSpec(spring(dampingRatio = damping, stiffness = 420f))
                val pressOut = MochyMotionTokens.floatSpec(spring(dampingRatio = 0.76f, stiffness = 480f))
                animX = scope.launch { offsetX.animateTo(0f, rebound) }
                animY = scope.launch { offsetY.animateTo(0f, rebound) }
                animPress = scope.launch { press.animateTo(0f, pressOut) }
            }

            try {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = pass)
                    if (absorbTap) down.consume()
                    val stretchOn = UiCustomTheme.dockOrbStretchEnabled
                    val strength = UiCustomTheme.dockOrbStretchStrength.coerceIn(0.40f, 1.80f)
                    val maxPullXPx = baseMaxPullXPx * strength
                    val maxPullYPx = baseMaxPullYPx * strength

                    cancelAnims()
                    if (stretchOn) {
                        animPress = scope.launch {
                            press.animateTo(
                                1f,
                                MochyMotionTokens.floatSpec(spring(dampingRatio = 0.85f, stiffness = 520f)),
                            )
                        }
                    }

                    var totalDx = 0f
                    var totalDy = 0f
                    var dragged = false
                    var ticked = false
                    var releasedCleanly = false

                    try {
                        while (true) {
                            val event = awaitPointerEvent(pass)
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                if (absorbTap || dragged) change.consume()
                                releasedCleanly = true
                                break
                            }
                            if (!stretchOn) {
                                if (absorbTap) change.consume()
                                continue
                            }
                            val d = change.positionChange()
                            totalDx += d.x
                            totalDy += d.y
                            if (!dragged && hypot(totalDx.toDouble(), totalDy.toDouble()).toFloat() > dragSlop) {
                                dragged = true
                            }
                            if (absorbTap || dragged) {
                                change.consume()
                            }
                            if (dragged) {
                                val rx = rubber(totalDx, maxPullXPx)
                                val ry = rubber(totalDy, maxPullYPx)
                                scope.launch(start = CoroutineStart.UNDISPATCHED) {
                                    offsetX.snapTo(rx)
                                    offsetY.snapTo(ry)
                                }
                                val stretchFrac = maxOf(
                                    abs(rx) / maxPullXPx.coerceAtLeast(1f),
                                    abs(ry) / maxPullYPx.coerceAtLeast(1f),
                                )
                                if (!ticked && stretchFrac >= 0.55f) {
                                    ticked = true
                                    haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                                }
                            }
                        }
                    } finally {
                        releaseSpring()
                    }
                    if (releasedCleanly && !dragged) {
                        currentOnTap?.invoke()
                    }
                }
            } finally {
                releaseSpring()
            }
        }
    } else {
        Modifier
    }

    return this
        .then(interactionModifier)
        .graphicsLayer {
            val ox = offsetX.value
            val oy = offsetY.value
            val p = press.value.coerceIn(0f, 1f)
            if (abs(ox) < 0.05f && abs(oy) < 0.05f && p < 0.005f) return@graphicsLayer

            val strength = UiCustomTheme.dockOrbStretchStrength.coerceIn(0.40f, 1.80f)
            val maxPullXPx = (12.dp.toPx() * strength).coerceAtLeast(1f)
            val maxPullYPx = (10.dp.toPx() * strength).coerceAtLeast(1f)
            val pullX = (abs(ox) / maxPullXPx).coerceIn(0f, 1.3f)
            val pullY = (abs(oy) / maxPullYPx).coerceIn(0f, 1.3f)

            // Plain tap: gentle 4% press-in (never zooms); drag: area-preserving liquid droplet squash & stretch
            val stretchScale = strength.coerceIn(0.50f, 1.55f)
            val pressCompress = 1f - 0.04f * p * (1f - maxOf(pullX, pullY).coerceIn(0f, 1f))
            val sx = (pressCompress + 0.14f * stretchScale * pullX - 0.075f * stretchScale * pullY).coerceIn(0.82f, 1.24f)
            val sy = (pressCompress + 0.14f * stretchScale * pullY - 0.075f * stretchScale * pullX).coerceIn(0.82f, 1.24f)

            translationX = ox
            translationY = oy
            scaleX = sx
            scaleY = sy
            val maxTilt = (7f * strength).coerceIn(3f, 11f)
            rotationY = (ox / maxPullXPx) * maxTilt
            rotationX = -(oy / maxPullYPx) * maxTilt
            cameraDistance = 12f * density
        }
}

/**
 * Draws the concave Liquid Glass metaball meniscus bridge connecting the shrinking 4-tab capsule
 * and the detaching/merging Search droplet mid-morph. Reuses pre-allocated [Path] instances and
 * runs purely in Draw phase for zero recompositions and zero per-frame allocations at 60/120fps.
 */
@Composable
private fun LiquidDropletMeniscusBridge(
    collapseProgress: () -> Float,
    pureBlack: Boolean,
    modifier: Modifier = Modifier,
) {
    val fillPath = remember { Path() }
    val topEdgePath = remember { Path() }
    val bottomEdgePath = remember { Path() }

    Canvas(modifier = modifier) {
        val c = collapseProgress().coerceIn(0f, 1f)
        val fullW = size.width
        val fullH = size.height
        if (fullW <= 1f || fullH <= 1f) return@Canvas

        val orbPx = DockOrbSize.toPx()
        val orbR = orbPx * 0.5f
        val cy = fullH * 0.5f

        val wT = dockWidthCollapseT(c)
        val targetW = floatLerp(fullW, orbPx, wT).coerceIn(orbPx, fullW.coerceAtLeast(orbPx))
        val pinch = sin(wT * PI).toFloat()
        val targetH = (floatLerp(fullH, orbPx, wT) * (1f - 0.055f * pinch)).coerceIn(orbPx * 0.92f, fullH.coerceAtLeast(orbPx))
        val rL = targetH * 0.5f

        val visR = smoothDockPhase(c, 0.24f, 0.50f)
        if (visR <= 0.02f) return@Canvas
        val snapPhase = smoothDockPhase(c, 0.64f, 1.0f)
        val pullBack = sin(smoothDockPhase(c, 0.24f, 0.66f) * PI).toFloat()
        val shiftRx = -8.dp.toPx() * pullBack * (1f - snapPhase)
        val cRx = fullW - orbR + shiftRx
        val rightLeft = cRx - orbR

        val gap = rightLeft - targetW
        // Draw ONLY in the open gap once the two glass edges actually begin separating (zero seam bleed-through!)
        if (gap < -4.dp.toPx()) return@Canvas
        val maxSpan = 118.dp.toPx()
        val normDist = ((gap + 4.dp.toPx()) / (maxSpan + 4.dp.toPx())).coerceIn(0f, 1f)
        if (normDist >= 0.99f) return@Canvas

        val fadeIn = smoothDockPhase(normDist, 0f, 0.14f)
        val snapFade = 1f - smoothDockPhase(normDist, 0.76f, 1f)
        val bridgeAlpha = (fadeIn * snapFade * visR).coerceIn(0f, 1f)
        if (bridgeAlpha <= 0.01f) return@Canvas

        // Anchor right along the outer glass rim (never buried deep inside translucent pills)
        val xL = (targetW - 3.dp.toPx()).coerceAtLeast(orbR)
        val xR = (rightLeft + 3.dp.toPx()).coerceAtMost(fullW - orbR)
        if (xR <= xL + 2f) return@Canvas

        // Smooth concave hourglass liquid meniscus thinning cleanly into a fine glass filament
        val neckFactor = (1f - normDist).pow(1.7f)
        val neckHalfH = (orbR * 0.72f * neckFactor).coerceAtLeast(1.8.dp.toPx())
        val hL = rL * 0.74f
        val hR = orbR * 0.74f
        val midX = (xL + xR) * 0.5f
        val span = xR - xL
        val ctrl1X = xL + span * 0.42f
        val ctrl2X = xR - span * 0.42f

        fillPath.reset()
        fillPath.moveTo(xL, cy - hL)
        fillPath.cubicTo(ctrl1X, cy - neckHalfH, ctrl2X, cy - neckHalfH, xR, cy - hR)
        fillPath.lineTo(xR, cy + hR)
        fillPath.cubicTo(ctrl2X, cy + neckHalfH, ctrl1X, cy + neckHalfH, xL, cy + hL)
        fillPath.close()

        // Horizontal feathering melts both bridge shoulders invisibly into the translucent glass rims
        val glassBody = if (pureBlack) Color(0xFF1A1D26) else Color(0xFF242836)
        val tintAccent = if (UiCustomTheme.dynamicDockColor) UiCustomTheme.detectedSongAccent else null
        drawPath(
            path = fillPath,
            brush = Brush.horizontalGradient(
                0f to Color.Transparent,
                0.18f to glassBody.copy(alpha = 0.62f * bridgeAlpha),
                0.50f to Color.White.copy(alpha = 0.20f * bridgeAlpha),
                0.82f to glassBody.copy(alpha = 0.62f * bridgeAlpha),
                1f to Color.Transparent,
                startX = xL,
                endX = xR,
            ),
        )
        if (tintAccent != null) {
            drawPath(
                path = fillPath,
                brush = Brush.horizontalGradient(
                    0f to Color.Transparent,
                    0.30f to tintAccent.copy(alpha = 0.16f * UiCustomTheme.dockColorIntensity.coerceIn(0.20f, 0.85f) * bridgeAlpha),
                    0.70f to tintAccent.copy(alpha = 0.16f * UiCustomTheme.dockColorIntensity.coerceIn(0.20f, 0.85f) * bridgeAlpha),
                    1f to Color.Transparent,
                    startX = xL,
                    endX = xR,
                ),
            )
        }

        // Feathered Fresnel specular edges along the top & bottom concave liquid neck
        val crispStrokePx = 1.15.dp.toPx()
        topEdgePath.reset()
        topEdgePath.moveTo(xL, cy - hL + crispStrokePx * 0.5f)
        topEdgePath.cubicTo(ctrl1X, cy - neckHalfH + crispStrokePx * 0.5f, ctrl2X, cy - neckHalfH + crispStrokePx * 0.5f, xR, cy - hR + crispStrokePx * 0.5f)
        drawPath(
            path = topEdgePath,
            brush = Brush.horizontalGradient(
                0f to Color.Transparent,
                0.20f to Color.White.copy(alpha = 0.62f * bridgeAlpha),
                0.50f to Color.White.copy(alpha = 0.78f * bridgeAlpha),
                0.80f to Color.White.copy(alpha = 0.62f * bridgeAlpha),
                1f to Color.Transparent,
                startX = xL,
                endX = xR,
            ),
            style = Stroke(width = crispStrokePx),
        )

        bottomEdgePath.reset()
        bottomEdgePath.moveTo(xL, cy + hL - crispStrokePx * 0.5f)
        bottomEdgePath.cubicTo(ctrl1X, cy + neckHalfH - crispStrokePx * 0.5f, ctrl2X, cy + neckHalfH - crispStrokePx * 0.5f, xR, cy + hR - crispStrokePx * 0.5f)
        drawPath(
            path = bottomEdgePath,
            brush = Brush.horizontalGradient(
                0f to Color.Transparent,
                0.22f to Color.White.copy(alpha = 0.34f * bridgeAlpha),
                0.50f to Color.White.copy(alpha = 0.44f * bridgeAlpha),
                0.78f to Color.White.copy(alpha = 0.34f * bridgeAlpha),
                1f to Color.Transparent,
                startX = xL,
                endX = xR,
            ),
            style = Stroke(width = crispStrokePx),
        )

        // Subtle Rayleigh–Plateau micro-droplet bead right as the liquid filament pinches off
        if (normDist in 0.58f..0.94f) {
            val beadPulse = sin(((normDist - 0.58f) / 0.36f).coerceIn(0f, 1f) * PI).toFloat()
            val beadRadius = (3.4.dp.toPx() * beadPulse).coerceAtLeast(0.5f)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.65f * beadPulse * bridgeAlpha),
                        glassBody.copy(alpha = 0.45f * beadPulse * bridgeAlpha),
                        Color.Transparent,
                    ),
                    center = Offset(midX, cy - beadRadius * 0.25f),
                    radius = beadRadius * 1.4f,
                ),
                radius = beadRadius * 1.35f,
                center = Offset(midX, cy),
            )
        }
    }
}
