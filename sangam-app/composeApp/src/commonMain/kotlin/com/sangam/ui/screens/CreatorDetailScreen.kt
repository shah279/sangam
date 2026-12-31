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
import com.sangam.model.Mention
import com.sangam.model.ScorecardEntry
import com.sangam.model.StockInfo
import com.sangam.model.Video
import com.sangam.ui.*
import com.sangam.ui.components.*
import com.sangam.ui.theme.SangamTheme
import com.sangam.util.DateFilter
import com.sangam.util.oneDecimal
import com.sangam.util.relativeDay

private enum class CallSort(val label: String) {
    LATEST("Newest first"), CONVICTION("Highest conviction"), BUYS("Buy calls first")
}

@Composable
fun CreatorDetailScreen(nav: Navigator, channelId: String, name: String) {
    var period by rememberSaveable { mutableStateOf(DateFilter.ALL.ordinal) }
    var sort by rememberSaveable { mutableStateOf(0) }
    val loader = rememberLoader(channelId) {
        val page = Repository.creatorPage(channelId)
        page to Repository.stockInfo(page.mentions.filter { it.instrumentType == "stock" }.mapNotNull { it.resolvedSymbol })
    }
    val periodPicker = @Composable { Picker(DateFilter.entries.map { it.label }, period, "Change period") { period = it } }

    Column(Modifier.fillMaxSize()) {
        BackHeader("Creator", nav::back)
        val page = loader.data?.first
        Column(Modifier.padding(start = Gutter, end = Gutter, bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Column {
                Text(name, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineLarge)
                val sebi = page?.score?.isSebiRegistered ?: page?.mentions?.firstOrNull()?.video?.channel?.isSebiRegistered
                if (sebi == true) SebiTag()
            }
            page?.score?.let { Score(it) }
        }
        SwipeTabs(listOf("Calls", "Videos")) { tab ->
            Column(Modifier.fillMaxSize()) {
                PickerRow {
                    periodPicker()
                    if (tab == 0) Picker(CallSort.entries.map { it.label }, sort, "Change order") { sort = it }
                }
                Loaded(loader) { (data, info) ->
                    if (tab == 0) Calls(nav, data.mentions, info, DateFilter.entries[period], CallSort.entries[sort])
                    else Videos(nav, data.videos, DateFilter.entries[period])
                }
            }
        }
    }
}

@Composable
private fun Calls(nav: Navigator, mentions: List<Mention>, info: Map<String, StockInfo>, period: DateFilter, sort: CallSort) {
    val calls = remember(mentions, period, sort) {
        val inPeriod = mentions.filter { period.matches(it.video?.publishedAt) }
        when (sort) {
            CallSort.LATEST -> inPeriod
            CallSort.CONVICTION -> inPeriod.sortedByDescending { it.conviction ?: 0 }
            CallSort.BUYS -> inPeriod.sortedBy { stanceOf(it.action) != Stance.BUY }
        }
    }
    if (calls.isEmpty()) return Message("No calls in this period", "Try a longer one.")
    LazyColumn(Modifier.fillMaxSize(), rememberLazyListState(), pushedListPadding()) {
        items(calls) { m ->
            val symbol = m.resolvedSymbol ?: m.rawMention.orEmpty()
            val title = if (m.instrumentType == "stock") displayName(info[symbol], m.rawMention ?: symbol) else themeName(symbol)
            CallRow(m, title, sebi = false, since = null) { nav.push(Screen.StockDetail(symbol, m.rawMention ?: symbol)) }
        }
    }
}

@Composable
private fun Videos(nav: Navigator, all: List<Video>, period: DateFilter) {
    val videos = remember(all, period) { all.filter { period.matches(it.publishedAt) } }
    if (videos.isEmpty()) return Message("No videos in this period", "Try a longer one.")
    LazyColumn(Modifier.fillMaxSize(), rememberLazyListState(), pushedListPadding()) {
        items(videos, key = { it.videoId }) { video ->
            ListRow({ nav.push(Screen.VideoDetail(video.videoId, video.title ?: "")) }) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(video.title ?: "Untitled video", style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(relativeDay(video.publishedAt), style = MaterialTheme.typography.bodySmall, color = SangamTheme.colors.muted)
                }
            }
        }
    }
}

@Composable
private fun Score(score: ScorecardEntry) {
    val c = SangamTheme.colors
    Surface(shape = MaterialTheme.shapes.large, color = c.surface) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (score.sampleSize < MIN_CALLS_TO_JUDGE) {
                Text("${callsText(score.sampleSize)} so far, too few to judge", style = MaterialTheme.typography.bodyLarge)
                return@Column
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    hitRateText(score)?.let { Text(it, style = MaterialTheme.typography.titleSmall) }
                    Text("Average since each of ${callsText(score.sampleSize)}", style = MaterialTheme.typography.bodySmall, color = c.muted)
                }
                score.avgReturnPct?.let { Change(it, MaterialTheme.typography.titleLarge) }
            }
            score.aheadOfNifty?.let { ahead ->
                HorizontalDivider()
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("${if (ahead >= 0) "Ahead of" else "Behind"} the Nifty by ${oneDecimal(ahead)} points", style = MaterialTheme.typography.titleSmall)
                        beatNiftyText(score)?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = c.muted) }
                    }
                    niftyMoveText(score)?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = c.muted) }
                }
            }
        }
    }
}
