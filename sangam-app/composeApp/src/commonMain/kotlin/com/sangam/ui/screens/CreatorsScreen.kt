package com.sangam.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.sangam.data.Repository
import com.sangam.model.ScorecardEntry
import com.sangam.ui.*
import com.sangam.ui.components.*
import com.sangam.ui.theme.SangamTheme
import com.sangam.util.count
import com.sangam.util.relativeDay
import kotlin.math.roundToInt

/** Below this, an average says more about luck than skill. */
const val MIN_CALLS_TO_JUDGE = 10

fun hitRateText(entry: ScorecardEntry): String? =
    entry.hitRatePct?.let { "${(it / 10).roundToInt()} of 10 buy calls went up" }

fun callsText(n: Int) = count(n, "call")

@Composable
fun CreatorsScreen(nav: Navigator) {
    var tab by rememberSaveable { mutableStateOf(0) }
    val loader = rememberLoader { Repository.creatorScorecard() to Repository.creatorsByRecency() }
    Column(Modifier.fillMaxSize()) {
        RootHeader("Creators", "Who has been worth listening to")
        Segmented(listOf("Track record", "Latest videos"), tab, Modifier.padding(horizontal = Gutter)) { tab = it }
        Loaded(loader) { (scores, recent) ->
            if (tab == 0) TrackRecord(nav, scores)
            else LazyColumn(Modifier.fillMaxSize(), rememberLazyListState(), PaddingValues(top = 16.dp, bottom = 24.dp)) {
                items(recent, key = { it.first.channelId }) { (channel, latest) ->
                    ListRow({ nav.push(Screen.CreatorDetail(channel.channelId, channel.name)) }) {
                        Column(Modifier.weight(1f)) {
                            Text(channel.name, style = MaterialTheme.typography.titleMedium)
                            if (channel.isSebiRegistered == true) SebiTag()
                        }
                        Text(relativeDay(latest), style = MaterialTheme.typography.bodySmall, color = SangamTheme.colors.muted)
                    }
                }
            }
        }
    }
}

@Composable
private fun TrackRecord(nav: Navigator, scores: List<ScorecardEntry>) {
    val muted = SangamTheme.colors.muted
    val (judged, tooFew) = remember(scores) {
        val (a, b) = scores.partition { it.sampleSize >= MIN_CALLS_TO_JUDGE }
        a.sortedByDescending { it.avgReturnPct } to b.sortedByDescending { it.sampleSize }
    }
    fun open(entry: ScorecardEntry) = nav.push(Screen.CreatorDetail(entry.channelId, entry.creatorName))
    if (scores.isEmpty()) return Message("No track record yet", "Scores appear once creators' buy calls have prices to compare with.")
    LazyColumn(Modifier.fillMaxSize(), rememberLazyListState(), PaddingValues(top = 18.dp, bottom = 24.dp)) {
        if (judged.isNotEmpty()) item {
            SectionTitle("Enough calls to judge", Modifier.padding(start = Gutter, end = Gutter, bottom = 10.dp), "Average move since each buy call")
        }
        items(judged, key = { it.channelId }) { entry ->
            ListRow({ open(entry) }) {
                Column(Modifier.weight(1f)) {
                    Text(entry.creatorName, style = MaterialTheme.typography.titleMedium)
                    hitRateText(entry)?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = muted) }
                }
                Column(horizontalAlignment = Alignment.End) {
                    entry.avgReturnPct?.let { Change(it, MaterialTheme.typography.titleMedium) }
                    Text(callsText(entry.sampleSize), style = MaterialTheme.typography.bodySmall, color = muted)
                }
            }
        }
        if (tooFew.isNotEmpty()) item {
            SectionTitle("Too few calls yet", Modifier.padding(start = Gutter, end = Gutter, top = 22.dp, bottom = 10.dp), "Fewer than $MIN_CALLS_TO_JUDGE buy calls, so no score")
        }
        items(tooFew, key = { it.channelId }) { entry ->
            ListRow({ open(entry) }) {
                Text(entry.creatorName, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                Text(callsText(entry.sampleSize), style = MaterialTheme.typography.bodySmall, color = muted)
            }
        }
    }
}
