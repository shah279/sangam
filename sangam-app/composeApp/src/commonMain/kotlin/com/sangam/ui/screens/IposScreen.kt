package com.sangam.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sangam.data.*
import com.sangam.model.Ipo
import com.sangam.model.IpoBoard
import com.sangam.ui.*
import com.sangam.ui.components.*
import com.sangam.ui.theme.SangamTheme
import com.sangam.util.dayMonth
import com.sangam.util.money
import com.sangam.util.percent
import com.sangam.util.today

/** IPOs you can act on, and how past ones listed against their grey-market premium. */
@Composable
fun IposScreen(nav: Navigator) {
    val loader = rememberLoader { Repository.ipoBoard() }
    Column(Modifier.fillMaxSize()) {
        RootHeader("IPOs", "GMP is the unofficial premium before listing")
        SwipeTabs(listOf("Current", "Listed")) { page ->
            Loaded(loader) { board -> if (page == 0) CurrentIpos(nav, board) else ListedIpos(nav, board) }
        }
    }
}

@Composable
private fun CurrentIpos(nav: Navigator, board: IpoBoard) {
    val today = today()
    val groups = board.ipos.groupBy { it.phase(today) }
    if (groups.keys.all { it == IpoPhase.LISTED }) {
        Message("No IPOs right now", "New ones appear here as soon as their dates are announced.")
        return
    }
    LazyColumn(Modifier.fillMaxSize(), rememberLazyListState(), PaddingValues(bottom = 24.dp)) {
        section("Open now", groups[IpoPhase.OPEN].orEmpty().sortedBy { it.closeDate }, nav, board)
        section("Opening soon", groups[IpoPhase.UPCOMING].orEmpty().sortedBy { it.openDate }, nav, board)
        section("Waiting to list", groups[IpoPhase.CLOSED].orEmpty().sortedBy { it.listingDate }, nav, board)
    }
}

private fun LazyListScope.section(title: String, ipos: List<Ipo>, nav: Navigator, board: IpoBoard) {
    if (ipos.isEmpty()) return
    item(key = title) { SectionTitle(title, Modifier.padding(start = Gutter, end = Gutter, top = 18.dp, bottom = 10.dp)) }
    items(ipos, key = { it.id }) { ipo ->
        IpoRow(ipo, "${ipo.segmentLabel()}, ${ipo.timing(today()).replaceFirstChar { it.lowercase() }}", ipoVotes(board.comments[ipo.id].orEmpty()), nav) {
            val gmp = ipo.gmpAvg
            when {
                gmp == null -> Muted("No GMP yet")
                gmp == 0.0 -> Muted("No premium")
                else -> {
                    Text("GMP ${money(gmp)}", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                    ipo.gmpPercent?.let { Change(it, MaterialTheme.typography.bodySmall) }
                }
            }
        }
    }
}

@Composable
private fun ListedIpos(nav: Navigator, board: IpoBoard) {
    val listed = rememberComputed(board) { board.ipos.filter { it.listingPrice != null }.sortedByDescending { it.listingDate } } ?: return
    if (listed.isEmpty()) {
        Message("Nothing listed yet", "IPOs move here once they start trading.")
        return
    }
    val record = gmpRecord(listed)
    LazyColumn(Modifier.fillMaxSize(), rememberLazyListState(), PaddingValues(top = 14.dp, bottom = 24.dp)) {
        if (record.strong + record.weak > 0) item { RecordCard(record) }
        items(listed, key = { it.id }) { ipo ->
            val expected = ipo.gmpPercent?.let {
                if (it == 0.0) ", no GMP" else ", GMP said ${if (it < 0) "-" else ""}${percent(it)}"
            } ?: ""
            IpoRow(ipo, (ipo.listingDate?.let(::dayMonth) ?: "") + expected, ipoVotes(board.comments[ipo.id].orEmpty()), nav) {
                ipo.listingPrice?.let { Text(money(it), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium) }
                ipo.listingGain?.let { if (it == 0.0) Muted("Flat") else Change(it, MaterialTheme.typography.bodySmall) }
            }
        }
    }
}

/** Answers "should I trust GMP?" with what happened to past IPOs. */
@Composable
private fun RecordCard(record: GmpRecord) {
    val c = SangamTheme.colors
    Surface(Modifier.fillMaxWidth().padding(start = Gutter, end = Gutter, bottom = 14.dp), shape = MaterialTheme.shapes.large, color = c.surface) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SectionTitle("Was GMP right?", note = "IPOs that listed above their price, last 6 months")
            RecordLine("GMP of ${STRONG_GMP.toInt()}% or more", record.strongUp, record.strong)
            RecordLine("Lower or no GMP", record.weakUp, record.weak)
        }
    }
}

@Composable
private fun RecordLine(label: String, up: Int, total: Int) {
    if (total == 0) return
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodyLarge)
        Text("$up of $total", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun IpoRow(ipo: Ipo, detail: String, votes: Votes, nav: Navigator, figures: @Composable ColumnScope.() -> Unit) =
    ListRow({ nav.push(Screen.IpoDetail(ipo.id, ipo.name)) }) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(ipo.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = SangamTheme.colors.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (votes.total > 0) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                VoteDots(votes)
                Text(votes.verdict("apply", "avoid"), style = MaterialTheme.typography.bodySmall, color = SangamTheme.colors.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Column(horizontalAlignment = Alignment.End, content = figures)
    }

@Composable
private fun Muted(text: String) = Text(text, style = MaterialTheme.typography.bodyMedium, color = SangamTheme.colors.muted)
