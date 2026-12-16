// Copyright (c) 2026 Rauno Asp. All rights reserved.
package fi.suomivirveli.tuotto

import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CurrencyTest {
    private val norm = CurrencyNormalizer { from, to -> if (from == "SEK" && to == "EUR") 0.0886 else null }

    // Telia: Inderes SEK, Helsingin kurssi EUR
    private val telia = AnalystEstimate("Inderes", 43.0, "Vähennä", mapOf(2026 to 2.47, 2027 to 2.63, 2028 to 2.69, 2029 to 2.82),
        mapOf(2026 to 2.10, 2027 to 2.15), "2026-11-01", lastPrice = 50.98, currency = "SEK")

    @Test fun convertsInderesSekToEur() {
        val e = norm.estimate(telia, "EUR")!!
        assertEquals(43.0 * 0.0886, e.targetPrice!!, 1e-9)
        assertEquals(2.63 * 0.0886, e.eps[2027]!!, 1e-9)
        assertEquals("SEK", e.convertedFrom)
        assertEquals("EUR", e.currency)
    }

    @Test fun teliaUpsideIsSaneAfterConversion() {
        val f = Fundamentals("TELIA1.HE", price = 4.544, currency = "EUR", financialCurrency = "SEK", dividendYield = 0.04)
        val wrong = ReturnModel.expectedReturn(Holding("t", "Telia", "TELIA1.HE"), f, estimates = listOf(telia), today = LocalDate.of(2026, 11, 29))
        assertTrue(wrong.analystReturn!! > 5.0)   // ilman muunnosta ~ +850 %
        val ok = ReturnModel.expectedReturn(Holding("t", "Telia", "TELIA1.HE"), f,
            estimates = listOf(norm.estimate(telia, "EUR")!!), today = LocalDate.of(2026, 11, 29))
        assertTrue(ok.analystReturn!! in -0.3..0.3, "anal=${ok.analystReturn}")
        assertTrue(ok.forwardPe!! in 15.0..25.0, "pe=${ok.forwardPe}")
    }

    @Test fun handlesPenceAndPounds() {
        // Lontoo: kurssi penneinä (GBp), EPS puntina (GBP) – dotdigital-tapaus
        val y = object { fun rate(f: String, t: String): Double? {
            val (fm, ff) = YahooClient.majorUnit(f); val (tm, tf) = YahooClient.majorUnit(t)
            val major = if (fm == tm) 1.0 else null ?: return null
            return major * tf / ff
        } }
        val n = CurrencyNormalizer(y::rate)
        val f = Fundamentals("DOTD.L", price = 54.6, currency = "GBp", financialCurrency = "GBP", forwardEps = 0.061, forwardPe = 895.0)
        val fixed = n.fundamentals(f)
        assertEquals(6.1, fixed.forwardEps!!, 1e-9)
        assertEquals(54.6 / 6.1, fixed.forwardPe!!, 1e-6)
        assertEquals(100.0, y.rate("GBP", "GBp")!!, 1e-9)
        assertEquals(0.01, y.rate("GBp", "GBP")!!, 1e-12)
    }

    @Test fun dropsEstimateWhenNoFxRate() {
        assertNull(norm.estimate(telia.copy(currency = "NOK"), "EUR"))
        assertEquals(telia, norm.estimate(telia, "SEK"))      // sama valuutta -> ennallaan
        assertEquals(telia, norm.estimate(telia, null))
    }

    @Test fun fixesYahooTargetInWrongCurrency() {
        val f = Fundamentals("TELIA1.HE", price = 4.544, currency = "EUR", financialCurrency = "SEK",
            targetMeanPrice = 49.0, forwardEps = 1.95, forwardPe = 2.3)
        val n = norm.fundamentals(f)
        assertEquals(49.0 * 0.0886, n.targetMeanPrice!!, 1e-9)
        assertEquals(1.95 * 0.0886, n.forwardEps!!, 1e-9)
        assertEquals(4.544 / (1.95 * 0.0886), n.forwardPe!!, 1e-6)
        // jo oikeassa valuutassa olevaan ei kosketa
        val good = f.copy(targetMeanPrice = 4.4, forwardEps = 0.17, forwardPe = 26.7)
        assertEquals(good, norm.fundamentals(good))
    }
}

class KeyFiguresTest {
    private val norm = CurrencyNormalizer { from, to -> if (from == "SEK" && to == "EUR") 0.0886 else null }

    @Test fun priceToBookComputedInQuoteCurrency() {
        // Telia Helsinki: Yahoon P/B 0,34 on väärä (EUR-kurssi / SEK-pääoma)
        val f = Fundamentals("TELIA1.HE", price = 4.554, currency = "EUR", financialCurrency = "SEK",
            bookValuePerShare = 13.412, priceToBook = 0.3395, returnOnEquity = 0.10375, trailingPe = 37.9)
        val n = norm.fundamentals(f)
        assertEquals(4.554 / (13.412 * 0.0886), n.priceToBook!!, 1e-9)
        assertTrue(n.priceToBook!! in 3.5..4.0)
        // samassa valuutassa P/B = kurssi / pääoma
        val nda = norm.fundamentals(Fundamentals("NDA", price = 16.285, currency = "EUR", financialCurrency = "EUR", bookValuePerShare = 9.225))
        assertEquals(16.285 / 9.225, nda.priceToBook!!, 1e-9)
    }

    @Test fun priceToBookWhenYahooAlreadyConverted() {
        // Höegh Autoliners (Oslo): raportointi USD, mutta Yahoon pääoma/osake on jo NOK:na -> EI muunneta
        val nokUsd = CurrencyNormalizer { from, to -> if (from == "USD" && to == "NOK") 9.8 else null }
        val f = Fundamentals("HAUTO.OL", price = 161.8, currency = "NOK", financialCurrency = "USD",
            bookValuePerShare = 69.4248, returnOnEquity = 0.27338, trailingPe = 8.7)
        val pb = nokUsd.fundamentals(f).priceToBook!!
        assertEquals(161.8 / 69.4248, pb, 1e-9)          // 2,33 – ei 0,24
        // ei tarkistusmahdollisuutta (ei P/E:tä) ja valuutta epäselvä -> ei arvata
        assertNull(nokUsd.fundamentals(f.copy(trailingPe = null)).priceToBook)
    }

    @Test fun keyFiguresPreferForwardRoe() {
        val f = Fundamentals("K", price = 25.0, currency = "EUR", priceToBook = 3.5, returnOnEquity = 0.159, forwardPe = 17.0)
        val est = AnalystEstimate("Inderes", 25.0, "Vähennä", mapOf(2026 to 1.2), mapOf(2026 to 0.9), null,
            bookValuePerShare = 8.18, roe = 0.150)
        val a = ReturnModel.analyze(Holding("k", "Kesko", "KESKOB.HE"), f, estimates = listOf(est))
        val k = KeyFigures.of(a)
        // P/B ennusteesta: Inderesin ennustevuoden oma pääoma, ei Yahoon toteutunutta 3,5
        assertEquals(25.0 / 8.18, k.priceToBook!!, 1e-9)
        assertTrue(k.pbForward)
        assertEquals(0.150, k.roe)
        assertTrue(k.roeForward)
        // ilman Yahoon P/B:tä sama Inderesin pääoma
        val k2 = KeyFigures.of(ReturnModel.analyze(Holding("k", "Kesko", "KESKOB.HE"), f.copy(priceToBook = null), estimates = listOf(est)))
        assertEquals(25.0 / 8.18, k2.priceToBook!!, 1e-9)
    }
}

class GrowthFiguresTest {
    @Test fun epsPegRevenueEbitFromInderes() {
        val today = java.time.LocalDate.of(2026, 12, 1)
        val est = AnalystEstimate("Inderes", 25.0, "Vähennä",
            eps = mapOf(2026 to 1.156, 2027 to 1.4915, 2028 to 1.642, 2029 to 1.7076),
            dps = mapOf(2027 to 1.1155), date = null,
            revenue = mapOf(2026 to 13.567e9, 2027 to 16.2785e9), ebit = mapOf(2026 to 726e6, 2027 to 918.1e6), reportCurrency = "EUR")
        val f = Fundamentals("KESKOB.HE", price = 25.28, currency = "EUR")
        val a = ReturnModel.analyze(Holding("k", "Kesko", "KESKOB.HE"), f, estimates = listOf(est), today = today)
        val k = KeyFigures.of(a, today)
        assertEquals(2027, k.revenueYear)
        assertEquals(16.2785e9, k.revenue!!, 1.0)
        assertEquals(16.2785 / 13.567 - 1, k.revenueGrowth!!, 1e-6)
        assertEquals(918.1e6 / 16.2785e9, k.ebitMargin!!, 1e-9)
        assertTrue(k.eps!! in 1.45..1.50)
        // PEG = P/E / (3 v kasvu %): kasvu 2027->2029 ≈ 7 %
        assertTrue(k.peg!! in 2.0..3.0, "peg=${k.peg}")
        assertEquals("16,3 mrd EUR", KeyFigures.money(16.2785e9, "EUR"))
    }

    @Test fun yahooFallbacks() {
        val f = Fundamentals("NVDA", price = 150.0, currency = "USD", financialCurrency = "USD", forwardPe = 9.0, forwardEps = 16.6,
            trailingEps = 9.38, growthNextYear = 0.72, totalRevenue = 2.0e11, operatingMargins = 0.6, revenueGrowth = 0.5)
        val k = KeyFigures.of(ReturnModel.analyze(Holding("n", "NVIDIA", "NVDA"), f))
        assertEquals(16.6, k.eps)
        assertEquals(0.6, k.ebitMargin)
        assertEquals(2.0e11, k.revenue)
        assertNull(k.revenueYear)
        assertEquals(9.0 / 72.0, k.peg!!, 1e-6)
    }
}

class DividendPerShareTest {
    @Test fun dpsFromInderesAndPayout() {
        val today = java.time.LocalDate.of(2026, 12, 1)
        val est = AnalystEstimate("Inderes", 17.0, "Lisää", mapOf(2026 to 1.43, 2027 to 1.53), mapOf(2026 to 0.97, 2027 to 1.04), null)
        val a = ReturnModel.analyze(Holding("n", "Nordea", "NDA-FI.HE"), Fundamentals("NDA-FI.HE", price = 16.29, currency = "EUR"),
            estimates = listOf(est), today = today)
        val k = KeyFigures.of(a, today)
        assertTrue(k.dps!! in 1.03..1.04, "dps=${k.dps}")
        assertEquals(k.dps!! / k.eps!!, k.payout!!, 1e-12)
        assertTrue(k.payout!! in 0.67..0.69)
        assertEquals(k.dps!! / 16.29, k.dividendYield!!, 1e-9)   // % ja €/osake ovat johdonmukaiset
    }

    @Test fun dpsFallbackFromYield() {
        val f = Fundamentals("X", price = 20.0, currency = "USD", forwardPe = 10.0, forwardEps = 2.0, dividendYield = 0.05, growthNextYear = 0.03)
        val k = KeyFigures.of(ReturnModel.analyze(Holding("x", "X", "X"), f))
        assertEquals(1.0, k.dps!!, 1e-9)
        assertEquals(0.5, k.payout!!, 1e-9)
    }
}


class RevenueCurrencyTest {
    @Test fun petrobrasRevenueInBrlNotUsd() {
        // PBR (NYSE): kurssi ja EPS-ennuste USD, mutta liikevaihtoennuste BRL
        val body = """{"quoteSummary":{"result":[{"price":{"regularMarketPrice":{"raw":16.89},"currency":"USD"},
          "financialData":{"financialCurrency":"BRL","totalRevenue":{"raw":5.8994E11}},
          "earningsTrend":{"trend":[
            {"period":"0y","revenueEstimate":{"avg":{"raw":6.7069E11},"revenueCurrency":"BRL"}},
            {"period":"+1y","epsTrend":{"current":{"raw":4.11},"epsTrendCurrency":"USD"},
             "revenueEstimate":{"avg":{"raw":6.5207E11},"revenueCurrency":"BRL"}}]}}]}}"""
        val f = YahooClient().parseQuoteSummary("PBR", body)!!
        assertEquals("BRL", f.revenueCurrency)
        assertEquals("USD", f.estimateCurrency)
        val k = KeyFigures.of(ReturnModel.analyze(Holding("p", "Petrobras", "PBR"), f.copy(forwardPe = 4.1)), java.time.LocalDate.of(2026, 12, 2))
        assertEquals("BRL", k.revenueCurrency)
        assertEquals("652,1 mrd BRL", KeyFigures.money(k.revenue!!, k.revenueCurrency))
    }
}
