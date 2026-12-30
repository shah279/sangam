package com.sangam.ui

import androidx.compose.runtime.mutableStateListOf

/** Destinations: five root tabs plus pushable screens. */
sealed interface Screen {
    data object Today : Screen
    data object Stocks : Screen
    data object Ipos : Screen
    data object Radar : Screen
    data object Creators : Screen
    data object Search : Screen
    data object Updates : Screen
    data class StockDetail(val symbol: String, val spokenName: String = symbol) : Screen
    data class IpoDetail(val id: String, val name: String) : Screen
    data class CreatorDetail(val channelId: String, val name: String) : Screen
    data class VideoDetail(val videoId: String, val title: String) : Screen
}

class Navigator(start: Screen = Screen.Today) {
    private val stack = mutableStateListOf(start)
    val current get() = stack.last()
    val isRoot get() = stack.size == 1
    val canGoBack get() = !isRoot || current != Screen.Today

    fun push(screen: Screen) { if (screen != current) stack.add(screen) }

    /** Back leaves a pushed screen first, then returns to Today, then exits the app. */
    fun back() { if (!isRoot) stack.removeAt(stack.lastIndex) else selectTab(Screen.Today) }

    fun selectTab(tab: Screen) {
        stack.add(tab)
        stack.removeRange(0, stack.lastIndex)
    }
}
