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
import com.sangam.util.percent
import com.sangam.util.relativeDay
import kotlin.math.roundToInt

/** Below this, an average says more about luck than skill. */
const val MIN_CALLS_TO_JUDGE = 10

fun hitRateText(entry: ScorecardEntry): String? =
    entry.hitRatePct?.let { "${(it / 10).roundToInt()} of 10 buy calls went up" }

fun beatNiftyText(entry: ScorecardEntry): String? =
    entry.beatNiftyPct?.let { "${(it / 10).roundToInt()} of 10 beat the Nifty" }

/** "Nifty up 1.2%", over the same days as the calls. */
fun niftyMoveText(entry: ScorecardEntry): String? =
    entry.avgNiftyPct?.let { "Nifty ${if (it >= 0) "up" else "down"} ${percent(it)}" }

fun callsText(n: Int) = count(n, "call")

private enum class ScorePeriod(val label: String, val days: Int?) {
    ALL("All time", null), MONTH("Last 30 days", 30), WEEK("Last 7 days", 7)
}

private enum class ScoreSort(val label: String) {
    NIFTY("Best against Nifty"), AVERAGE("Best average"), HIT_RATE("Most often right"), CALLS("Most calls"), LATEST("Newest video")
}

private val VideoSorts = listOf("Newest video", "Name A to Z")

@Composable
fun CreatorsScreen(nav: Navigator) {
    var period by rememberSaveable { mutableStateOf(0) }
    var scoreSort by rememberSaveable { mutableStateOf(0) }
    var videoSort by rememberSaveable { mutableStateOf(0) }
    val recent = rememberLoader { Repository.creatorsByRecency() }
    val scores = rememberLoader(period) { ScorePeriod.entries[period].days?.let { Repository.creatorScorecard(it) } ?: Repository.creatorScorecard() }

    Column(Modifier.fillMaxSize()) {
        RootHeader("Creators", "Who has been worth listening to")
        SwipeTabs(listOf("Track record", "Latest videos")) { page ->
            Column(Modifier.fillMaxSize()) {
                if (page == 0) {
                    PickerRow {
                        Picker(ScorePeriod.entries.map { it.label }, period, "Change period") { period = it }
                        Picker(ScoreSort.entries.map { it.label }, scoreSort, "Change order") { scoreSort = it }
                    }
                    Loaded(scores) { TrackRecord(nav, it, recent.data.orEmpty().associate { (c, at) -> c.channelId to at }, ScoreSort.entries[scoreSort]) }
                } else {
                    PickerRow { Picker(VideoSorts, videoSort, "Change order") { videoSort = it } }
                    Loaded(recent) { creators ->
                        val sorted = remember(creators, videoSort) { if (videoSort == 1) creators.sortedBy { it.first.name.lowercase() } else creators }
                        LazyColumn(Modifier.fillMaxSize(), rememberLazyListState(), PaddingValues(bottom = 24.dp)) {
                            items(sorted, key = { it.first.channelId }) { (channel, latest) ->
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
        }
    }
}

@Composable
private fun TrackRecord(nav: Navigator, scores: List<ScorecardEntry>, latest: Map<String, String?>, sort: ScoreSort) {
    val muted = SangamTheme.colors.muted
    val (judged, tooFew) = remember(scores, latest, sort) {
        val best = compareByDescending<ScorecardEntry> { it.avgReturnPct }
        val order = when (sort) {
            ScoreSort.NIFTY -> compareByDescending<ScorecardEntry> { it.aheadOfNifty }.then(best)
            ScoreSort.AVERAGE -> best
            ScoreSort.HIT_RATE -> compareByDescending<ScorecardEntry> { it.hitRatePct }.then(best)
            ScoreSort.CALLS -> compareByDescending<ScorecardEntry> { it.sampleSize }.then(best)
            ScoreSort.LATEST -> compareByDescending<ScorecardEntry> { latest[it.channelId].orEmpty() }.then(best)
        }
        val (enough, few) = scores.partition { it.sampleSize >= MIN_CALLS_TO_JUDGE }
        // Averages are not shown for creators with few calls, so don't hint at them through the order.
        val fewOrder = if (sort == ScoreSort.LATEST) order else compareByDescending { it.sampleSize }
        enough.sortedWith(order) to few.sortedWith(fewOrder)
    }
    fun open(entry: ScorecardEntry) = nav.push(Screen.CreatorDetail(entry.channelId, entry.creatorName))

    @Composable
    fun LatestVideo(entry: ScorecardEntry) {
        val day = relativeDay(latest[entry.channelId]).ifBlank { return }
        Text("Latest video ${day.replaceFirstChar { it.lowercase() }}", style = MaterialTheme.typography.bodySmall, color = muted)
    }
    if (scores.isEmpty()) return Message("No buy calls to score", "No creator made a buy call with a known price in this period. Try a longer one.")
    LazyColumn(Modifier.fillMaxSize(), rememberLazyListState(), PaddingValues(top = 4.dp, bottom = 24.dp)) {
        if (judged.isNotEmpty()) item {
            SectionTitle("Enough calls to judge", Modifier.padding(start = Gutter, end = Gutter, bottom = 10.dp), "Average move since each buy call, and the Nifty 50 over the same days")
        }
        items(judged, key = { it.channelId }) { entry ->
            ListRow({ open(entry) }) {
                Column(Modifier.weight(1f)) {
                    Text(entry.creatorName, style = MaterialTheme.typography.titleMedium)
                    hitRateText(entry)?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = muted) }
                    beatNiftyText(entry)?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = muted) }
                    LatestVideo(entry)
                }
                Column(horizontalAlignment = Alignment.End) {
                    entry.avgReturnPct?.let { Change(it, MaterialTheme.typography.titleMedium) }
                    niftyMoveText(entry)?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = muted) }
                    Text(callsText(entry.sampleSize), style = MaterialTheme.typography.bodySmall, color = muted)
                }
            }
        }
        if (tooFew.isNotEmpty()) item {
            SectionTitle("Too few calls to judge", Modifier.padding(start = Gutter, end = Gutter, top = if (judged.isEmpty()) 0.dp else 22.dp, bottom = 10.dp), "Fewer than $MIN_CALLS_TO_JUDGE buy calls, so no score")
        }
        items(tooFew, key = { it.channelId }) { entry ->
            ListRow({ open(entry) }) {
                Column(Modifier.weight(1f)) {
                    Text(entry.creatorName, style = MaterialTheme.typography.titleMedium)
                    LatestVideo(entry)
                }
                Text(callsText(entry.sampleSize), style = MaterialTheme.typography.bodySmall, color = muted)
            }
        }
    }
}
