package com.sangam.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sangam.data.Stance
import com.sangam.data.actionLabel
import com.sangam.data.convictionLabel
import com.sangam.data.stanceOf
import com.sangam.model.ConsensusItem
import com.sangam.model.Mention
import com.sangam.model.StockInfo
import com.sangam.ui.Screen
import com.sangam.ui.theme.SangamTheme
import com.sangam.util.dayMonth
import com.sangam.util.localDate
import com.sangam.util.money
import com.sangam.util.shortCompanyName

/** Registered company name if known, otherwise how creators say it. */
fun displayName(info: StockInfo?, spokenName: String): String = info?.name?.let(::shortCompanyName) ?: spokenName

fun ConsensusItem.detail() = Screen.StockDetail(name, rawName)

/** Themes arrive as "SECTOR:REAL_ESTATE"; people read "Real Estate". */
fun ConsensusItem.title(info: StockInfo?): String =
    if (instrumentType == "stock") displayName(info, rawName) else themeName(name)

private val ACRONYMS = setOf("IT", "EV", "FMCG", "BSE", "HDFC", "ICICI")

fun themeName(key: String): String {
    if (":" !in key) return key.replaceFirstChar { it.uppercase() }
    return key.substringAfter(":").split('_').joinToString(" ") { word ->
        if (word in ACRONYMS) word else word.lowercase().replaceFirstChar { it.uppercase() }
    }
}

@Composable
fun StockRow(item: ConsensusItem, info: StockInfo?, onClick: () -> Unit) = ListRow(onClick) {
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(item.title(info), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            VoteDots(item.votes)
            Text(item.votes.verdict(), style = MaterialTheme.typography.bodySmall, color = SangamTheme.colors.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
    info?.quote?.let { quote ->
        Column(horizontalAlignment = Alignment.End) {
            Text(money(quote.close, item.name), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            quote.dayChange?.let { Change(it, MaterialTheme.typography.bodySmall) }
        }
    }
}

/** One creator's call: what they said, why, and how the price has moved since. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CallRow(m: Mention, title: String, sebi: Boolean, since: Double?, detail: Boolean = false, tag: String = actionLabel(m.action), stance: Stance = stanceOf(m.action), onClick: (() -> Unit)?) = ListRow(onClick) {
    val muted = SangamTheme.colors.muted
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            ActionTag(tag, stance)
            Text(title, Modifier.align(Alignment.CenterVertically), style = MaterialTheme.typography.titleSmall)
            if (sebi) SebiTag(Modifier.align(Alignment.CenterVertically))
        }
        (if (detail) m.longNote ?: m.note else m.note)?.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
        if (detail) m.evidence?.takeIf { it.isNotBlank() }?.let { Text("“$it”", style = MaterialTheme.typography.bodySmall, color = muted) }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            val day = localDate(m.video?.publishedAt)?.let(::dayMonth)
            Text(listOfNotNull(day, convictionLabel(m.conviction)).joinToString(", "), style = MaterialTheme.typography.bodySmall, color = muted)
            since?.let {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Change(it, MaterialTheme.typography.bodySmall)
                    Text("since", style = MaterialTheme.typography.bodySmall, color = muted)
                }
            }
        }
    }
}
