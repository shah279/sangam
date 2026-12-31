package com.sangam.data

import com.sangam.alerts.AlertData
import com.sangam.model.*
import com.sangam.net.Supabase
import com.sangam.util.parseInstant
import com.sangam.util.shortCompanyName
import io.ktor.http.encodeURLParameter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.datetime.Clock
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.toLocalDateTime

object Repository {

    private const val MENTION_EMBED =
        "video:videos(title,url,published_at,channel_id,channel:channels(name,source_type,is_sebi_registered,platform))"

    /** The same embed, but only for mentions whose video matches a filter on it. */
    private val MENTION_EMBED_INNER = MENTION_EMBED.replaceFirst("videos(", "videos!inner(")

    // PostgREST returns at most 1000 rows; 100 symbols x 10 calendar days stays under that.
    private const val QUOTE_CHUNK = 100
    private const val QUOTE_DAYS = 10

    private const val IPO_DAYS = 180
    private const val IPO_MENTION_SELECT = "select=ipo_id,mention:mentions(*,$MENTION_EMBED)"

    private const val TTL_MS = 120_000L
    private fun now() = Clock.System.now().toEpochMilliseconds()
    private fun fresh(at: Long) = now() - at < TTL_MS

    private var mentionsCache: Pair<Long, List<Mention>>? = null
    private var channelsCache: Pair<Long, List<Channel>>? = null
    private val infoCache = mutableMapOf<String, Pair<Long, StockInfo>>()

    fun clearCache() {
        mentionsCache = null
        channelsCache = null
        infoCache.clear()
    }

    /** Quoted PostgREST value, so symbols and names may contain ":", "," or "(". */
    private fun quoted(value: String) =
        "\"${value.replace("\\", "").replace("\"", "")}\"".encodeURLParameter()

    private fun inList(values: Collection<String>) = "in.(${values.joinToString(",") { quoted(it) }})"

    // --- Pipeline status ---

    suspend fun lastRun(): Run? =
        Supabase.select<Run>("runs", "select=*&status=neq.running&order=id.desc&limit=1").firstOrNull()

    suspend fun health(): HealthSnapshot = coroutineScope {
        val runs = async { Supabase.select<Run>("runs", "select=*&order=id.desc&limit=30") }
        val captions = async { countVideos("transcript_status=in.(pending,retry)") }
        val reading = async { countVideos("extract_status=in.(pending,retry)&transcript_status=in.(done,unavailable)") }
        val errors = async { countVideos("or=(transcript_status.eq.error,extract_status.eq.error)") }
        HealthSnapshot(runs.await(), captions.await(), reading.await(), errors.await())
    }

    private suspend fun countVideos(filter: String): Int =
        Supabase.select<VideoId>("videos", "select=video_id&$filter").size

    // --- Stocks ---

    /** Name and price per symbol, loaded together and cached briefly. */
    suspend fun stockInfo(symbols: Collection<String>): Map<String, StockInfo> = coroutineScope {
        val wanted = symbols.distinct()
        wanted.filter { s -> infoCache[s]?.let { fresh(it.first) } != true }.chunked(QUOTE_CHUNK).map { chunk ->
            async {
                val filter = "symbol=${inList(chunk)}"
                val since = Clock.System.now().toLocalDateTime(TimeZone.UTC).date.minus(QUOTE_DAYS, DateTimeUnit.DAY)
                val names = async {
                    Supabase.select<InstrumentName>("instrument_names", "$filter&select=*").associate { it.symbol to it.name }
                }
                val closes = async {
                    Supabase.select<PricePoint>(
                        "price_points", "$filter&price_date=gte.$since&select=symbol,price_date,close&order=price_date.desc"
                    ).groupBy { it.symbol }
                }
                chunk.forEach { s ->
                    val latest = closes.await()[s].orEmpty()
                    val quote = latest.firstOrNull()?.let { Quote(it.close, latest.getOrNull(1)?.close) }
                    infoCache[s] = now() to StockInfo(names.await()[s], quote)
                }
            }
        }.awaitAll()
        wanted.mapNotNull { s -> infoCache[s]?.let { s to it.second } }.toMap()
    }

    suspend fun market(): Market {
        val mentions = recentMentions()
        return Market(mentions, stockInfo(mentions.filter { it.instrumentType == "stock" }.mapNotNull { it.resolvedSymbol }))
    }

    suspend fun recentMentions(): List<Mention> {
        mentionsCache?.let { if (fresh(it.first)) return it.second }
        val data: List<Mention> =
            Supabase.select("mentions", "select=*,$MENTION_EMBED&order=created_at.desc&limit=1000")
        mentionsCache = now() to data
        return data
    }

    suspend fun stockPage(name: String): StockPage = coroutineScope {
        val mentions = async { mentionsForStock(name) }
        val info = async { stockInfo(listOf(name))[name] }
        val history = async { priceHistory(name) }
        val watched = async {
            Supabase.select<WatchlistItem>("watchlist", "symbol=eq.${literal(name)}&select=*&limit=1").firstOrNull()
        }
        StockPage(mentions.await(), info.await(), history.await(), watched.await())
    }

    // eq.<value> takes the rest of the parameter literally, so it must not be quoted.
    private fun literal(value: String) = value.encodeURLParameter()

    private suspend fun priceHistory(symbol: String, from: String? = null): List<PricePoint> =
        Supabase.select(
            "price_points",
            "symbol=eq.${literal(symbol)}${from?.let { "&price_date=gte.$it" } ?: ""}" +
                "&select=symbol,price_date,close&order=price_date.asc"
        )

    private suspend fun mentionsForStock(name: String): List<Mention> =
        Supabase.select<Mention>(
            "mentions",
            "or=(resolved_symbol.eq.${quoted(name)},raw_mention.eq.${quoted(name)})&select=*,$MENTION_EMBED"
        ).latestFirst()

    /** Listed companies whose name, symbol or BSE number matches [query]. */
    suspend fun searchInstruments(query: String): List<InstrumentName> {
        val term = query.filter { it.isLetterOrDigit() || it in " &-." }.trim()
        if (term.length < 2) return emptyList()
        val found: List<InstrumentName> = Supabase.select(
            "instrument_names",
            "or=(symbol.ilike.${quoted("$term*")},symbol.ilike.${quoted("BSE:$term*")},name.ilike.${quoted("*$term*")})" +
                "&select=symbol,name&limit=200"
        )
        return withContext(Dispatchers.Default) { rankInstruments(term, found) }
    }

    // --- Radar ---

    suspend fun radar(): List<RadarEntry> = coroutineScope {
        val items: List<WatchlistItem> = Supabase.select("watchlist", "select=*&order=added_at.desc")
        val info = async { stockInfo(items.map { it.symbol }) }
        val closes = items.map { async { priceHistory(it.symbol, it.addedAt?.take(10)).map(PricePoint::close) } }.awaitAll()
        items.zip(closes) { item, history -> RadarEntry(item, info.await()[item.symbol], history) }
    }

    suspend fun addToWatchlist(symbol: String, entryPrice: Double?, note: String? = null, addedAt: String? = null): WatchlistItem =
        Supabase.insert<NewWatchlistItem, WatchlistItem>(
            "watchlist", NewWatchlistItem(symbol, entryPrice, note, addedAt)
        ).first()

    suspend fun removeFromWatchlist(id: Long) = Supabase.delete("watchlist", "id=eq.$id")

    // --- IPOs ---

    /** IPOs opened in the last [IPO_DAYS], newest first, with what creators said about them. */
    suspend fun ipoBoard(): IpoBoard = coroutineScope {
        val since = Clock.System.now().toLocalDateTime(TimeZone.UTC).date.minus(IPO_DAYS, DateTimeUnit.DAY)
        val ipos = async { Supabase.select<Ipo>("ipo_board", "select=*&open_date=gte.$since&order=open_date.desc,name") }
        val comments = async {
            Supabase.select<IpoMention>("ipo_mentions", "$IPO_MENTION_SELECT&order=mention_id.desc&limit=1000")
                .groupBy({ it.ipoId }, { it.mention }).mapValues { (_, ms) -> ms.filterNotNull() }
        }
        IpoBoard(ipos.await(), comments.await())
    }

    suspend fun ipoPage(id: String): IpoPage = coroutineScope {
        val ipo = async { Supabase.select<Ipo>("ipo_board", "ipo_id=eq.${literal(id)}&select=*&limit=1").first() }
        val comments = async { Supabase.select<IpoMention>("ipo_mentions", "ipo_id=eq.${literal(id)}&$IPO_MENTION_SELECT") }
        IpoPage(ipo.await(), comments.await().mapNotNull { it.mention }.latestFirst())
    }

    // --- Alerts ---

    suspend fun alertData(): AlertData = coroutineScope {
        val today = Clock.System.now().toLocalDateTime(TimeZone.UTC).date
        val ipos = async {
            Supabase.select<Ipo>("ipo_board", "select=*&listing_price=is.null&close_date=gte.${today.minus(1, DateTimeUnit.DAY)}")
        }
        val radar = async { Supabase.select<WatchlistItem>("watchlist", "select=*") }
        val mentions: List<Mention> = Supabase.select(
            "mentions",
            "select=*,$MENTION_EMBED_INNER&video.published_at=gte.${today.minus(6, DateTimeUnit.DAY)}" +
                "&instrument_type=eq.stock&resolved_symbol=not.is.null&order=created_at.desc&limit=1000"
        )
        // Only stocks that can end up in an alert need their company name.
        val symbols = radar.await().map { it.symbol } + mentions.groupBy { it.resolvedSymbol!! }
            .filterValues { ms -> ms.distinctBy { it.video?.channelId }.size > 1 }.keys
        val names = symbols.distinct().chunked(QUOTE_CHUNK).map { chunk ->
            async { Supabase.select<InstrumentName>("instrument_names", "symbol=${inList(chunk)}&select=symbol,name") }
        }.awaitAll().flatten().associate { it.symbol to shortCompanyName(it.name) }
        AlertData(mentions, ipos.await(), radar.await(), names)
    }

    // --- Creators and videos ---

    suspend fun channels(): List<Channel> {
        channelsCache?.let { if (fresh(it.first)) return it.second }
        val data: List<Channel> = Supabase.select("channels", "select=*&order=name")
        channelsCache = now() to data
        return data
    }

    /** Creators with the date of their newest video, most recently active first. */
    suspend fun creatorsByRecency(): List<Pair<Channel, String?>> {
        val recent: List<ChannelVideoDate> =
            Supabase.select("videos", "select=channel_id,published_at&order=published_at.desc&limit=1000")
        val latest = recent.groupBy { it.channelId }
            .mapValues { (_, vs) -> vs.maxByOrNull { parseInstant(it.publishedAt)?.toEpochMilliseconds() ?: 0L }?.publishedAt }
        return channels().map { it to latest[it.channelId] }
            .sortedByDescending { parseInstant(it.second)?.toEpochMilliseconds() ?: 0L }
    }

    /** Per-creator performance of buy calls, computed by the creator_scorecard view. */
    suspend fun creatorScorecard(): List<ScorecardEntry> = Supabase.select("creator_scorecard", "select=*")

    /**
     * The same scores for buy calls made in the last [days]. The view only covers all time;
     * a short period needs few enough prices to work out here.
     */
    suspend fun creatorScorecard(days: Int): List<ScorecardEntry> = coroutineScope {
        val since = Clock.System.now().toLocalDateTime(TimeZone.UTC).date.minus(days, DateTimeUnit.DAY)
        val calls: List<Mention> = Supabase.select(
            "mentions",
            "select=*,$MENTION_EMBED_INNER&video.published_at=gte.$since" +
                "&instrument_type=eq.stock&resolved_symbol=not.is.null&action=in.(buy,future_opportunity,wait_for_dip)" +
                "&order=created_at.desc&limit=1000"
        )
        val prices = calls.mapNotNull { it.resolvedSymbol }.distinct().chunked(900 / days).map { chunk ->
            async {
                Supabase.select<PricePoint>(
                    "price_points", "symbol=${inList(chunk)}&price_date=gte.$since&select=symbol,price_date,close&order=price_date.asc"
                )
            }
        }.awaitAll().flatten().groupBy { it.symbol }
        val nifty = priceHistory(NIFTY, since.toString())
        withContext(Dispatchers.Default) { scoreCalls(calls, prices, nifty) }
    }

    suspend fun creatorPage(channelId: String): CreatorPage = coroutineScope {
        val score = async {
            Supabase.select<ScorecardEntry>("creator_scorecard", "channel_id=eq.$channelId&select=*").firstOrNull()
        }
        val videos: List<Video> =
            Supabase.select("videos", "channel_id=eq.$channelId&select=*&order=published_at.desc&limit=60")
        val mentions = if (videos.isEmpty()) emptyList() else Supabase.select<Mention>(
            "mentions", "video_id=${inList(videos.map { it.videoId })}&select=*,$MENTION_EMBED"
        ).latestFirst()
        CreatorPage(mentions, videos, score.await())
    }

    suspend fun video(videoId: String): Video? =
        Supabase.select<Video>("videos", "video_id=eq.$videoId&select=*&limit=1").firstOrNull()

    suspend fun mentionsForVideo(videoId: String): List<Mention> =
        Supabase.select("mentions", "video_id=eq.$videoId&select=*,$MENTION_EMBED")

    private fun List<Mention>.latestFirst(): List<Mention> =
        sortedByDescending { it.video?.publishedMs ?: 0L }
}

/**
 * Best match first, one row per company. NSE listings win over the same company on
 * BSE, and a BSE letter code wins over its number.
 */
fun rankInstruments(term: String, found: List<InstrumentName>): List<InstrumentName> {
    val t = term.lowercase()
    fun code(i: InstrumentName) = i.symbol.substringAfter(":").lowercase()
    fun rank(i: InstrumentName) = when {
        code(i) == t -> 0
        i.name.lowercase().startsWith(t) -> 1
        code(i).startsWith(t) -> 2
        else -> 3
    }
    return found
        .sortedWith(compareBy({ ":" in it.symbol }, { code(it).all(Char::isDigit) }))
        .distinctBy { it.name.lowercase().filter(Char::isLetterOrDigit).removeSuffix("limited").removeSuffix("ltd") }
        .sortedWith(compareBy({ rank(it) }, { it.name.length }))
        .take(30)
}

private val GENERIC_INSTRUMENT_MENTIONS = setOf(
    "etf", "etfs", "index fund", "mutual fund", "mutual funds", "sip",
    "stock market", "active etfs", "passive funds", "global etfs",
)

/** Pure: group mentions into a cross-creator consensus (call after date-filtering). */
fun buildConsensus(mentions: List<Mention>): List<ConsensusItem> =
    mentions
        .filter {
            !it.rawMention.isNullOrBlank() &&
                it.rawMention.trim().lowercase() !in GENERIC_INSTRUMENT_MENTIONS &&
                it.source != "description" &&
                (it.confidence == null || it.confidence >= 0.55)
        }
        .groupBy { (it.resolvedSymbol ?: it.rawMention!!).trim() to it.instrumentType }
        .map { (key, ms) ->
            val creatorMentions = ms.groupBy {
                it.video?.channelId ?: "video:${it.videoId}"
            }.values.mapNotNull { creatorRows ->
                creatorRows.maxWithOrNull(
                    compareBy<Mention> { it.confidence ?: 0.0 }
                        .thenBy { it.conviction ?: 0 }
                        .thenBy {
                            it.video?.publishedMs ?: 0L
                        }
                )
            }
            val convictions = creatorMentions.mapNotNull { it.conviction }
            val newestFirst = creatorMentions.sortedByDescending {
                it.video?.publishedMs ?: 0L
            }
            val backing = newestFirst.filter { stanceOf(it.action) == Stance.BUY }
            ConsensusItem(
                name = key.first,
                instrumentType = key.second,
                channels = creatorMentions.size,
                mentions = ms.size,
                avgConviction = if (convictions.isEmpty()) 0.0 else convictions.average(),
                topConviction = convictions.maxOrNull() ?: 0,
                actionCounts = creatorMentions.mapNotNull { it.action }.groupingBy { it }.eachCount(),
                sampleNote = newestFirst.firstOrNull()?.note,
                latestMs = ms.maxOf { it.video?.publishedMs ?: 0L },
                rawName = ms.mapNotNull { it.rawMention?.trim() }.groupingBy { it }.eachCount()
                    .maxByOrNull { it.value }?.key ?: key.first,
                backers = backing.mapNotNull { it.video?.channel?.name },
                backerNote = backing.firstNotNullOfOrNull { it.note?.takeIf(String::isNotBlank) },
            )
        }
        .sortedWith(compareByDescending<ConsensusItem> { it.channels }
            .thenByDescending { it.avgConviction })
