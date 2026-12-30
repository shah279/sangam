package com.sangam.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.sangam.data.*
import com.sangam.model.GmpQuote
import com.sangam.model.Ipo
import com.sangam.ui.*
import com.sangam.ui.components.*
import com.sangam.ui.theme.SangamTheme
import com.sangam.util.*
import kotlinx.datetime.LocalDate

@Composable
fun IpoDetailScreen(nav: Navigator, id: String, name: String) {
    val loader = rememberLoader(id) { Repository.ipoPage(id) }
    val today = today()
    Column(Modifier.fillMaxSize()) {
        BackHeader(loader.data?.ipo?.let { "${it.segmentLabel()} IPO, ${it.timing(today).replaceFirstChar { ch -> ch.lowercase() }}" } ?: "IPO", nav::back)
        Loaded(loader) { (ipo, comments) ->
            LazyColumn(Modifier.fillMaxSize(), rememberLazyListState(), pushedListPadding()) {
                item {
                    Text(
                        name, Modifier.padding(horizontal = Gutter, vertical = 6.dp).semantics { heading() },
                        style = MaterialTheme.typography.headlineLarge,
                    )
                }
                if (ipo.listingPrice != null) item { ListingResult(nav, ipo) }
                item { GmpCard(ipo, listed = ipo.listingPrice != null) }
                item { Facts(ipo) }
                item { SectionTitle("What creators said", Modifier.padding(start = Gutter, end = Gutter, top = 22.dp, bottom = 10.dp)) }
                if (comments.isEmpty()) item {
                    Text(
                        "None of your creators has covered this IPO yet.", Modifier.padding(horizontal = Gutter),
                        style = MaterialTheme.typography.bodyLarge, color = SangamTheme.colors.muted,
                    )
                }
                items(comments) { m ->
                    CallRow(
                        m, m.video?.channel?.name ?: "Unknown creator", m.video?.channel?.isSebiRegistered == true,
                        since = null, detail = true, tag = ipoActionLabel(m.action), stance = ipoStance(m.action),
                    ) { nav.push(Screen.VideoDetail(m.videoId, m.video?.title ?: "")) }
                }
            }
        }
    }
}

@Composable
private fun ListingResult(nav: Navigator, ipo: Ipo) {
    val price = ipo.listingPrice ?: return
    Column(Modifier.padding(horizontal = Gutter, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Listed at ${money(price)}", style = MaterialTheme.typography.titleLarge)
            ipo.listingGain?.takeIf { it != 0.0 }?.let { Change(it, MaterialTheme.typography.titleMedium) }
        }
        ipo.symbol?.let { symbol ->
            PrimaryButton("See the stock", Modifier.fillMaxWidth()) { nav.push(Screen.StockDetail(symbol, ipo.name)) }
        }
    }
}

@Composable
private fun GmpCard(ipo: Ipo, listed: Boolean) {
    val c = SangamTheme.colors
    val average = ipo.gmpAvg
    Surface(Modifier.fillMaxWidth().padding(horizontal = Gutter, vertical = 8.dp), shape = MaterialTheme.shapes.large, color = c.surface) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val label = if (listed) "GMP before listing" else if (ipo.quotes.size > 1) "Average GMP" else "GMP"
            if (average == null) {
                SectionTitle(label, note = "No tracker has a figure for this IPO yet.")
                return@Column
            }
            Text(label, style = MaterialTheme.typography.bodyMedium, color = c.muted)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(money(average), style = MaterialTheme.typography.headlineMedium)
                ipo.gmpPercent?.takeIf { it != 0.0 }?.let { Change(it, MaterialTheme.typography.titleMedium) }
            }
            if (!listed) ipo.priceHigh?.let {
                Text("Points to a listing near ${money(it + average)}", style = MaterialTheme.typography.bodyLarge)
            }
            HorizontalDivider()
            ipo.quotes.forEach { QuoteLine(it) }
            Text(
                "GMP is unofficial and unregulated, and trackers often copy each other. Treat it as a hint.",
                style = MaterialTheme.typography.bodySmall, color = c.muted,
            )
        }
    }
}

@Composable
private fun QuoteLine(quote: GmpQuote) {
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Column {
            Text(quote.source, style = MaterialTheme.typography.bodyLarge)
            Text(quotedAt(quote.asOf), style = MaterialTheme.typography.bodySmall, color = SangamTheme.colors.muted)
        }
        Text(money(quote.gmp), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun Facts(ipo: Ipo) {
    fun day(date: LocalDate?) = date?.let(::dayMonth)
    val high = ipo.priceHigh
    val low = ipo.priceLow
    val facts = listOfNotNull(
        high?.let { "Price" to if (low != null && low != it) "${rupees(low)} to ${rupees(it)}" else rupees(it) },
        ipo.minShares?.let { n -> "Smallest application" to (high?.let { "${rupees(it * n)} for $n shares" } ?: "$n shares") },
        ipo.subscribedTimes?.takeIf { it > 0 }?.let { "Subscribed" to "${oneDecimal(it)} times" },
        ipo.issueSizeCr?.let { "Issue size" to "${rupees(it)} crore" },
        day(ipo.openDate)?.let { "Opens" to it },
        day(ipo.closeDate)?.let { "Closes" to it },
        day(ipo.listingDate)?.let { (if (ipo.listingPrice == null) "Expected listing" else "Listed") to it },
    )
    Column(Modifier.padding(horizontal = Gutter, vertical = 8.dp)) {
        facts.forEachIndexed { i, (label, value) ->
            if (i > 0) HorizontalDivider()
            Row(Modifier.fillMaxWidth().padding(vertical = 11.dp), Arrangement.SpaceBetween) {
                Text(label, style = MaterialTheme.typography.bodyMedium, color = SangamTheme.colors.muted)
                Text(value, style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}
