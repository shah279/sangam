package com.sangam.data

import com.sangam.model.Mention
import com.sangam.model.PricePoint
import com.sangam.model.ScorecardEntry
import com.sangam.util.percentChange

const val NIFTY = "INDEX:NIFTY_50"

/**
 * Average move and hit rate per creator, by the same rules as the creator_scorecard view:
 * entry is the first close on or after the call, compared with the latest close,
 * next to the Nifty 50 over the same days. [prices] and [nifty] must be oldest first.
 */
fun scoreCalls(calls: List<Mention>, prices: Map<String, List<PricePoint>>, nifty: List<PricePoint>): List<ScorecardEntry> {
    fun niftyOn(day: String) = nifty.lastOrNull { it.priceDate <= day }?.close
    fun niftyMove(from: String, to: String) = niftyOn(from)?.let { start -> niftyOn(to)?.let { percentChange(start, it) } }
    return calls
        .filter { stanceOf(it.action) == Stance.BUY && it.source != "description" && (it.confidence ?: 1.0) >= 0.55 }
        .mapNotNull { call ->
            val history = prices[call.resolvedSymbol] ?: return@mapNotNull null
            val day = call.video?.publishedAt?.take(10) ?: return@mapNotNull null
            val entry = history.firstOrNull { it.priceDate >= day } ?: return@mapNotNull null
            val last = history.last()
            percentChange(entry.close, last.close)?.let { Triple(call.video, it, niftyMove(entry.priceDate, last.priceDate)) }
        }
        .groupBy({ it.first.channelId }, { it })
        .mapNotNull { (channelId, scored) ->
            val channel = scored.first().first.channel
            val moves = scored.map { it.second }
            val compared = scored.mapNotNull { (_, move, niftyMove) -> niftyMove?.let { move to it } }
            ScorecardEntry(
                channelId = channelId ?: return@mapNotNull null,
                creatorName = channel?.name ?: return@mapNotNull null,
                sourceType = channel.sourceType,
                isSebiRegistered = channel.isSebiRegistered,
                sampleSize = moves.size,
                avgReturnPct = moves.average(),
                hitRatePct = moves.count { it > 0 } * 100.0 / moves.size,
                avgNiftyPct = compared.map { it.second }.ifEmpty { null }?.average(),
                beatNiftyPct = compared.ifEmpty { null }?.let { all -> all.count { it.first > it.second } * 100.0 / all.size },
            )
        }
}
