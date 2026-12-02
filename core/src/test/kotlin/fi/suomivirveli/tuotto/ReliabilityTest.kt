// Copyright (c) 2026 Rauno Asp. All rights reserved.
package fi.suomivirveli.tuotto

import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ReliabilityTest {
    private val today = LocalDate.of(2026, 12, 1)

    @Test fun estimateCutsWarn() {
        val f = Fundamentals("T", price = 6.0, epsNextYearNow = 0.70, epsNextYear90d = 0.80, revisionsUp30 = 0, revisionsDown30 = 3)
        val r = ReturnModel.risks(f)
        assertTrue(r.any { it.severity == Severity.MEDIUM && it.reason.contains("laskettu -12,5 %") }, r.toString())
        assertTrue(ReturnModel.risks(f.copy(epsNextYear90d = 0.95)).any { it.severity == Severity.HIGH })
        assertTrue(ReturnModel.risks(f.copy(epsNextYear90d = 0.74)).isEmpty())   // -5 % ei varoitusta
    }

    @Test fun reliabilityLevels() {
        val inderes = AnalystEstimate("Inderes", 25.0, "Lisää", mapOf(2026 to 1.2, 2027 to 1.4, 2028 to 1.5), mapOf(2027 to 0.9), "2026-11-06")
        val f = Fundamentals("K", price = 25.0, currency = "EUR", analystCount = 6, epsNextYearNow = 1.43, epsNextYear90d = 1.30, estimateCurrency = "EUR")
        val high = Reliability.of(ReturnModel.analyze(Holding("k", "K", "K"), f, estimates = listOf(inderes), today = today), today)
        assertEquals(Reliability.Level.HIGH, high.level)
        assertTrue(high.reasons.any { it.contains("samansuuntaiset") })

        // yksi analyytikko, ei Inderesiä, kasvu katossa -> matala
        val thin = Fundamentals("X", price = 10.0, analystCount = 1, forwardPe = 8.0, growthNextYear = 0.6)
        assertEquals(Reliability.Level.LOW, Reliability.of(ReturnModel.analyze(Holding("x", "X", "X"), thin), today).level)

        // vanha Inderes-ennuste ja iso ero konsensukseen laskee
        val old = inderes.copy(date = "2026-05-01", eps = mapOf(2027 to 2.0))
        val r = Reliability.of(ReturnModel.analyze(Holding("k", "K", "K"), f.copy(analystCount = 2), estimates = listOf(old), today = today), today)
        assertTrue(r.reasons.any { it.contains("päivää vanha") } && r.reasons.any { it.contains("eroavat") }, r.reasons.toString())
    }

    @Test fun parsesEarningsTrend() {
        val body = """{"quoteSummary":{"result":[{"price":{"regularMarketPrice":{"raw":6.0}},"earningsTrend":{"trend":[
          {"period":"0y","revenueEstimate":{"avg":{"raw":1.8E9}}},
          {"period":"+1y","growth":{"raw":0.33},"epsTrend":{"current":{"raw":0.74},"30daysAgo":{"raw":0.78},"90daysAgo":{"raw":0.787},"epsTrendCurrency":"EUR"},
           "epsRevisions":{"upLast30days":{"raw":1},"downLast30days":{"raw":2}},"earningsEstimate":{"numberOfAnalysts":{"raw":4}},
           "revenueEstimate":{"avg":{"raw":1.87E9},"numberOfAnalysts":{"raw":4}}}]}}]}}"""
        val f = YahooClient().parseQuoteSummary("TOKMAN.HE", body)!!
        assertEquals(0.74, f.epsNextYearNow); assertEquals(0.787, f.epsNextYear90d); assertEquals(2, f.revisionsDown30)
        assertEquals(4, f.epsAnalysts); assertEquals(1.87e9, f.revenueEstimateNextYear); assertEquals("EUR", f.estimateCurrency)
        assertTrue(f.epsRevision90d!! < -0.05)
    }
    @Test fun wrongInderesCompanyIsRejected() {
        val norm = CurrencyNormalizer { _, _ -> null }
        val f = Fundamentals("LASTIK.HE", price = 6.35, currency = "EUR")
        assertTrue(!norm.sameCompany(AnalystEstimate("Inderes", 2.5, null, emptyMap(), emptyMap(), null, lastPrice = 1.956, currency = "EUR"), f))
        assertTrue(norm.sameCompany(AnalystEstimate("Inderes", 8.1, null, emptyMap(), emptyMap(), null, lastPrice = 6.30, currency = "EUR"), f))
    }

    @Test fun epsTrendFiveWords() {
        val inderes = AnalystEstimate("Inderes", 25.0, "Lisää", mapOf(2026 to 1.2, 2027 to 1.4), mapOf(2027 to 0.9), "2026-11-06")
        fun tr(f: Fundamentals, ests: List<AnalystEstimate> = listOf(inderes)) =
            EpsTrend.of(ReturnModel.analyze(Holding("k", "K", "K"), f, estimates = ests, today = today), today).level
        val base = Fundamentals("K", price = 25.0, currency = "EUR")
        fun rev(x: Double) = base.copy(epsNextYearNow = 1.0 * (1 + x), epsNextYear90d = 1.0)
        assertEquals(EpsTrend.Level.STRONG_UP, tr(rev(0.166)))
        assertEquals(EpsTrend.Level.UP, tr(rev(0.069)))
        assertEquals(EpsTrend.Level.NEUTRAL, tr(rev(-0.005)))
        assertEquals(EpsTrend.Level.DOWN, tr(rev(-0.072)))
        assertEquals(EpsTrend.Level.STRONG_DOWN, tr(rev(-0.111)))
        assertEquals(EpsTrend.Level.STRONG_UP, tr(rev(0.0997)))        // näytetään +10,0 % -> vahvasti nouseva
        assertEquals(EpsTrend.Level.STRONG_UP, tr(base))              // ei 90 pv: 1,4/1,2 = +16,7 %
        assertEquals(EpsTrend.Level.UNKNOWN, tr(Fundamentals("X", price = 10.0), emptyList()))
    }

    @Test fun trendDoesNotChangeReliability() {
        // EPS-trendi on erillinen tieto: luotettavuus lasketaan kuten ennenkin (v2.3)
        val inderes = AnalystEstimate("Inderes", 8.1, "Osta", mapOf(2026 to 0.68, 2027 to 0.80, 2028 to 0.83), mapOf(2027 to 0.45), "2026-11-20")
        val f = Fundamentals("LASTIK.HE", price = 6.35, currency = "EUR", analystCount = 3,
            epsNextYearNow = 0.79, epsNextYear90d = 0.79 / (1 - 0.072), estimateCurrency = "EUR")
        val a = ReturnModel.analyze(Holding("l", "L&T", "LASTIK.HE"), f, estimates = listOf(inderes), today = today)
        assertEquals(Reliability.Level.HIGH, Reliability.of(a, today).level)
        assertEquals(EpsTrend.Level.DOWN, EpsTrend.of(a, today).level)
    }

}
