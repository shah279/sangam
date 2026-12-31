package com.sangam.alerts

import com.sangam.data.*
import com.sangam.model.Ipo
import com.sangam.model.Mention
import com.sangam.model.WatchlistItem
import com.sangam.ui.Screen
import com.sangam.util.india
import com.sangam.util.parseInstant
import com.sangam.util.percent
import com.sangam.util.rupees
import kotlinx.datetime.Instant
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.Serializable

enum class AlertKind(val title: String, val detail: String) {
    IPO_CLOSING("IPOs closing soon", "GMP is 10% or more and applications close today or tomorrow"),
    BACKED("Creators agree on a stock", "Two or more creators back it within 7 days"),
    RADAR("Stocks on your radar", "A creator talks about one of them"),
}

/** One notification. [keys] identify what it reports, so nothing is reported twice. */
data class Alert(val kind: AlertKind, val title: String, val lines: List<String>, val opens: Screen, val keys: Set<String>)

/** Where an alert leads, in a form that can be stored and sent. */
@Serializable
data class AlertLink(val screen: String, val id: String = "", val name: String = "") {
    fun toScreen(): Screen? = when (screen) {
        "stock" -> Screen.StockDetail(id, name)
        "ipo" -> Screen.IpoDetail(id, name)
        "ipos" -> Screen.Ipos
        "radar" -> Screen.Radar
        "today" -> Screen.Today
        "alerts" -> Screen.Alerts
        else -> null
    }
}

fun Screen.toLink(): AlertLink = when (this) {
    is Screen.StockDetail -> AlertLink("stock", symbol, spokenName)
    is Screen.IpoDetail -> AlertLink("ipo", id, name)
    Screen.Ipos -> AlertLink("ipos")
    Screen.Radar -> AlertLink("radar")
    Screen.Alerts -> AlertLink("alerts")
    else -> AlertLink("today")
}

/** An alert that was shown, kept so a dismissed notification can still be found. */
@Serializable
data class PastAlert(val title: String, val text: String, val at: Instant, val link: AlertLink)

/** Stock mentions of the last 7 days, unlisted IPOs and the radar, with company names by symbol. */
data class AlertData(
    val mentions: List<Mention>,
    val ipos: List<Ipo>,
    val radar: List<WatchlistItem>,
    val names: Map<String, String>,
)

/** Online applications generally stop at 5 pm on the closing day. */
private const val IPO_CUT_OFF_HOUR = 17
private const val MIN_BACKERS = 2

/**
 * What is new since each kind was turned on, at most one alert per kind.
 * [since] holds only the kinds that are on.
 */
fun findAlerts(data: AlertData, since: Map<AlertKind, Instant>, seen: Set<String>, now: Instant): List<Alert> = listOfNotNull(
    since[AlertKind.IPO_CLOSING]?.let { closingIpos(data, seen, now) },
    since[AlertKind.BACKED]?.let { backedStocks(data, it, seen) },
    since[AlertKind.RADAR]?.let { radarMentions(data, it, seen) },
)

private fun Mention.isAfter(moment: Instant) = parseInstant(createdAt)?.let { it > moment } == true

private fun closingIpos(data: AlertData, seen: Set<String>, now: Instant): Alert? {
    val local = now.toLocalDateTime(india)
    val closing = data.ipos.filter { ipo ->
        val daysLeft = ipo.closeDate?.let { it.toEpochDays() - local.date.toEpochDays() }
        ipo.phase(local.date) == IpoPhase.OPEN && (ipo.gmpPercent ?: 0.0) >= STRONG_GMP && key(ipo) !in seen &&
            (daysLeft == 1 || daysLeft == 0 && local.hour < IPO_CUT_OFF_HOUR)
    }.sortedByDescending { it.gmpPercent }
    fun closes(ipo: Ipo) = ipo.timing(local.date).lowercase()
    fun gmp(ipo: Ipo) = "GMP ${rupees(ipo.gmpAvg!!)} (${percent(ipo.gmpPercent!!)})"
    val only = closing.singleOrNull()
    return when {
        closing.isEmpty() -> null
        only != null -> Alert(
            AlertKind.IPO_CLOSING, "${only.name} IPO ${closes(only)}",
            listOf("${gmp(only)}, ${only.segmentLabel()}. GMP is unofficial."), Screen.IpoDetail(only.id, only.name), setOf(key(only)),
        )
        else -> Alert(
            AlertKind.IPO_CLOSING, "${closing.size} IPOs close soon",
            closing.map { "${it.name} ${closes(it)}, ${gmp(it)}" }, Screen.Ipos, closing.map(::key).toSet(),
        )
    }
}

private fun key(ipo: Ipo) = "ipo:${ipo.id}"

private fun backedStocks(data: AlertData, since: Instant, seen: Set<String>): Alert? {
    val newlyBacked = data.mentions.filter { stanceOf(it.action) == Stance.BUY && it.isAfter(since) }.mapNotNull { it.resolvedSymbol }.toSet()
    val stocks = bestPicks(buildConsensus(data.mentions)).filter {
        it.votes.buy - it.votes.sell >= MIN_BACKERS && it.name in newlyBacked && "backed:${it.name}:${it.votes.buy}" !in seen
    }
    if (stocks.isEmpty()) return null
    val keys = stocks.map { "backed:${it.name}:${it.votes.buy}" }.toSet()
    fun name(symbol: String, spoken: String) = data.names[symbol] ?: spoken
    val only = stocks.singleOrNull() ?: return Alert(
        AlertKind.BACKED, "Creators agree on ${stocks.size} stocks",
        stocks.map { "${name(it.name, it.rawName)}: ${it.votes.verdict()}" }, Screen.Today, keys,
    )
    val name = name(only.name, only.rawName)
    return Alert(
        AlertKind.BACKED, "${only.votes.buy} creators back $name",
        listOfNotNull(only.backers.joinToString(", "), only.backerNote), Screen.StockDetail(only.name, name), keys,
    )
}

private fun radarMentions(data: AlertData, since: Instant, seen: Set<String>): Alert? {
    fun key(m: Mention) = "radar:${m.resolvedSymbol}:${m.videoId}"
    val added = data.radar.groupBy { it.symbol }.mapValues { (_, picks) -> picks.mapNotNull { parseInstant(it.addedAt) }.minOrNull() ?: since }
    val bySymbol = data.mentions.filter { m ->
        val from = added[m.resolvedSymbol]
        from != null && m.isAfter(maxOf(from, since)) && m.source != "description" && (m.confidence ?: 1.0) >= 0.55 && key(m) !in seen
    }.distinctBy(::key).groupBy { it.resolvedSymbol!! }
    if (bySymbol.isEmpty()) return null
    val keys = bySymbol.values.flatten().map(::key).toSet()
    fun name(symbol: String) = data.names[symbol] ?: bySymbol.getValue(symbol).firstNotNullOfOrNull { it.rawMention } ?: symbol
    fun creator(m: Mention) = m.video?.channel?.name ?: "A creator"
    val (symbol, mentions) = bySymbol.entries.singleOrNull() ?: return Alert(
        AlertKind.RADAR, "${bySymbol.size} stocks on your radar came up",
        bySymbol.map { (symbol, ms) -> "${name(symbol)}: ${ms.map(::creator).distinct().joinToString(", ")}" }, Screen.Radar, keys,
    )
    return Alert(
        AlertKind.RADAR, "${name(symbol)} came up",
        mentions.map { m -> "${creator(m)}, ${actionLabel(m.action).lowercase()}" + (m.note?.takeIf(String::isNotBlank)?.let { ": $it" } ?: "") },
        Screen.StockDetail(symbol, name(symbol)), keys,
    )
}
