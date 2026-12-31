package com.sangam

import com.sangam.data.*
import com.sangam.model.*
import com.sangam.util.*
import kotlinx.datetime.LocalDate
import kotlin.test.*

class PresentationRulesTest {
    @Test fun moneyUsesIndianGroupingAndDollarsForUsStocks() {
        assertEquals("₹29.91", money(29.91))
        assertEquals("₹7,226.50", money(7226.5, "POLYCAB"))
        assertEquals("₹12,34,567.00", money(1234567.0))
        assertEquals("$1,234,567.80", money(1234567.8, "NASDAQ:NVDA"))
        assertEquals("₹1,000.00", money(999.999))
        assertEquals("25,078.65", money(25078.65, NIFTY))
    }

    @Test fun percentAndNames() {
        assertEquals("2.9%", percent(-2.94))
        assertEquals("0.0%", percent(0.04))
        assertEquals("Polycab India", shortCompanyName("Polycab India Limited"))
        assertEquals("Aegis Logistics", shortCompanyName("Aegis Logistics Ltd."))
        assertEquals("531406, BSE", tickerLabel("BSE:531406"))
        assertEquals("RRKABEL, NSE", tickerLabel("RRKABEL"))
    }

    @Test fun verdictsAreWrittenInPlainWords() {
        assertEquals("2 of 3 say buy", votesOf(mapOf("buy" to 1, "wait_for_dip" to 1, "neutral" to 1)).verdict())
        assertEquals("Split: 1 buy, 1 sell", votesOf(mapOf("buy" to 1, "sell" to 1, "hold" to 1)).verdict())
        assertEquals("1 creator says sell", votesOf(mapOf("sell" to 1)).verdict())
        assertEquals("1 creator, neutral", votesOf(mapOf("hold" to 1)).verdict())
        assertEquals("4 creators, all neutral", votesOf(mapOf("neutral" to 3, "radar" to 1)).verdict())
    }

    private fun item(name: String, conviction: Double, vararg actions: Pair<String, Int>) =
        ConsensusItem(name, "stock", actions.sumOf { it.second }, 1, conviction, 5, mapOf(*actions), null)

    @Test fun bestPicksRankByNetBuyersThenShareAndDropNetSellers() {
        val picks = bestPicks(listOf(
            item("ONE_LOUD_VOICE", 5.0, "buy" to 1),
            item("HALF", 3.0, "buy" to 2, "neutral" to 2),
            item("MOST", 3.0, "buy" to 2, "neutral" to 1),
            item("MORE_SELLERS", 5.0, "buy" to 1, "sell" to 2),
            item("NO_VIEW", 5.0, "neutral" to 4),
            item("DISCUSSED", 2.0, "buy" to 1, "radar" to 1),
        ))
        assertEquals(listOf("MOST", "HALF", "DISCUSSED", "ONE_LOUD_VOICE"), picks.map { it.name })
    }

    @Test fun periodScoresUseFirstCloseOnOrAfterTheCall() {
        fun call(day: String, symbol: String, action: String = "buy", source: String = "transcript", confidence: Double? = 0.9) = Mention(
            videoId = day, resolvedSymbol = symbol, action = action, source = source, confidence = confidence,
            video = MentionVideo(publishedAt = "${day}T10:00:00+00:00", channelId = "c1", channel = MentionChannel(name = "Creator")),
        )
        val prices = mapOf(
            "UP" to listOf(PricePoint("UP", "2026-12-14", 100.0), PricePoint("UP", "2026-12-22", 110.0)),
            "DOWN" to listOf(PricePoint("DOWN", "2026-12-18", 200.0), PricePoint("DOWN", "2026-12-22", 180.0)),
        )
        val nifty = listOf("2026-12-11" to 90.0, "2026-12-14" to 100.0, "2026-12-17" to 111.1111111111, "2026-12-22" to 110.0)
            .map { (day, close) -> PricePoint(NIFTY, day, close) }
        val score = scoreCalls(listOf(
            call("2026-12-12", "UP"),                  // a Saturday, so Monday's close counts
            call("2026-12-18", "DOWN", "wait_for_dip"),
            call("2026-12-18", "DOWN", "sell"),
            call("2026-12-18", "DOWN", source = "description"),
            call("2026-12-18", "DOWN", confidence = 0.4),
            call("2026-12-18", "NO_PRICE"),
        ), prices, nifty).single()
        assertEquals(2, score.sampleSize)
        assertEquals(0.0, score.avgReturnPct!!, 1e-9)
        assertEquals(50.0, score.hitRatePct)
        // UP is measured from the 14th and DOWN from the 18th, so the Nifty is too: +10% and -1%.
        assertEquals(4.5, score.avgNiftyPct!!, 1e-9)
        assertEquals(-4.5, score.aheadOfNifty!!, 1e-9)
        assertEquals(0.0, score.beatNiftyPct)
    }

    @Test fun searchPrefersNseThenLetterCodeAndShowsEachCompanyOnce() {
        val found = listOf(
            InstrumentName("BSE:500510", "Larsen & Toubro Limited"),
            InstrumentName("BSE:LT", "Larsen & Toubro Limited"),
            InstrumentName("LT", "Larsen & Toubro Limited"),
            InstrumentName("BSE:531406", "ANS Limited"),
            InstrumentName("BSE:ANSINDUS", "ANS Limited"),
        )
        assertEquals(listOf("LT"), rankInstruments("larsen", found.take(3)).map { it.symbol })
        assertEquals(listOf("BSE:ANSINDUS"), rankInstruments("ans", found.drop(3)).map { it.symbol })
        assertEquals(listOf("BSE:531406"), rankInstruments("531406", found.subList(3, 4)).map { it.symbol })
    }

    private val today = LocalDate(2026, 12, 30)
    private fun ipo(open: LocalDate, close: LocalDate, listing: LocalDate, price: Double? = null, gmp: Double? = null) =
        Ipo("x", "X", priceHigh = 100.0, openDate = open, closeDate = close, listingDate = listing, listingPrice = price, gmpAvg = gmp)

    @Test fun ipoTimingNamesTheNextDate() {
        val listing = LocalDate(2027, 1, 4)
        assertEquals("Closes today", ipo(LocalDate(2026, 12, 28), today, listing).timing(today))
        assertEquals("Opens tomorrow", ipo(LocalDate(2026, 12, 31), LocalDate(2027, 1, 2), listing).timing(today))
        assertEquals("Lists tomorrow", ipo(LocalDate(2026, 12, 22), LocalDate(2026, 12, 24), LocalDate(2026, 12, 31)).timing(today))
        assertEquals("Closed, listing due", ipo(LocalDate(2026, 12, 20), LocalDate(2026, 12, 22), LocalDate(2026, 12, 28)).timing(today))
        assertEquals(IpoPhase.LISTED, ipo(LocalDate(2026, 12, 20), LocalDate(2026, 12, 22), today, price = 90.0).phase(today))
    }

    @Test fun gmpRecordSplitsStrongFromWeak() {
        fun listed(gmp: Double?, price: Double) = ipo(today, today, today, price, gmp)
        val record = gmpRecord(listOf(listed(10.0, 120.0), listed(40.0, 99.0), listed(0.0, 100.0), listed(3.0, 101.0), listed(null, 150.0)))
        assertEquals(GmpRecord(strongUp = 1, strong = 2, weakUp = 1, weak = 2), record)
    }

    @Test fun ipoVotesCountEachCreatorOnce() {
        fun said(channel: String, action: String, conviction: Int) =
            Mention(videoId = "v", action = action, conviction = conviction, video = MentionVideo(channelId = channel))
        val votes = ipoVotes(listOf(said("a", "neutral", 1), said("a", "buy", 4), said("b", "sell", 3), said("c", "wait_for_dip", 5)))
        assertEquals("Split: 1 apply, 1 avoid", votes.verdict("apply", "avoid"))
        assertEquals(1, votes.neutral)
    }
}
