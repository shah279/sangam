package com.sangam.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sangam.data.Repository
import com.sangam.model.RadarEntry
import com.sangam.ui.*
import com.sangam.ui.components.*
import com.sangam.ui.theme.SangamTheme
import com.sangam.util.*
import kotlinx.coroutines.launch

private fun RadarEntry.price(): Double? = info?.quote?.close ?: closes.lastOrNull()
private fun RadarEntry.change(): Double? = item.entryPrice?.let { entry -> price()?.let { percentChange(entry, it) } }

/** Stocks you chose to follow, best performer first. */
@Composable
fun RadarScreen(nav: Navigator) {
    val c = SangamTheme.colors
    val scope = rememberCoroutineScope()
    val snackbar = LocalSnackbar.current
    val loader = rememberLoader { Repository.radar() }
    var removed by remember { mutableStateOf(emptySet<Long>()) }
    val entries = loader.data?.filter { it.item.id !in removed }?.sortedByDescending { it.change() ?: Double.NEGATIVE_INFINITY }

    fun remove(entry: RadarEntry) {
        val id = entry.item.id ?: return
        removed = removed + id
        scope.launch {
            if (runCatching { Repository.removeFromWatchlist(id) }.isFailure) {
                removed = removed - id
                snackbar.showSnackbar("Couldn't remove it. Check your connection and try again.")
                return@launch
            }
            val name = displayName(entry.info, entry.item.symbol.substringAfter(":"))
            if (snackbar.showSnackbar("$name removed", "Undo", duration = SnackbarDuration.Long) == SnackbarResult.ActionPerformed) {
                val item = entry.item
                if (runCatching { Repository.addToWatchlist(item.symbol, item.entryPrice, item.note, item.addedAt) }.isSuccess) loader.run()
                else snackbar.showSnackbar("Couldn't undo. Check your connection, then add it again.")
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        RootHeader("Radar", entries?.let { if (it.size == 1) "1 stock you are watching" else "${it.size} stocks you are watching" }) {
            FilledIconButton({ nav.push(Screen.Search) }, Modifier.size(48.dp)) { Icon(Icons.Rounded.Add, "Add a stock") }
        }
        Loaded(loader) {
            val list = entries.orEmpty()
            if (list.isEmpty()) Message("Nothing on your radar yet", "Find a stock and add it. You'll see how its price moves from that day on.", "Find a stock") { nav.push(Screen.Search) }
            else LazyColumn(Modifier.fillMaxSize(), rememberLazyListState(), PaddingValues(bottom = 24.dp)) {
                item { Summary(list.mapNotNull { it.change() }) }
                items(list, key = { it.item.id ?: it.item.symbol }) { entry ->
                    SwipeToRemove({ remove(entry) }, Modifier.animateItem()) { RadarRow(entry) { nav.push(Screen.StockDetail(entry.item.symbol, displayName(entry.info, entry.item.symbol.substringAfter(":")))) } }
                }
                item {
                    Text(
                        "The dotted line is the price when you added it. Swipe a stock left to remove it.",
                        Modifier.padding(horizontal = Gutter, vertical = 14.dp), style = MaterialTheme.typography.bodySmall, color = c.muted,
                    )
                }
            }
        }
    }
}

@Composable
private fun Summary(changes: List<Double>) {
    if (changes.isEmpty()) return
    val c = SangamTheme.colors
    val up = changes.count { it >= 0 }
    Surface(Modifier.fillMaxWidth().padding(start = Gutter, end = Gutter, bottom = 14.dp), shape = MaterialTheme.shapes.large, color = c.surface) {
        Row(Modifier.padding(horizontal = 18.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("$up of ${changes.size} ${if (up == 1) "is" else "are"} up", style = MaterialTheme.typography.headlineSmall)
                Text("since you added them", style = MaterialTheme.typography.bodyMedium, color = c.muted)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("Average", style = MaterialTheme.typography.bodySmall, color = c.muted)
                Change(changes.average(), MaterialTheme.typography.titleLarge)
            }
        }
    }
}

@Composable
private fun RadarRow(entry: RadarEntry, onClick: () -> Unit) = ListRow(onClick) {
    val item = entry.item
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(displayName(entry.info, item.symbol.substringAfter(":")), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        val added = localDate(item.addedAt)?.let(::dayMonth) ?: ""
        Text(
            item.entryPrice?.let { "${money(it, item.symbol)} on $added" } ?: "Added $added, price coming tonight",
            style = MaterialTheme.typography.bodySmall, color = SangamTheme.colors.muted,
        )
    }
    item.entryPrice?.let { Sparkline(entry.closes, it, Modifier.size(74.dp, 36.dp)) }
    Column(Modifier.widthIn(min = 84.dp), horizontalAlignment = Alignment.End) {
        entry.price()?.let { Text(money(it, item.symbol), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium) }
        entry.change()?.let { Change(it) }
    }
}

@Composable
private fun SwipeToRemove(onRemove: () -> Unit, modifier: Modifier, content: @Composable () -> Unit) {
    val c = SangamTheme.colors
    val state = rememberSwipeToDismissBoxState(confirmValueChange = { if (it == SwipeToDismissBoxValue.EndToStart) onRemove(); true })
    SwipeToDismissBox(
        state, modifier = modifier, enableDismissFromStartToEnd = false,
        backgroundContent = {
            Box(Modifier.fillMaxSize().background(c.raised).padding(horizontal = Gutter), Alignment.CenterEnd) {
                Text("Remove", style = MaterialTheme.typography.titleSmall)
            }
        },
    ) { Box(Modifier.background(c.ground)) { content() } }
}
