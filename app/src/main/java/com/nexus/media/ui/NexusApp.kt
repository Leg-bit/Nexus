package com.nexus.media.ui

import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.WindowInsets
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.foundation.Canvas
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.positionChange
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import android.net.Uri
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.nexus.media.core.permissions.MediaPermissions
import com.nexus.media.core.theme.Accent
import com.nexus.media.di.AppContainer
import com.nexus.media.features.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.absoluteValue

private data class NavTab(val route: String, val label: String, val icon: ImageVector)

@Composable
fun NexusApp(c: AppContainer) {
    val ctx = LocalContext.current
    var granted by remember { mutableStateOf(MediaPermissions.hasMedia(ctx)) }
    var introDone by rememberSaveable { mutableStateOf(false) }
    var denied by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        granted = MediaPermissions.hasMedia(ctx)
        denied = !granted
    }
    val lifecycle = androidx.compose.ui.platform.LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val o = androidx.lifecycle.LifecycleEventObserver { _, e ->
            if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME) granted = MediaPermissions.hasMedia(ctx)
        }
        lifecycle.addObserver(o)
        onDispose { lifecycle.removeObserver(o) }
    }
    LaunchedEffect(granted) {
        if (granted) {
            c.repository.startObserving()
            c.repository.rescan()
            c.player.restore()
        }
    }
    GlassBackground(Modifier.fillMaxSize()) {
        if (!granted) {
            Column(
                Modifier.fillMaxSize().padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text("Nexus", style = MaterialTheme.typography.headlineMedium)
                Spacer(Modifier.height(12.dp))
                Text("Izinkan akses ke musik di perangkat agar library bisa dipindai.")
                Spacer(Modifier.height(20.dp))
                val activity = ctx as? android.app.Activity
                val permanent = denied && activity != null && MediaPermissions.isPermanentlyDenied(activity)
                if (denied) {
                    Text(
                        if (permanent) "Izin ditolak permanen. Aktifkan izin Musik dan audio di Pengaturan." else "Tanpa izin ini library tidak bisa dipindai.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Spacer(Modifier.height(12.dp))
                }
                if (permanent) {
                    Button(onClick = {
                        ctx.startActivity(
                            android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                                .setData(Uri.fromParts("package", ctx.packageName, null))
                        )
                    }) { Text("Buka Pengaturan") }
                } else {
                    Button(onClick = { launcher.launch(MediaPermissions.required()) }) { Text("Beri izin") }
                }
            }
        } else {
            MainScaffold(c)
        }
        if (!introDone) IntroOverlay { introDone = true }
    }
}

@Composable
private fun IntroOverlay(onDone: () -> Unit) {
    val appear = remember { Animatable(0f) }
    val exit = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        appear.animateTo(1f, tween(400))
        delay(500)
        exit.animateTo(1f, tween(300))
        onDone()
    }
    Box(
        Modifier.fillMaxSize().graphicsLayer { alpha = 1f - exit.value }.background(Color(0xFF141415)).pointerInput(Unit) {},
        contentAlignment = Alignment.Center
    ) {
        Text(
            "Nexus", fontSize = 32.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFFEDEDED),
            modifier = Modifier.graphicsLayer { alpha = appear.value }
        )
    }
}

@Composable
private fun MainScaffold(c: AppContainer) {
    val nav = rememberNavController()
    var full by remember { mutableStateOf(false) }
    val vm: LibraryViewModel = hiltViewModel()
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val pager = rememberPagerState { 5 }
    val entry by nav.currentBackStackEntryAsState()
    val onMain = entry?.destination?.route == "main"

    val goTab: (Int) -> Unit = { i ->
        scope.launch {
            if (nav.currentDestination?.route != "main") nav.popBackStack("main", false)
            pager.animateScrollToPage(i)
        }
    }
    BackHandler(enabled = onMain && pager.currentPage != 0 && !full) { goTab(0) }

    val drawerItems = listOf(
        NavTab("folders", "Folder", Icons.Rounded.Folder),
        NavTab("library", "Playlist", Icons.Rounded.PlaylistPlay),
        NavTab("favorites", "Favorit", Icons.Rounded.Favorite),
        NavTab("recent", "Terakhir diputar", Icons.Rounded.History),
        NavTab("duplicates", "File duplikat", Icons.Rounded.ContentCopy),
        NavTab("search", "Cari", Icons.Rounded.Search)
    )
    CompositionLocalProvider(
        LocalContainer provides c,
        LocalNav provides nav,
        LocalGoTab provides goTab,
        LocalOpenPlayer provides { full = true },
        LocalOpenDrawer provides { scope.launch { drawer.open() }; Unit }
    ) {
        ModalNavigationDrawer(
            drawerState = drawer,
            gesturesEnabled = drawer.isOpen,
            drawerContent = {
                ModalDrawerSheet(drawerContainerColor = MaterialTheme.colorScheme.surface) {
                    Text("Nexus", Modifier.padding(24.dp), style = MaterialTheme.typography.titleLarge)
                    drawerItems.forEach { t ->
                        NavigationDrawerItem(
                            label = { Text(t.label) },
                            icon = { Icon(t.icon, null) },
                            selected = false,
                            onClick = {
                                scope.launch { drawer.close() }
                                if (t.route == "library") goTab(3) else nav.navigate(t.route)
                            },
                            modifier = Modifier.padding(horizontal = 12.dp)
                        )
                    }
                    NavigationDrawerItem(
                        label = { Text("Pengaturan") }, icon = { Icon(Icons.Rounded.Settings, null) }, selected = false,
                        onClick = { scope.launch { drawer.close() }; goTab(4) },
                        modifier = Modifier.padding(horizontal = 12.dp)
                    )
                }
            }
        ) {
            Box(Modifier.fillMaxSize()) {
                Scaffold(
                    containerColor = Color.Transparent,
                    bottomBar = { MiniPlayer(c) { full = true } }
                ) { pad ->
                    NavHost(
                        nav, startDestination = "main",
                        // backgrounds run under the notch; only the content keeps clear of it
                        modifier = Modifier.padding(pad).windowInsetsPadding(WindowInsets.displayCutout),
                        enterTransition = { fadeIn(tween(260)) + slideInHorizontally(tween(300)) { it / 8 } },
                        exitTransition = { fadeOut(tween(180)) },
                        popEnterTransition = { fadeIn(tween(260)) },
                        popExitTransition = { fadeOut(tween(200)) + slideOutHorizontally(tween(260)) { it / 8 } }
                    ) {
                        composable("main") {
                            HorizontalPager(pager, Modifier.fillMaxSize(), beyondViewportPageCount = 1) { page ->
                                Box(
                                    Modifier.fillMaxSize().graphicsLayer {
                                        // read in the draw phase: swiping no longer recomposes the whole page
                                        val off = ((pager.currentPage - page) + pager.currentPageOffsetFraction).absoluteValue.coerceIn(0f, 1f)
                                        val sc = 1f - 0.04f * off
                                        scaleX = sc; scaleY = sc
                                    }
                                ) {
                                    when (page) {
                                        0 -> HomeScreen(vm, nav)
                                        1 -> MusicScreen(vm, nav)
                                        2 -> OnlineScreen(nav)
                                        3 -> LibraryScreen(vm, nav)
                                        else -> SettingsScreen(vm)
                                    }
                                }
                            }
                        }
                        composable("search") { SearchScreen(vm, nav) }
                        composable("folders") { FoldersScreen(vm, nav) }
                        composable("recent") { RecentScreen(vm, nav) }
                        composable("favorites") { FavoritesScreen(vm, nav) }
                        composable("mostplayed") { MostPlayedScreen(vm, nav) }
                        composable("newest") { NewestScreen(vm, nav) }
                        composable("duplicates") { DuplicatesScreen(vm, nav) }
                        composable("details/{id}") { DetailsScreen(nav, it.arguments!!.getString("id")!!) }
                        composable("playlist/{id}", arguments = listOf(navArgument("id") { type = NavType.LongType })) {
                            PlaylistScreen(vm, nav, it.arguments!!.getLong("id"))
                        }
                        composable("folder/{path}") { FolderScreen(vm, nav, dec(it.arguments!!.getString("path")!!)) }
                        composable("group/{kind}/{name}") {
                            GroupScreen(vm, nav, it.arguments!!.getString("kind")!!, dec(it.arguments!!.getString("name")!!))
                        }
                    }
                }
                FloatingNav(if (onMain) pager.currentPage else -1, goTab, c.prefs)
                AnimatedVisibility(
                    visible = full,
                    enter = slideInVertically(tween(320)) { it } + fadeIn(tween(320)),
                    exit = slideOutVertically(tween(260)) { it } + fadeOut(tween(260))
                ) {
                    BackHandler { full = false }
                    FullPlayer(c) { full = false }
                }
            }
        }
    }
}

/**
 * Navigation ball: tap it to morph into the nav bar, press and hold to drag it anywhere;
 * on release it morphs into the nav bar at the spot where you dropped it.
 */
@Composable
private fun FloatingNav(selected: Int, onSelect: (Int) -> Unit, prefs: com.nexus.media.data.preferences.UserPreferences) {
    val tabs = listOf(
        NavTab("home", "Beranda", Icons.Rounded.Home),
        NavTab("music", "Musik", Icons.Rounded.MusicNote),
        NavTab("online", "Online", Icons.Rounded.CloudQueue),
        NavTab("library", "Pustaka", Icons.Rounded.PlaylistPlay),
        NavTab("settings", "Setelan", Icons.Rounded.Settings)
    )
    val d = androidx.compose.ui.platform.LocalDensity.current
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val sw = with(d) { maxWidth.toPx() }
        val sh = with(d) { maxHeight.toPx() }
        val ball = with(d) { 58.dp.toPx() }
        val barW = sw * 0.9f
        val barH = with(d) { 70.dp.toPx() }
        val edge = with(d) { 12.dp.toPx() }

        val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
        var fx by remember { mutableFloatStateOf(prefs.navFx) }
        var fy by remember { mutableFloatStateOf(prefs.navFy) }
        var expanded by rememberSaveable { mutableStateOf(false) }
        var dragging by remember { mutableStateOf(false) }
        var hover by remember { mutableStateOf(-1) }
        val t by androidx.compose.animation.core.animateFloatAsState(
            if (expanded && !dragging) 1f else 0f,
            tween(240, easing = FastOutSlowInEasing), label = "navMorph"
        )
        val lift by androidx.compose.animation.core.animateFloatAsState(if (dragging) 1.15f else 1f, label = "navLift")

        if (t > 0.01f) {
            // tap anywhere outside to fold back into the ball
            Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { expanded = false } })
        }

        val w = (ball + (barW - ball) * t).coerceAtLeast(ball)
        val h = (ball + (barH - ball) * t).coerceAtLeast(ball)
        // the ball sits where you dropped it; the bar always opens centred, 90% wide, near the bottom
        val barCy = sh - with(d) { 24.dp.toPx() } - barH / 2
        val cx = fx * sw + (sw / 2 - fx * sw) * t.coerceIn(0f, 1f)
        val cy = fy * sh + (barCy - fy * sh) * t.coerceIn(0f, 1f)
        val left = (cx - w / 2).coerceIn(edge / 2, (sw - w - edge / 2).coerceAtLeast(edge / 2))
        val top = (cy - h / 2).coerceIn(edge, (sh - h - edge).coerceAtLeast(edge))
        val collapsed = t < 0.5f

        Box(
            Modifier
                .offset { androidx.compose.ui.unit.IntOffset(left.toInt(), top.toInt()) }
                .size(with(d) { w.toDp() }, with(d) { h.toDp() })
                .graphicsLayer { scaleX = lift; scaleY = lift }
                .glass(RoundedCornerShape(50))
                .pointerInput(collapsed) {
                    if (!collapsed) return@pointerInput
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        var moved = false
                        var released = false
                        // wait for: quick release (tap), movement past touch slop, or a long press
                        withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                            while (!moved && !released) {
                                val ev = awaitPointerEvent()
                                val ch = ev.changes.firstOrNull { it.id == down.id }
                                if (ch == null || ch.changedToUpIgnoreConsumed()) released = true
                                else if ((ch.position - down.position).getDistance() > viewConfiguration.touchSlop) moved = true
                            }
                        }
                        if (released) { expanded = true; return@awaitEachGesture }
                        dragging = true
                        haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                        val lo = ball / 2 + edge
                        drag(down.id) { ch ->
                            val delta = ch.positionChange()
                            ch.consume()
                            fx = (fx * sw + delta.x).coerceIn(lo, (sw - lo).coerceAtLeast(lo)) / sw
                            fy = (fy * sh + delta.y).coerceIn(lo, (sh - lo).coerceAtLeast(lo)) / sh
                        }
                        dragging = false
                        expanded = true
                        prefs.navFx = fx; prefs.navFy = fy
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                tabs.getOrNull(selected)?.icon ?: Icons.Rounded.Apps, null, tint = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.size(26.dp).graphicsLayer { alpha = (1f - t * 2f).coerceIn(0f, 1f) }
            )
            if (t > 0.3f) Row(
                Modifier.fillMaxSize().padding(6.dp).graphicsLayer { alpha = ((t - 0.3f) / 0.5f).coerceIn(0f, 1f) }
                    .pointerInput(tabs.size) {
                        // press and slide across the buttons; the one under your finger when you let go is selected
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            fun idx(x: Float) = (x / size.width * tabs.size).toInt().coerceIn(0, tabs.size - 1)
                            hover = idx(down.position.x)
                            do {
                                val ev = awaitPointerEvent()
                                val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                                hover = idx(ch.position.x)
                                ch.consume()
                            } while (ch.pressed)
                            val pick = hover
                            hover = -1
                            if (pick >= 0) { onSelect(pick); expanded = false }
                        }
                    },
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                tabs.forEachIndexed { i, tab ->
                    val on = if (hover >= 0) hover == i else selected == i
                    Column(
                        Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(50))
                            .then(if (on) Modifier.background(MaterialTheme.colorScheme.surfaceVariant) else Modifier),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(tab.icon, null, tint = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onBackground.copy(alpha = 0.65f), modifier = Modifier.size(22.dp))
                        Text(tab.label, maxLines = 1, fontSize = 11.sp, color = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onBackground.copy(alpha = 0.65f))
                    }
                }
            }
        }
    }
}
