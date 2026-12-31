package com.sangam

import com.sangam.alerts.*
import com.sangam.model.*
import com.sangam.ui.Screen
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlin.test.*

class AlertRulesTest {
    private val turnedOn = Instant.parse("2026-12-29T00:00:00Z")
    private val now = Instant.parse("2026-12-30T04:00:00Z") // 9:30 am in India
    private val today = LocalDate(2026, 12, 30)
    private val tomorrow = LocalDate(2026, 12, 31)

    private fun ipo(id: String, close: LocalDate, gmp: Double?) =
        Ipo(id, id.uppercase(), segment = "sme", priceHigh = 100.0, openDate = LocalDate(2026, 12, 28), closeDate = close, gmpAvg = gmp)

    private fun said(symbol: String, creator: String, action: String = "buy", at: String = "2026-12-29T10:00:00Z", video: String = "$symbol-$creator") = Mention(
        videoId = video, rawMention = symbol.lowercase(), resolvedSymbol = symbol, instrumentType = "stock", action = action,
        confidence = 0.9, note = "Reason", source = "transcript", createdAt = at,
        video = MentionVideo(publishedAt = at, channelId = creator, channel = MentionChannel(name = creator)),
    )

    private fun find(
        kind: AlertKind, mentions: List<Mention> = emptyList(), ipos: List<Ipo> = emptyList(), radar: List<WatchlistItem> = emptyList(),
        seen: Set<String> = emptySet(), at: Instant = now,
    ) = findAlerts(AlertData(mentions, ipos, radar, mapOf("HFCL" to "HFCL Company")), mapOf(kind to turnedOn), seen, at).singleOrNull()

    @Test fun ipoAlertNeedsStrongGmpAndACloseDeadline() {
        val alert = find(AlertKind.IPO_CLOSING, ipos = listOf(
            ipo("good", tomorrow, 50.0), ipo("weak", today, 9.0), ipo("later", LocalDate(2027, 1, 1), 50.0), ipo("unknown", today, null),
        ))!!
        assertEquals("GOOD IPO closes tomorrow", alert.title)
        assertEquals("GMP ₹50 (50.0%), SME. GMP is unofficial.", alert.lines.single())
        assertEquals(Screen.IpoDetail("good", "GOOD"), alert.opens)
        assertNull(find(AlertKind.IPO_CLOSING, ipos = listOf(ipo("good", tomorrow, 50.0)), seen = alert.keys))
    }

    @Test fun ipoAlertStopsAtTheCutOffOnTheLastDay() {
        val closing = listOf(ipo("good", today, 50.0))
        assertEquals("GOOD IPO closes today", find(AlertKind.IPO_CLOSING, ipos = closing)?.title)
        assertNull(find(AlertKind.IPO_CLOSING, ipos = closing, at = Instant.parse("2026-12-30T11:30:00Z"))) // 5 pm in India
    }

    @Test fun severalIposShareOneAlert() {
        val alert = find(AlertKind.IPO_CLOSING, ipos = listOf(ipo("a", today, 20.0), ipo("b", tomorrow, 40.0)))!!
        assertEquals("2 IPOs close soon", alert.title)
        assertEquals(listOf("B closes tomorrow, GMP ₹40 (40.0%)", "A closes today, GMP ₹20 (20.0%)"), alert.lines)
        assertEquals(Screen.Ipos, alert.opens)
    }

    @Test fun agreementNeedsTwoCreatorsNetOfSellers() {
        assertNull(find(AlertKind.BACKED, listOf(said("HFCL", "A"), said("HFCL", "A", video = "second"))))
        assertNull(find(AlertKind.BACKED, listOf(said("HFCL", "A"), said("HFCL", "B"), said("HFCL", "C", "sell"))))
        val alert = find(AlertKind.BACKED, listOf(said("HFCL", "A"), said("HFCL", "B", "wait_for_dip"), said("TCS", "A")))!!
        assertEquals("2 creators back HFCL Company", alert.title)
        assertEquals(Screen.StockDetail("HFCL", "HFCL Company"), alert.opens)
    }

    @Test fun agreementIsReportedAgainOnlyWhenItGrows() {
        val two = listOf(said("HFCL", "A"), said("HFCL", "B"))
        val seen = find(AlertKind.BACKED, two)!!.keys
        assertNull(find(AlertKind.BACKED, two, seen = seen))
        assertEquals("3 creators back HFCL Company", find(AlertKind.BACKED, two + said("HFCL", "C"), seen = seen)?.title)
    }

    @Test fun nothingFromBeforeAlertsWereTurnedOn() {
        val old = "2026-12-28T10:00:00Z"
        assertNull(find(AlertKind.BACKED, listOf(said("HFCL", "A", at = old), said("HFCL", "B", at = old))))
        assertNull(find(AlertKind.RADAR, listOf(said("HFCL", "A", at = old)), radar = listOf(WatchlistItem(1, "HFCL", "2026-12-01T00:00:00Z"))))
        assertEquals("2 creators back HFCL Company", find(AlertKind.BACKED, listOf(said("HFCL", "A", at = old), said("HFCL", "B")))?.title)
    }

    @Test fun radarAlertsCoverOnlyWatchedStocksAfterTheyWereAdded() {
        val radar = listOf(WatchlistItem(1, "HFCL", "2026-12-01T00:00:00Z"), WatchlistItem(2, "TCS", "2026-12-29T12:00:00Z"))
        val alert = find(AlertKind.RADAR, listOf(said("HFCL", "A", "radar"), said("TCS", "A"), said("INFY", "A")), radar = radar)!!
        assertEquals("HFCL Company came up", alert.title)
        assertEquals(listOf("A, watch: Reason"), alert.lines)
        // The video is read again and its mentions get new ids: still the same news.
        assertNull(find(AlertKind.RADAR, listOf(said("HFCL", "A", "buy")), radar = radar, seen = alert.keys))
        val both = find(AlertKind.RADAR, listOf(said("HFCL", "A"), said("TCS", "B", at = "2026-12-29T13:00:00Z")), radar = radar)!!
        assertEquals("2 stocks on your radar came up", both.title)
        assertEquals(listOf("HFCL Company: A", "tcs: B"), both.lines)
    }

    @Test fun kindsThatAreOffStayQuiet() {
        val data = AlertData(listOf(said("HFCL", "A"), said("HFCL", "B")), listOf(ipo("good", today, 50.0)), listOf(WatchlistItem(1, "HFCL")), emptyMap())
        assertEquals(emptyList(), findAlerts(data, emptyMap(), emptySet(), now))
        assertEquals(3, findAlerts(data, AlertKind.entries.associateWith { turnedOn }, emptySet(), now).size)
    }

    @Test fun alertLinksLeadBackToTheSameScreen() {
        listOf(Screen.StockDetail("BSE:531406", "ANS"), Screen.IpoDetail("x", "X"), Screen.Ipos, Screen.Radar, Screen.Today, Screen.Alerts)
            .forEach { assertEquals(it, it.toLink().toScreen()) }
        assertNull(AlertLink("unknown").toScreen())
    }
}
