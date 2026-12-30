package com.sangam.data

import com.sangam.model.Ipo
import com.sangam.model.Mention
import com.sangam.util.dayMonth
import kotlinx.datetime.LocalDate

enum class IpoPhase { OPEN, UPCOMING, CLOSED, LISTED }

fun Ipo.phase(today: LocalDate): IpoPhase = when {
    listingPrice != null -> IpoPhase.LISTED
    openDate == null || today < openDate -> IpoPhase.UPCOMING
    closeDate == null || today <= closeDate -> IpoPhase.OPEN
    else -> IpoPhase.CLOSED
}

/** The next date that matters: "Closes today", "Opens 2 Jan", "Lists 4 Jan". */
fun Ipo.timing(today: LocalDate): String {
    fun on(date: LocalDate?) = when (date?.let { it.toEpochDays() - today.toEpochDays() }) {
        null -> "soon"
        0 -> "today"
        1 -> "tomorrow"
        else -> dayMonth(date)
    }
    return when (phase(today)) {
        IpoPhase.UPCOMING -> "Opens ${on(openDate)}"
        IpoPhase.OPEN -> "Closes ${on(closeDate)}"
        // The expected date can pass before the listing price arrives.
        IpoPhase.CLOSED -> if (listingDate != null && listingDate < today) "Closed, listing due" else "Lists ${on(listingDate)}"
        IpoPhase.LISTED -> listingDate?.let { "Listed ${dayMonth(it)}" } ?: "Listed"
    }
}

fun Ipo.segmentLabel(): String = if (segment == "sme") "SME" else "Mainboard"

/** For an IPO, only a plain "buy" means apply; "wait for a dip" means don't apply now. */
fun ipoStance(action: String?): Stance = when (action) {
    "buy" -> Stance.BUY
    "sell" -> Stance.SELL
    else -> Stance.NEUTRAL
}

fun ipoActionLabel(action: String?): String = when (action) {
    "buy" -> "Apply"
    "sell" -> "Avoid"
    "wait_for_dip" -> "Wait"
    else -> actionLabel(action)
}

/** One vote per creator: their surest comment counts. */
fun ipoVotes(comments: List<Mention>): Votes {
    val stances = comments.groupBy { it.video?.channelId ?: it.videoId }.values
        .map { theirs -> ipoStance(theirs.maxBy { it.conviction ?: 0 }.action) }
    return Votes(stances.count { it == Stance.BUY }, stances.count { it == Stance.NEUTRAL }, stances.count { it == Stance.SELL })
}

const val STRONG_GMP = 10.0

/** How many IPOs listed above their price, split by whether GMP was [STRONG_GMP] percent or more. */
data class GmpRecord(val strongUp: Int, val strong: Int, val weakUp: Int, val weak: Int)

fun gmpRecord(ipos: List<Ipo>): GmpRecord {
    val scored = ipos.mapNotNull { ipo -> ipo.gmpPercent?.let { gmp -> ipo.listingGain?.let { gmp to it } } }
    val (strong, weak) = scored.partition { it.first >= STRONG_GMP }
    return GmpRecord(strong.count { it.second > 0 }, strong.size, weak.count { it.second > 0 }, weak.size)
}
