package com.sangam.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.outlined.PeopleOutline
import androidx.compose.material.icons.outlined.RocketLaunch
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import com.sangam.alerts.AlertSettings
import com.sangam.ui.screens.*
import com.sangam.ui.theme.SangamTheme

val LocalSnackbar = staticCompositionLocalOf<SnackbarHostState> { error("No snackbar host") }

private enum class Tab(val screen: Screen, val label: String, val icon: ImageVector) {
    TODAY(Screen.Today, "Today", Icons.Outlined.Home),
    STOCKS(Screen.Stocks, "Stocks", Icons.Outlined.Insights),
    IPOS(Screen.Ipos, "IPOs", Icons.Outlined.RocketLaunch),
    RADAR(Screen.Radar, "Radar", Icons.Outlined.BookmarkBorder),
    CREATORS(Screen.Creators, "Creators", Icons.Outlined.PeopleOutline),
}

/** Null where alerts are not available. */
val LocalAlerts = staticCompositionLocalOf<AlertSettings?> { null }

/** [open] is a screen asked for from outside, such as a tapped alert. */
@Composable
fun App(alerts: AlertSettings? = null, open: Screen? = null, onOpened: () -> Unit = {}) = SangamTheme {
    val nav = remember { Navigator() }
    val stateHolder = rememberSaveableStateHolder()
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(open) { open?.let { nav.open(it); onOpened() } }
    SystemBackHandler(enabled = nav.canGoBack) { nav.back() }

    CompositionLocalProvider(LocalSnackbar provides snackbar, LocalAlerts provides alerts) {
        Scaffold(
            contentWindowInsets = WindowInsets(0),
            snackbarHost = { SnackbarHost(snackbar, if (nav.isRoot) Modifier else Modifier.navigationBarsPadding()) },
            bottomBar = { if (nav.isRoot) TabBar(nav) },
        ) { padding ->
            AnimatedContent(
                targetState = nav.current to nav.isRoot,
                modifier = Modifier.padding(padding).consumeWindowInsets(padding).imePadding(),
                contentKey = { keyFor(it.first) },
                transitionSpec = {
                    val slide = when {
                        initialState.second && targetState.second -> 0
                        targetState.second -> -1
                        else -> 1
                    }
                    (fadeIn(tween(200)) + slideInHorizontally(tween(240)) { slide * it / 12 }) togetherWith fadeOut(tween(120))
                },
            ) { (screen, _) ->
                stateHolder.SaveableStateProvider(keyFor(screen)) { Content(nav, screen) }
            }
        }
    }
}

@Composable
private fun Content(nav: Navigator, screen: Screen) = when (screen) {
    Screen.Today -> TodayScreen(nav)
    Screen.Stocks -> StocksScreen(nav)
    Screen.Ipos -> IposScreen(nav)
    Screen.Radar -> RadarScreen(nav)
    Screen.Creators -> CreatorsScreen(nav)
    Screen.Search -> SearchScreen(nav)
    Screen.Updates -> UpdatesScreen(nav)
    Screen.Alerts -> LocalAlerts.current?.let { AlertsScreen(nav, it) } ?: Unit
    is Screen.StockDetail -> StockDetailScreen(nav, screen.symbol, screen.spokenName)
    is Screen.IpoDetail -> IpoDetailScreen(nav, screen.id, screen.name)
    is Screen.CreatorDetail -> CreatorDetailScreen(nav, screen.channelId, screen.name)
    is Screen.VideoDetail -> VideoDetailScreen(nav, screen.videoId, screen.title)
}

@Composable
private fun TabBar(nav: Navigator) {
    val c = SangamTheme.colors
    Column {
        HorizontalDivider()
        NavigationBar(containerColor = c.surface) {
            Tab.entries.forEach { tab ->
                NavigationBarItem(
                    selected = nav.current == tab.screen,
                    onClick = { nav.selectTab(tab.screen) },
                    icon = { Icon(tab.icon, contentDescription = null) },
                    label = { Text(tab.label, style = MaterialTheme.typography.labelSmall) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = c.ink, selectedTextColor = c.ink, indicatorColor = c.raised,
                        unselectedIconColor = c.muted, unselectedTextColor = c.muted,
                    ),
                )
            }
        }
    }
}

private fun keyFor(s: Screen): String = when (s) {
    is Screen.StockDetail -> "stock:${s.symbol}"
    is Screen.IpoDetail -> "ipo:${s.id}"
    is Screen.CreatorDetail -> "creator:${s.channelId}"
    is Screen.VideoDetail -> "video:${s.videoId}"
    else -> s.toString()
}
