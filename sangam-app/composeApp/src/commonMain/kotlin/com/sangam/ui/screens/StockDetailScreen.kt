package com.sangam.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.sangam.data.Repository
import com.sangam.data.Stance
import com.sangam.data.stanceOf
import com.sangam.model.PricePoint
import com.sangam.model.StockPage
import com.sangam.model.WatchlistItem
import com.sangam.ui.*
import com.sangam.ui.components.*
import com.sangam.ui.theme.SangamTheme
import com.sangam.util.*
import kotlinx.coroutines.launch
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus

private val Ranges = listOf("3 months" to 3, "6 months" to 6, "1 year" to 12, "2 years" to 24)

@Composable
fun StockDetailScreen(nav: Navigator, symbol: String, spokenName: String) {
    val loader = rememberLoader(symbol) { Repository.stockPage(symbol) }
    Column(Modifier.fillMaxSize()) {
        val listed = loader.data?.let { it.info?.name != null || it.history.isNotEmpty() } == true
        BackHeader(if (listed) tickerLabel(symbol) else "", nav::back)
        Loaded(loader) { page -> StockBody(nav, symbol, spokenName, page, listed) }
    }
}

@Composable
private fun StockBody(nav: Navigator, symbol: String, spokenName: String, page: StockPage, listed: Boolean) {
    val c = SangamTheme.colors
    val quote = page.info?.quote
    val now = quote?.close ?: page.history.lastOrNull()?.close
    LazyColumn(Modifier.fillMaxSize(), rememberLazyListState(), pushedListPadding()) {
        item {
            Row(Modifier.fillMaxWidth().padding(horizontal = Gutter, vertical = 6.dp), Arrangement.spacedBy(12.dp), Alignment.Bottom) {
                val title = if (":" in symbol && !listed) themeName(symbol) else displayName(page.info, spokenName)
                Text(title, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.headlineLarge)
                if (now != null) Column(horizontalAlignment = Alignment.End) {
                    Text(money(now, symbol), style = MaterialTheme.typography.titleLarge)
                    quote?.dayChange?.let { Change(it) }
                }
            }
        }
        if (page.history.size >= 2) item { ChartSection(symbol, page) }
        if (listed) item { RadarAction(symbol, now, page.watched, Modifier.padding(horizontal = Gutter, vertical = 14.dp)) }
        item {
            SectionTitle("What creators said", Modifier.padding(start = Gutter, end = Gutter, top = 10.dp, bottom = 10.dp))
        }
        if (page.mentions.isEmpty()) item {
            Text("No creator has mentioned this stock yet.", Modifier.padding(horizontal = Gutter), style = MaterialTheme.typography.bodyLarge, color = c.muted)
        }
        items(page.mentions) { m ->
            val since = now?.let { page.history.closeOnOrAfter(localDate(m.video?.publishedAt))?.let { then -> percentChange(then, it) } }
            CallRow(m, m.video?.channel?.name ?: "Unknown creator", m.video?.channel?.isSebiRegistered == true, since) {
                nav.push(Screen.VideoDetail(m.videoId, m.video?.title ?: ""))
            }
        }
    }
}

private fun List<PricePoint>.closeOnOrAfter(date: LocalDate?): Double? =
    date?.toString()?.let { day -> firstOrNull { it.priceDate >= day }?.close }

@Composable
private fun ChartSection(symbol: String, page: StockPage) {
    val c = SangamTheme.colors
    var range by rememberSaveable { mutableStateOf(0) }
    val points = remember(page, range) {
        val from = LocalDate.parse(page.history.last().priceDate).minus(Ranges[range].second, DateTimeUnit.MONTH).toString()
        page.history.filter { it.priceDate >= from }.takeIf { it.size >= 2 } ?: page.history.takeLast(2)
    }
    val calls = remember(page) {
        page.mentions.mapNotNull { m -> localDate(m.video?.publishedAt)?.let { ChartCall(it.toString(), stanceOf(m.action)) } }
    }
    Column(Modifier.padding(horizontal = Gutter)) {
        PriceChart(points, calls, symbol)
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                listOf(Stance.BUY to "Buy", Stance.NEUTRAL to "Neutral", Stance.SELL to "Sell").forEach { (stance, label) ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Dot(stanceColor(stance))
                        Text(label, style = MaterialTheme.typography.bodySmall, color = c.muted)
                    }
                }
            }
            Picker(Ranges.map { it.first }, range, "Change chart range") { range = it }
        }
    }
}

@Composable
private fun RadarAction(symbol: String, price: Double?, initial: WatchlistItem?, modifier: Modifier) {
    val c = SangamTheme.colors
    val scope = rememberCoroutineScope()
    val snackbar = LocalSnackbar.current
    var watched by remember(initial) { mutableStateOf(initial) }
    var busy by remember { mutableStateOf(false) }
    fun act(failure: String, block: suspend () -> Unit) {
        scope.launch {
            busy = true
            val ok = runCatching { block() }.isSuccess
            busy = false
            if (!ok) snackbar.showSnackbar(failure)
        }
    }

    val item = watched
    if (item == null) {
        PrimaryButton(
            if (price == null) "Add to radar" else "Add to radar at ${money(price, symbol)}",
            modifier.fillMaxWidth(), Icons.Outlined.BookmarkAdd, enabled = !busy,
        ) { act("Couldn't add it. Check your connection and try again.") { watched = Repository.addToWatchlist(symbol, price) } }
        if (price == null) Text(
            "No price yet. It arrives with tonight's update.", Modifier.padding(horizontal = Gutter),
            style = MaterialTheme.typography.bodySmall, color = c.muted,
        )
    } else Surface(modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = c.surface) {
        Row(Modifier.padding(start = 18.dp, end = 8.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("On your radar", style = MaterialTheme.typography.titleSmall)
                val added = localDate(item.addedAt)?.let { " on ${dayMonth(it)}" } ?: ""
                Text(item.entryPrice?.let { "${money(it, symbol)}$added" } ?: "Added$added", style = MaterialTheme.typography.bodySmall, color = c.muted)
            }
            item.entryPrice?.let { entry -> price?.let { percentChange(entry, it) } }?.let { Change(it, MaterialTheme.typography.titleSmall) }
            TextButton(
                { act("Couldn't remove it. Check your connection and try again.") { item.id?.let { Repository.removeFromWatchlist(it) }; watched = null } },
                enabled = !busy, colors = ButtonDefaults.textButtonColors(contentColor = c.ink),
            ) { Text("Remove") }
        }
    }
}
