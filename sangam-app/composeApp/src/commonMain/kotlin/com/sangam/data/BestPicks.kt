package com.sangam.data

import com.sangam.model.ConsensusItem

/**
 * Stocks more creators back than oppose, strongest first: net buy votes, then
 * stocks several creators looked at, then the share saying buy, then conviction.
 */
fun bestPicks(items: List<ConsensusItem>): List<ConsensusItem> =
    items
        .filter { it.votes.buy > 0 && it.votes.buy >= it.votes.sell }
        .sortedWith(
            compareByDescending<ConsensusItem> { it.votes.buy - it.votes.sell }
                .thenByDescending { it.votes.total > 1 }
                .thenByDescending { it.votes.buy.toDouble() / it.votes.total }
                .thenByDescending { it.avgConviction }
        )
