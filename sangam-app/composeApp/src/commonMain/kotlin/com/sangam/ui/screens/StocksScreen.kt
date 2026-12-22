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
import com.sangam.model.Market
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
    var period by rememberSaveable { mutableStateOf(DateFilter.MONTH.ordinal) }
    var sort by rememberSaveable { mutableStateOf(0) }
    val loader = rememberLoader { Repository.market() }

    Column(Modifier.fillMaxSize()) {
        RootHeader("Stocks", "Everything creators have mentioned")
        SearchButton({ nav.push(Screen.Search) }, Modifier.padding(horizontal = Gutter))
        SwipeTabs(Group.entries.map { it.label }, Modifier.padding(top = 12.dp)) { page ->
            Column(Modifier.fillMaxSize()) {
                PickerRow {
                    Picker(DateFilter.entries.map { it.label }, period, "Change period") { period = it }
                    Picker(Sort.entries.map { it.label }, sort, "Change order") { sort = it }
                }
                Loaded(loader) { market -> GroupList(nav, market, Group.entries[page], DateFilter.entries[period], Sort.entries[sort]) }
            }
        }
    }
}

@Composable
private fun GroupList(nav: Navigator, market: Market, group: Group, period: DateFilter, sort: Sort) {
    val items = rememberComputed(market, period, sort) {
        val all = buildConsensus(market.mentions.filter { it.instrumentType == group.type && period.matches(it.video?.publishedAt) })
        when (sort) {
            Sort.CREATORS -> all
            Sort.LATEST -> all.sortedByDescending { it.latestMs }
            Sort.CONVICTION -> all.sortedByDescending { it.avgConviction }
        }
    } ?: return
    if (items.isEmpty()) Message("Nothing here yet", "No mentions in this period. Try a longer one.")
    else LazyColumn(Modifier.fillMaxSize(), rememberLazyListState(), PaddingValues(bottom = 24.dp)) {
        items(items, key = { it.name }) { item -> StockRow(item, market.info[item.name]) { nav.push(item.detail()) } }
    }
}
