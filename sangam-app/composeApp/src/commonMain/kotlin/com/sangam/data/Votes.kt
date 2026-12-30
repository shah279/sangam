package com.sangam.data

enum class Stance { BUY, NEUTRAL, SELL }

fun stanceOf(action: String?): Stance = when (action) {
    "buy", "future_opportunity", "wait_for_dip" -> Stance.BUY
    "sell" -> Stance.SELL
    else -> Stance.NEUTRAL
}

fun actionLabel(action: String?): String = when (action) {
    "buy" -> "Buy"
    "future_opportunity" -> "Future pick"
    "wait_for_dip" -> "Buy on dip"
    "sell" -> "Sell"
    "hold" -> "Hold"
    "radar" -> "Watch"
    else -> "Neutral"
}

fun convictionLabel(conviction: Int?): String? = when (conviction) {
    null -> null
    in 4..5 -> "high conviction"
    3 -> "medium conviction"
    else -> "low conviction"
}

/** One vote per creator. */
data class Votes(val buy: Int, val neutral: Int, val sell: Int) {
    val total get() = buy + neutral + sell

    fun verdict(buyWord: String = "buy", sellWord: String = "sell"): String = when {
        buy > 0 && sell > 0 -> "Split: $buy $buyWord, $sell $sellWord"
        total == 1 -> if (buy == 1) "1 creator says $buyWord" else if (sell == 1) "1 creator says $sellWord" else "1 creator, neutral"
        buy > 0 -> "$buy of $total say $buyWord"
        sell > 0 -> "$sell of $total say $sellWord"
        else -> "$total creators, all neutral"
    }
}

fun votesOf(actionCounts: Map<String, Int>): Votes {
    fun count(stance: Stance) = actionCounts.filterKeys { stanceOf(it) == stance }.values.sum()
    return Votes(count(Stance.BUY), count(Stance.NEUTRAL), count(Stance.SELL))
}
