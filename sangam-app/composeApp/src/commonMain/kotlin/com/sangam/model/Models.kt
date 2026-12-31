package com.sangam.model

import com.sangam.data.Votes
import com.sangam.data.votesOf
import com.sangam.util.parseInstant
import com.sangam.util.percentChange

import kotlinx.datetime.LocalDate
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class Channel(
    @SerialName("channel_id") val channelId: String,
    val name: String,
    val handle: String? = null,
    @SerialName("source_type") val sourceType: String? = null,
    @SerialName("is_sebi_registered") val isSebiRegistered: Boolean? = null,
    val platform: String? = "youtube",
    val active: Boolean? = true,
)

@Serializable
data class Video(
    @SerialName("video_id") val videoId: String,
    @SerialName("channel_id") val channelId: String? = null,
    val title: String? = null,
    val summary: String? = null,
    val url: String? = null,
    @SerialName("published_at") val publishedAt: String? = null,
    @SerialName("is_short") val isShort: Boolean? = false,
    @SerialName("transcript_status") val transcriptStatus: String? = null,
)

@Serializable
data class MentionChannel(
    val name: String? = null,
    @SerialName("source_type") val sourceType: String? = null,
    @SerialName("is_sebi_registered") val isSebiRegistered: Boolean? = null,
    val platform: String? = "youtube",
)

@Serializable
data class MentionVideo(
    val title: String? = null,
    val url: String? = null,
    @SerialName("published_at") val publishedAt: String? = null,
    @SerialName("channel_id") val channelId: String? = null,
    val channel: MentionChannel? = null,
) {
    val publishedMs: Long by lazy { parseInstant(publishedAt)?.toEpochMilliseconds() ?: 0L }
}

@Serializable
data class Mention(
    val id: Long? = null,
    @SerialName("video_id") val videoId: String,
    @SerialName("raw_mention") val rawMention: String? = null,
    @SerialName("resolved_symbol") val resolvedSymbol: String? = null,
    @SerialName("instrument_type") val instrumentType: String? = null,
    val action: String? = null,
    val conviction: Int? = null,
    val confidence: Double? = null,
    val note: String? = null,
    @SerialName("long_note") val longNote: String? = null,
    val evidence: String? = null,
    val source: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
    val video: MentionVideo? = null,
)

@Serializable
data class ChannelVideoDate(
    @SerialName("channel_id") val channelId: String? = null,
    @SerialName("published_at") val publishedAt: String? = null,
)

@Serializable
data class Run(
    val id: Long? = null,
    @SerialName("started_at") val startedAt: String? = null,
    @SerialName("finished_at") val finishedAt: String? = null,
    val status: String? = null,
    @SerialName("new_videos") val newVideos: Int? = 0,
    val transcribed: Int? = 0,
    val mentions: Int? = 0,
    val error: String? = null,
)

@Serializable
data class VideoId(@SerialName("video_id") val videoId: String)

data class HealthSnapshot(
    val runs: List<Run>,
    val captionBacklog: Int,
    val extractionBacklog: Int,
    val terminalErrors: Int,
)

@Serializable
data class PricePoint(
    val symbol: String,
    @SerialName("price_date") val priceDate: String,
    val close: Double,
)

@Serializable
data class InstrumentName(
    val symbol: String,
    val name: String,
)

@Serializable
data class ScorecardEntry(
    @SerialName("channel_id") val channelId: String,
    @SerialName("creator_name") val creatorName: String,
    @SerialName("source_type") val sourceType: String? = null,
    @SerialName("is_sebi_registered") val isSebiRegistered: Boolean? = null,
    @SerialName("sample_size") val sampleSize: Int,
    @SerialName("avg_return_pct") val avgReturnPct: Double? = null,
    @SerialName("hit_rate_pct") val hitRatePct: Double? = null,
    // The Nifty 50 over the same days as the calls, and the share of calls that did better.
    @SerialName("avg_nifty_pct") val avgNiftyPct: Double? = null,
    @SerialName("beat_nifty_pct") val beatNiftyPct: Double? = null,
) {
    /** Percentage points ahead of the Nifty 50, negative when behind. */
    val aheadOfNifty: Double? get() = avgReturnPct?.let { mine -> avgNiftyPct?.let { mine - it } }
}

@Serializable
data class WatchlistItem(
    val id: Long? = null,
    val symbol: String,
    @SerialName("added_at") val addedAt: String? = null,
    @SerialName("entry_price") val entryPrice: Double? = null,
    val note: String? = null,
)

/** Insert payload. [addedAt] is only sent when undoing a removal; otherwise the server sets it. */
@Serializable
data class NewWatchlistItem(
    val symbol: String,
    @SerialName("entry_price") val entryPrice: Double?,
    val note: String? = null,
    @SerialName("added_at") val addedAt: String? = null,
)

data class ConsensusItem(
    val name: String,
    val instrumentType: String?,
    val channels: Int,
    val mentions: Int,
    val avgConviction: Double,
    val topConviction: Int,
    val actionCounts: Map<String, Int>,
    val sampleNote: String?,
    val latestMs: Long = 0L,        // most recent mention's video publish time
    val rawName: String = name,     // how creators most often say it
    val backers: List<String> = emptyList(),
    val backerNote: String? = null, // latest reason given by a creator who says buy
) {
    val votes: Votes = votesOf(actionCounts)
}

/** Latest close plus the one before it. */
data class Quote(val close: Double, val previous: Double?) {
    val dayChange: Double? get() = previous?.let { percentChange(it, close) }
}

data class StockInfo(val name: String?, val quote: Quote?)

/** Recent mentions with name and price for every stock in them. */
data class Market(val mentions: List<Mention>, val info: Map<String, StockInfo>)

data class StockPage(
    val mentions: List<Mention>,
    val info: StockInfo?,
    val history: List<PricePoint>,
    val watched: WatchlistItem?,
)

data class RadarEntry(val item: WatchlistItem, val info: StockInfo?, val closes: List<Double>)

data class CreatorPage(val mentions: List<Mention>, val videos: List<Video>, val score: ScorecardEntry?)

@Serializable
data class GmpQuote(
    val source: String,
    val gmp: Double,
    @SerialName("as_of") val asOf: String,
)

/** A row of the ipo_board view. GMP is the unofficial grey-market premium, in rupees per share. */
@Serializable
data class Ipo(
    @SerialName("ipo_id") val id: String,
    val name: String,
    val symbol: String? = null,
    val segment: String? = null,
    @SerialName("price_low") val priceLow: Double? = null,
    @SerialName("price_high") val priceHigh: Double? = null,
    @SerialName("min_shares") val minShares: Int? = null,
    @SerialName("issue_size_cr") val issueSizeCr: Double? = null,
    @SerialName("open_date") val openDate: LocalDate? = null,
    @SerialName("close_date") val closeDate: LocalDate? = null,
    @SerialName("listing_date") val listingDate: LocalDate? = null,
    @SerialName("listing_price") val listingPrice: Double? = null,
    @SerialName("subscribed_times") val subscribedTimes: Double? = null,
    @SerialName("gmp_avg") val gmpAvg: Double? = null,
    @SerialName("gmp_low") val gmpLow: Double? = null,
    @SerialName("gmp_high") val gmpHigh: Double? = null,
    val quotes: List<GmpQuote> = emptyList(),
) {
    val gmpPercent: Double? get() = priceHigh?.takeIf { it > 0 }?.let { price -> gmpAvg?.let { it / price * 100 } }
    val listingGain: Double? get() = priceHigh?.let { price -> listingPrice?.let { percentChange(price, it) } }
}

@Serializable
data class IpoMention(@SerialName("ipo_id") val ipoId: String, val mention: Mention? = null)

data class IpoBoard(val ipos: List<Ipo>, val comments: Map<String, List<Mention>>)

data class IpoPage(val ipo: Ipo, val comments: List<Mention>)
