// AppNavigation.kt

package com.mochyy.mochymusic.ui.component

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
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
import androidx.compose.ui.unit.dp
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
    /** ColorOS 17 / Apple Music iOS 26 scroll morph progress: 0f = full 4-tab capsule, 1f = collapsed orbs */
    collapseProgress: () -> Float = { 0f },
    /** Tapping the collapsed left Home/Dock orb expands the 4-tab dock back open */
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
    // Authentic iOS 26 Apple Music Split Dock:
    // Left Liquid Glass capsule holds [Trang chủ · Thư viện · Cài đặt], right detached circular orb holds [Tìm kiếm].
    val hasDetachedSearch = remember(navigationItems) { navigationItems.any { it == Screens.Search } }
    val capsuleItems = remember(navigationItems, hasDetachedSearch) {
        if (hasDetachedSearch) navigationItems.filter { it != Screens.Search } else navigationItems
    }
    val selectedIndex = capsuleItems.indexOfFirst { it.route == selectedTabRoute }
    val tabCount = capsuleItems.size
    val pill = rememberNavPill(selectedIndex)
    // a look's glass can draw its own edge, and then mochy leaves its hairline or shadow out
    val moduleGlass = rememberChromeModuleGlass()
    val leftOrbScreen = if (showCollapsedSearch) {
        Screens.Home
    } else {
        capsuleItems.getOrNull(selectedIndex.coerceAtLeast(0)) ?: Screens.Home
    }
    val orbIconPainter = coil3.compose.rememberAsyncImagePainter(model = leftOrbScreen.iconIdActive)
    val searchOrbPainter = coil3.compose.rememberAsyncImagePainter(model = Screens.Search.iconIdActive)
    val tabsInteractive by remember(collapseProgress) {
        androidx.compose.runtime.derivedStateOf { collapseProgress() < 0.35f }
    }
    val orbClickable by remember(collapseProgress) {
        androidx.compose.runtime.derivedStateOf { collapseProgress() >= 0.50f }
    }
    val searchOrbInteractive by remember(collapseProgress, showCollapsedSearch) {
        androidx.compose.runtime.derivedStateOf { showCollapsedSearch || collapseProgress() < 0.50f }
    }

    val customDockCorner = UiCustomTheme.dockCornerDp.dp
    // Two pre-allocated mutable clip shapes alternated on morph frames so GPU outline updates with 0 allocations and 0 layout passes
    val dockShapeA = remember { MutableDockClipShape() }
    val dockShapeB = remember { MutableDockClipShape() }
    val dockShapeToggle = remember { booleanArrayOf(false) }

    val searchViewConfig = LocalViewConfiguration.current
    val searchInteractionSource = remember { MutableInteractionSource() }
    val searchLastTap = remember { longArrayOf(0L) }
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    val isOnSearch = selectedTabRoute == Screens.Search.route
    val searchLit = animateFloatAsState(
        targetValue = if (isOnSearch) 1f else 0f,
        animationSpec = MochyMotionTokens.floatSpec(MochyMotionTokens.DockTabPopSpring),
        label = "search_orb_lit",
    )

    Box(modifier = modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Horizontal))
                .padding(start = 22.dp, end = 22.dp, top = 8.dp)
                .height(NavBarHeight)
        ) {
        // Left iOS 26 Liquid Glass Capsule (3 tabs expanded -> morphs smoothly on GPU into 58dp circular Home Orb on scroll)
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .fillMaxWidth()
                .padding(end = if (hasDetachedSearch) NavBarHeight + DockSearchGap else 0.dp)
                .height(NavBarHeight)
                .press3D(maxTilt = 3.2f, pressedScale = 0.985f, enabled = tabsInteractive)
                .graphicsLayer {
                    val raw = collapseProgress()
                    val c = raw.coerceIn(0f, 1f)
                    val wT = dockWidthCollapseT(c)
                    val fullW = size.width
                    val fullH = size.height
                    val orbPx = DockOrbSize.toPx()
                    val targetW = (fullW + (orbPx - fullW) * wT).coerceIn(orbPx, fullW.coerceAtLeast(orbPx))
                    val targetH = (fullH + (orbPx - fullH) * wT).coerceIn(orbPx, fullH.coerceAtLeast(orbPx))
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

                    shadowElevation = if (moduleGlass?.shadow == false) 0f else 18.dp.toPx()
                    ambientShadowColor = Color.Black.copy(alpha = 0.48f)
                    spotShadowColor = Color.Black.copy(alpha = 0.56f)

                    // Preserve subtle liquid spring overshoot as elastic squash-and-stretch
                    val bounce = raw - c
                    val pivotX = ((targetW / 2f) / fullW.coerceAtLeast(1f)).coerceIn(0f, 1f)
                    transformOrigin = androidx.compose.ui.graphics.TransformOrigin(pivotX, 0.5f)
                    if (bounce > 0.0005f) {
                        scaleX = (1f - 0.45f * bounce).coerceIn(0.90f, 1.10f)
                        scaleY = (1f + 0.45f * bounce).coerceIn(0.90f, 1.10f)
                    } else if (bounce < -0.0005f) {
                        val b = -bounce
                        scaleX = (1f + 0.25f * b).coerceIn(0.94f, 1.06f)
                        scaleY = (1f - 0.20f * b).coerceIn(0.94f, 1.06f)
                    }
                }
                .drawWithContent {
                    drawContent()
                    if (moduleGlass?.outline != false) {
                        val c = collapseProgress().coerceIn(0f, 1f)
                        val wT = dockWidthCollapseT(c)
                        val orbPx = DockOrbSize.toPx()
                        val w = (size.width + (orbPx - size.width) * wT).coerceIn(orbPx, size.width.coerceAtLeast(orbPx))
                        val h = (size.height + (orbPx - size.height) * wT).coerceIn(orbPx, size.height.coerceAtLeast(orbPx))
                        val top = (size.height - h) / 2f
                        val outlineR = minOf(h / 2f, customDockCorner.toPx())
                        drawChromeOutline(Offset(0f, top), Size(w, h), cornerRadius = outlineR)
                    }
                }
        ) {
            // Static optical glass backdrop (pill = null so sliding tabs NEVER rebuilds native AGSL RenderEffect!)
            FrostedChromeGlass(
                state = glassState,
                pureBlack = pureBlack,
                accentWash = accentWash,
                modifier = Modifier.fillMaxSize(),
                pill = null,
            )

            // Expanded 3-tab row: crisp crystal Liquid Glass droplet pill in drawBehind, fades smoothly before orb appears
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val c = collapseProgress().coerceIn(0f, 1f)
                        alpha = (1f - c / 0.30f).coerceIn(0f, 1f)
                        val s = 1f - 0.12f * dockWidthCollapseT(c)
                        scaleX = s
                        scaleY = s
                        transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.15f, 0.5f)
                    }
                    .padding(horizontal = NavRowPadding)
                    .navHighlight(pill, tabCount) { collapseProgress() < 0.28f }
                    .navPillDrag(
                        pill = pill,
                        tabCount = tabCount,
                        selectedIndex = selectedIndex,
                        enabled = { collapseProgress() < 0.35f },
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
                    )
                }
            }

            // Collapsed floating left Home Orb content anchored to the left 58dp circle
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .size(DockOrbSize)
                    .graphicsLayer {
                        val raw = collapseProgress()
                        val c = raw.coerceIn(0f, 1f)
                        val bounce = (raw - 1f).coerceAtLeast(0f)
                        val vis = ((c - 0.45f) / 0.55f).coerceIn(0f, 1f)
                        alpha = vis
                        val s = 0.72f + 0.28f * vis + 0.55f * bounce
                        scaleX = s
                        scaleY = s
                    }
                    .drawBehind {
                        val c = collapseProgress().coerceIn(0f, 1f)
                        val vis = ((c - 0.45f) / 0.55f).coerceIn(0f, 1f)
                        if (vis > 0.01f) {
                            drawCircle(
                                brush = Brush.radialGradient(
                                    colors = listOf(
                                        Color.White.copy(alpha = 0.14f * vis),
                                        Color.Transparent,
                                    ),
                                    center = center,
                                    radius = size.minDimension * 0.48f,
                                )
                            )
                        }
                    }
                    .then(
                        if (orbClickable) {
                            Modifier.clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = {
                                    haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                                    onExpandDock()
                                },
                            )
                        } else Modifier
                    ),
            ) {
                Icon(
                    painter = orbIconPainter,
                    contentDescription = "Trang chủ",
                    tint = AppleMusicAccent,
                    modifier = Modifier.size(23.dp),
                )
            }
        }

        // Detached circular iOS 26 Liquid Glass Search Orb anchored on the right (always mounted: 64dp expanded -> 58dp collapsed on GPU)
        if (hasDetachedSearch) {
            val collapsedScale = DockOrbSize.value / NavBarHeight.value
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .size(NavBarHeight)
                    .graphicsLayer {
                        val raw = collapseProgress()
                        val c = raw.coerceIn(0f, 1f)
                        val bounce = (raw - 1f).coerceAtLeast(0f)
                        if (showCollapsedSearch) {
                            val wT = dockWidthCollapseT(c)
                            val baseScale = 1f + (collapsedScale - 1f) * wT
                            val litPop = 1f + 0.04f * searchLit.value
                            val s = (baseScale * litPop + 0.18f * bounce).coerceIn(0.84f, 1.12f)
                            scaleX = s
                            scaleY = s
                            alpha = 1f
                        } else {
                            val vis = (1f - c / 0.50f).coerceIn(0f, 1f)
                            val s = 0.72f + 0.28f * vis
                            scaleX = s
                            scaleY = s
                            alpha = vis
                        }
                    }
                    .pressBounce(searchInteractionSource, pressedScale = MochyMotionTokens.TactilePressedScale)
                    .then(if (moduleGlass?.shadow == false) Modifier else Modifier.dropShadow(NavBarShape, ChromeShadow))
                    .clip(NavBarShape)
                    .drawWithContent {
                        drawContent()
                        val litV = searchLit.value.coerceIn(0f, 1f)
                        if (litV > 0.01f) {
                            // Subtle iOS 26 inner crystal highlight circle when Search tab is active
                            val inset = 4.5.dp.toPx()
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
                                    if (collapseProgress() >= 0.50f) {
                                        onSearchOrbClick()
                                    } else {
                                        tabTapped(searchLastTap, searchViewConfig.doubleTapTimeoutMillis, onSearchDoubleTap) {
                                            onItemClick(Screens.Search, isOnSearch)
                                        }
                                    }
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
                // Crossfade crisp white Search icon <-> Apple Music crimson active icon in graphicsLayer (0 recompositions)
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        painter = searchOrbPainter,
                        contentDescription = "Tìm kiếm",
                        tint = Color.White,
                        modifier = Modifier
                            .size(23.dp)
                            .graphicsLayer {
                                val t = searchLit.value.coerceIn(0f, 1f)
                                alpha = (0.86f * (1f - t)).coerceIn(0f, 1f)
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
                    val t = lit.value.coerceIn(0f, 1.25f)
                    val lens = if (pill != null && tabIndex >= 0) pill.focusOf(tabIndex) else 0f
                    // iOS 26 Liquid Glass lens magnification as the droplet scrubs over each dock button
                    val s = (1f + 0.07f * t) * (1f + 0.14f * lens)
                    scaleX = s
                    scaleY = s
                    translationY = -1.5.dp.toPx() * t - 2.2.dp.toPx() * lens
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
                )
            }
        }
    }
}

/** Draw-phase label crossfade so dock scrubbing never triggers composition on NavTab labels. */
@Composable
private fun TabLabel(
    text: String,
    isSelected: Boolean,
    lit: () -> Float,
) {
    val weight = if (isSelected) FontWeight.Bold else FontWeight.Medium
    Box(contentAlignment = Alignment.Center) {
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
