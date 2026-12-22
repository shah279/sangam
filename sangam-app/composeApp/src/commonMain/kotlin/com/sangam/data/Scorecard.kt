package com.sangam.data

import com.sangam.model.Mention
import com.sangam.model.PricePoint
import com.sangam.model.ScorecardEntry
import com.sangam.util.percentChange

/**
 * Average move and hit rate per creator, by the same rules as the creator_scorecard view:
 * entry is the first close on or after the call, compared with the latest close.
 * [prices] must be oldest first.
 */
fun scoreCalls(calls: List<Mention>, prices: Map<String, List<PricePoint>>): List<ScorecardEntry> =
    calls
        .filter { stanceOf(it.action) == Stance.BUY && it.source != "description" && (it.confidence ?: 1.0) >= 0.55 }
        .mapNotNull { call ->
            val history = prices[call.resolvedSymbol] ?: return@mapNotNull null
            val day = call.video?.publishedAt?.take(10) ?: return@mapNotNull null
            val entry = history.firstOrNull { it.priceDate >= day } ?: return@mapNotNull null
            percentChange(entry.close, history.last().close)?.let { call.video to it }
        }
        .groupBy({ it.first.channelId }, { it })
        .mapNotNull { (channelId, scored) ->
            val channel = scored.first().first.channel
            val moves = scored.map { it.second }
            ScorecardEntry(
                channelId = channelId ?: return@mapNotNull null,
                creatorName = channel?.name ?: return@mapNotNull null,
                sourceType = channel.sourceType,
                isSebiRegistered = channel.isSebiRegistered,
                sampleSize = moves.size,
                avgReturnPct = moves.average(),
                hitRatePct = moves.count { it > 0 } * 100.0 / moves.size,
            )
        }
