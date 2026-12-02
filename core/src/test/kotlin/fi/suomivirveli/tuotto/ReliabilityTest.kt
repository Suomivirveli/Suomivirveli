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

    @Test fun levelFollowsEpsForecastDirection() {
        val inderes = AnalystEstimate("Inderes", 25.0, "Lisää", mapOf(2026 to 1.2, 2027 to 1.4, 2028 to 1.5), mapOf(2027 to 0.9), "2026-11-06")
        fun lvl(f: Fundamentals, ests: List<AnalystEstimate> = listOf(inderes)) =
            Reliability.of(ReturnModel.analyze(Holding("k", "K", "K"), f, estimates = ests, today = today), today).level
        val base = Fundamentals("K", price = 25.0, currency = "EUR", analystCount = 15, estimateCurrency = "EUR")
        // laaja konsensus mutta ennuste laskee -> Matala (UPM -11 %, L&T -7,2 %, pienikin lasku)
        assertEquals(Reliability.Level.LOW, lvl(base.copy(epsNextYearNow = 1.62, epsNextYear90d = 1.82)))
        assertEquals(Reliability.Level.LOW, lvl(base.copy(epsNextYearNow = 0.995, epsNextYear90d = 1.0)))
        // nousee -> Korkea (myös yhdellä analyytikolla)
        assertEquals(Reliability.Level.HIGH, lvl(base.copy(analystCount = 1, epsNextYearNow = 1.43, epsNextYear90d = 1.30)))
        // ei 90 pv tietoa -> ennusteiden polku: 2027e 1,4 > 2026e 1,2 -> Korkea; laskeva polku -> Matala
        assertEquals(Reliability.Level.HIGH, lvl(base))
        assertEquals(Reliability.Level.LOW, lvl(base, listOf(inderes.copy(eps = mapOf(2026 to 1.2, 2027 to 1.0)))))
        // ei mitään suuntatietoa eikä ennusteita -> Matala (pisteet)
        assertEquals(Reliability.Level.LOW, lvl(Fundamentals("X", price = 10.0), emptyList()))
    }

    @Test fun reasonsStillListed() {
        val old = AnalystEstimate("Inderes", 25.0, "Lisää", mapOf(2026 to 1.2, 2027 to 2.0), mapOf(2027 to 0.9), "2026-05-01")
        val f = Fundamentals("K", price = 25.0, currency = "EUR", analystCount = 2, epsNextYearNow = 1.43, epsNextYear90d = 1.30, estimateCurrency = "EUR")
        val r = Reliability.of(ReturnModel.analyze(Holding("k", "K", "K"), f, estimates = listOf(old), today = today), today)
        assertEquals(Reliability.Level.HIGH, r.level)
        assertTrue(r.reasons.any { it.contains("noussut") })
        assertTrue(r.reasons.any { it.contains("päivää vanha") } && r.reasons.any { it.contains("eroavat") }, r.reasons.toString())
    }

    @Test fun wrongInderesCompanyIsRejected() {
        val norm = CurrencyNormalizer { _, _ -> null }
        val f = Fundamentals("LASTIK.HE", price = 6.35, currency = "EUR")
        assertTrue(!norm.sameCompany(AnalystEstimate("Inderes", 2.5, null, emptyMap(), emptyMap(), null, lastPrice = 1.956, currency = "EUR"), f))
        assertTrue(norm.sameCompany(AnalystEstimate("Inderes", 8.1, null, emptyMap(), emptyMap(), null, lastPrice = 6.30, currency = "EUR"), f))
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
}
