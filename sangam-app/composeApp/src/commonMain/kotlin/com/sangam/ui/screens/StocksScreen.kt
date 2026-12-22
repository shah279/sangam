package com.sangam.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.sangam.data.Repository
import com.sangam.data.buildConsensus
import com.sangam.ui.*
import com.sangam.ui.components.*
import com.sangam.util.DateFilter

private enum class Group(val label: String, val type: String) {
    STOCKS("Stocks", "stock"), SECTORS("Sectors", "sector"), FUNDS("Funds", "mutual_fund")
}

private enum class Sort(val label: String) {
    CREATORS("Most creators"), LATEST("Newest first"), CONVICTION("Highest conviction")
}

/** Everything creators mentioned, whichever way they lean. */
@Composable
fun StocksScreen(nav: Navigator) {
    var group by rememberSaveable { mutableStateOf(0) }
    var period by rememberSaveable { mutableStateOf(DateFilter.MONTH.ordinal) }
    var sort by rememberSaveable { mutableStateOf(0) }
    val listState = rememberLazyListState()
    val loader = rememberLoader { Repository.market() }

    Column(Modifier.fillMaxSize()) {
        RootHeader("Stocks", "Everything creators have mentioned")
        SearchButton({ nav.push(Screen.Search) }, Modifier.padding(horizontal = Gutter))
        Segmented(Group.entries.map { it.label }, group, Modifier.padding(start = Gutter, end = Gutter, top = 12.dp)) { group = it }
        Row(Modifier.fillMaxWidth().padding(horizontal = Gutter - 4.dp), Arrangement.SpaceBetween) {
            Picker(DateFilter.entries.map { it.label }, period, "Change period") { period = it }
            Picker(Sort.entries.map { it.label }, sort, "Change order") { sort = it }
        }
        Loaded(loader) { market ->
            val items = rememberComputed(market, group, period, sort) {
                val all = buildConsensus(market.mentions.filter {
                    it.instrumentType == Group.entries[group].type && DateFilter.entries[period].matches(it.video?.publishedAt)
                })
                when (Sort.entries[sort]) {
                    Sort.CREATORS -> all
                    Sort.LATEST -> all.sortedByDescending { it.latestMs }
                    Sort.CONVICTION -> all.sortedByDescending { it.avgConviction }
                }
            } ?: return@Loaded
            if (items.isEmpty()) Message("Nothing here yet", "No mentions in this period. Try a longer one.")
            else LazyColumn(Modifier.fillMaxSize(), listState, PaddingValues(bottom = 24.dp)) {
                items(items, key = { it.name }) { item -> StockRow(item, market.info[item.name]) { nav.push(item.detail()) } }
            }
        }
    }
}
