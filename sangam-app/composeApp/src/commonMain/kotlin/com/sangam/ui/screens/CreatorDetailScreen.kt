package com.sangam.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sangam.data.Repository
import com.sangam.data.Stance
import com.sangam.data.stanceOf
import com.sangam.model.ScorecardEntry
import com.sangam.model.StockInfo
import com.sangam.ui.*
import com.sangam.ui.components.*
import com.sangam.ui.theme.SangamTheme
import com.sangam.util.relativeDay

@Composable
fun CreatorDetailScreen(nav: Navigator, channelId: String, name: String) {
    var tab by rememberSaveable { mutableStateOf(0) }
    var buysOnly by rememberSaveable { mutableStateOf(false) }
    val loader = rememberLoader(channelId) {
        val page = Repository.creatorPage(channelId)
        page to Repository.stockInfo(page.mentions.filter { it.instrumentType == "stock" }.mapNotNull { it.resolvedSymbol })
    }
    Column(Modifier.fillMaxSize()) {
        BackHeader("Creator", nav::back)
        Loaded(loader) { (page, info) ->
            val calls = remember(page, buysOnly) { page.mentions.filter { !buysOnly || stanceOf(it.action) == Stance.BUY } }
            LazyColumn(Modifier.fillMaxSize(), rememberLazyListState(), pushedListPadding()) {
                item {
                    Column(Modifier.padding(horizontal = Gutter), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Column {
                            Text(name, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineLarge)
                            val sebi = page.score?.isSebiRegistered ?: page.mentions.firstOrNull()?.video?.channel?.isSebiRegistered
                            if (sebi == true) SebiTag()
                        }
                        page.score?.let { Score(it) }
                        Segmented(listOf("Calls", "Videos"), tab) { tab = it }
                        if (tab == 0) Picker(listOf("All mentions", "Buy calls only"), if (buysOnly) 1 else 0, "Filter calls") { buysOnly = it == 1 }
                        else Spacer(Modifier.height(4.dp))
                    }
                }
                if (tab == 0) {
                    if (calls.isEmpty()) item { Message("No calls yet", "Nothing from this creator's recent videos.") }
                    items(calls) { m ->
                        val symbol = m.resolvedSymbol ?: m.rawMention.orEmpty()
                        val known: StockInfo? = info[symbol]
                        val title = if (m.instrumentType == "stock") displayName(known, m.rawMention ?: symbol) else themeName(symbol)
                        CallRow(m, title, sebi = false, since = null) { nav.push(Screen.StockDetail(symbol, m.rawMention ?: symbol)) }
                    }
                } else {
                    if (page.videos.isEmpty()) item { Message("No videos yet", "New uploads appear here after the next update.") }
                    items(page.videos, key = { it.videoId }) { video ->
                        ListRow({ nav.push(Screen.VideoDetail(video.videoId, video.title ?: "")) }) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(video.title ?: "Untitled video", style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Text(relativeDay(video.publishedAt), style = MaterialTheme.typography.bodySmall, color = SangamTheme.colors.muted)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Score(score: ScorecardEntry) {
    val c = SangamTheme.colors
    Surface(shape = MaterialTheme.shapes.large, color = c.surface) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            if (score.sampleSize < MIN_CALLS_TO_JUDGE) {
                Text("${callsText(score.sampleSize)} so far, too few to judge", style = MaterialTheme.typography.bodyLarge)
            } else {
                Column(Modifier.weight(1f)) {
                    hitRateText(score)?.let { Text(it, style = MaterialTheme.typography.titleSmall) }
                    Text("Average since each of ${callsText(score.sampleSize)}", style = MaterialTheme.typography.bodySmall, color = c.muted)
                }
                score.avgReturnPct?.let { Change(it, MaterialTheme.typography.titleLarge) }
            }
        }
    }
}
