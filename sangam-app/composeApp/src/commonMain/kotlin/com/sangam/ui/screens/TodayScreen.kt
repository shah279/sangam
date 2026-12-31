package com.sangam.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sangam.data.Repository
import com.sangam.data.bestPicks
import com.sangam.data.buildConsensus
import com.sangam.model.ConsensusItem
import com.sangam.model.StockInfo
import com.sangam.ui.*
import com.sangam.ui.components.*
import com.sangam.ui.theme.SangamTheme
import com.sangam.util.DateFilter
import com.sangam.util.money
import com.sangam.util.percent

private val Periods = listOf(DateFilter.TODAY, DateFilter.WEEK, DateFilter.MONTH)

/** The stocks creators are backing right now, strongest agreement first. */
@Composable
fun TodayScreen(nav: Navigator) {
    var period by rememberSaveable { mutableStateOf(Periods.lastIndex) }
    val listState = rememberLazyListState()
    val loader = rememberLoader { Repository.market() to runCatching { Repository.lastRun() }.getOrNull() }

    Column(Modifier.fillMaxSize()) {
        RootHeader("Today", mark = true) {
            loader.data?.second?.let { UpdatedLabel(it) { nav.push(Screen.Updates) } }
            LocalAlerts.current?.let { AlertsButton(it.on.isNotEmpty() && !it.blocked) { nav.push(Screen.Alerts) } }
        }
        SearchButton({ nav.push(Screen.Search) }, Modifier.padding(horizontal = Gutter))
        Loaded(loader) { (market, _) ->
            val picks = rememberComputed(market, period) {
                bestPicks(buildConsensus(market.mentions.filter {
                    it.instrumentType == "stock" && Periods[period].matches(it.video?.publishedAt)
                }).filter { market.info[it.name]?.quote != null }).take(20)
            } ?: return@Loaded
            LazyColumn(Modifier.fillMaxSize(), listState, PaddingValues(top = 14.dp, bottom = 24.dp)) {
                item {
                    Row(Modifier.fillMaxWidth().padding(horizontal = Gutter), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                        SectionTitle("Most backed by creators", Modifier.weight(1f))
                        Picker(Periods.map { it.label }, period, "Change period") { period = it }
                    }
                }
                if (picks.isEmpty()) item {
                    MessageBody("No buy calls yet", "No creator has backed a stock in this period. Try a longer one.")
                } else {
                    item { TopPick(picks.first(), market.info[picks.first().name]) { nav.push(picks.first().detail()) } }
                    items(picks.drop(1), key = { it.name }) { pick -> StockRow(pick, market.info[pick.name]) { nav.push(pick.detail()) } }
                    item {
                        Text(
                            "This is what creators are saying, not investment advice.",
                            Modifier.padding(horizontal = Gutter, vertical = 16.dp),
                            style = MaterialTheme.typography.bodySmall, color = SangamTheme.colors.muted,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AlertsButton(on: Boolean, onClick: () -> Unit) = IconButton(onClick) {
    if (on) Icon(Icons.Rounded.Notifications, "Alerts, on") else Icon(Icons.Outlined.NotificationsNone, "Alerts, off")
}

@Composable
private fun TopPick(item: ConsensusItem, info: StockInfo?, onClick: () -> Unit) {
    val c = SangamTheme.colors
    val shape = RoundedCornerShape(22.dp)
    Surface(
        Modifier.fillMaxWidth().padding(start = Gutter, end = Gutter, top = 8.dp, bottom = 14.dp).clip(shape).clickable(role = Role.Button, onClick = onClick),
        shape = shape, color = c.marigold, contentColor = c.onMarigold,
    ) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(item.title(info), style = MaterialTheme.typography.headlineSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    info?.quote?.let { q ->
                        val move = q.dayChange?.let { ", ${if (it >= 0) "up" else "down"} ${percent(it)} on the day" } ?: ""
                        Text(money(q.close, item.name) + move, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                Surface(shape = RoundedCornerShape(14.dp), color = c.onMarigold, contentColor = c.marigold) {
                    Text(item.votes.verdict(), Modifier.padding(horizontal = 12.dp, vertical = 5.dp), style = MaterialTheme.typography.labelMedium)
                }
            }
            item.backerNote?.let { Text("“$it”", style = MaterialTheme.typography.bodyLarge, maxLines = 4, overflow = TextOverflow.Ellipsis) }
            Text(item.backers.joinToString(", "), style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}
