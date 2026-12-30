// Copyright (c) 2026 Rauno Asp. All rights reserved.
package fi.suomivirveli.tuotto

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FigureLimitsTest {
    private fun a(name: String, total: Double, div: Double, roe: Double?, pe: Double, pb: Double?): Analysis {
        val f = Fundamentals(name, price = 10.0, currency = "EUR", forwardPe = pe, dividendYield = div,
            priceToBook = pb, returnOnEquity = roe, growthNextYear = 0.03)
        val base = ReturnModel.analyze(Holding(name, name, name), f)
        return base.copy(expected = base.expected.copy(total = total, dividendPart = div))
    }

    private val A = a("A", 0.20, 0.02, 0.10, 20.0, 3.0)
    private val B = a("B", 0.10, 0.08, 0.12, 8.0, 0.9)
    private val C = a("C", 0.05, 0.04, 0.30, 12.0, 4.0)
    private val D = a("D", 0.08, 0.05, null, 6.0, null)
    private val all = listOf(A, B, C, D)
    private fun pass(s: ScreenSettings) = all.filter { s.passesFigures(it) }.map { it.holding.name }

    @Test fun noLimitsIsNormal() {
        assertFalse(ScreenSettings().hasFigureLimits)
        assertEquals(listOf("A", "B", "C", "D"), pass(ScreenSettings()))
    }

    @Test fun eachLimit() {
        assertEquals(listOf("B", "D"), pass(ScreenSettings(minDividendYield = 0.05)))      // raja mukaan lukien
        // ROE ennusteesta: A 14 %, B 11 %, C 34 %; D: ROE puuttuu -> ei läpäise
        assertEquals(listOf("A", "C"), pass(ScreenSettings(minRoe = 0.12)))
        assertEquals(listOf("B", "C", "D"), pass(ScreenSettings(maxPe = 12.0)))
        assertEquals(listOf("A", "B"), pass(ScreenSettings(maxPb = 3.0)))                  // D: P/B puuttuu
        assertEquals(listOf("A", "B"), pass(ScreenSettings(minExpected = 0.10)))
    }

    @Test fun netGearing() {
        // Yahoo (ei ennustetta): (velka − kassa) / oma pääoma; oma pääoma = velka / (velka/OP)
        fun d(name: String, debt: Double?, cash: Double, de: Double?) = ReturnModel.analyze(Holding(name, name, name),
            Fundamentals(name, price = 10.0, currency = "EUR", forwardPe = 10.0, totalDebt = debt, totalCash = cash, debtToEquity = de))
        val list = listOf(d("Nettokassa", 100.0, 300.0, 50.0),   // -100 %
            d("Raja", 100.0, 50.0, 100.0),                         // 50 %
            d("Korkea", 300.0, 0.0, 120.0),                        // 120 %
            d("Puuttuu", null, 0.0, null))
        assertEquals(listOf("Nettokassa", "Raja"), list.filter { ScreenSettings(maxNetGearing = 0.5).passesFigures(it) }.map { it.holding.name })
        // Inderesin ennuste ohittaa taseen
        val withForecast = list[2].copy(estimates = listOf(AnalystEstimate(source = "Inderes", targetPrice = null, recommendation = null,
            eps = emptyMap(), dps = emptyMap(), date = null, netGearing = 0.3)))
        assertEquals(0.3, KeyFigures.of(withForecast).netGearing!!, 1e-9)
        assertTrue(KeyFigures.of(withForecast).netGearingForward)
        assertTrue(ScreenSettings(maxNetGearing = 0.5).passesFigures(withForecast))
    }

    @Test fun forwardPbAndRoe() {
        // Nykyinen oma pääoma 10/2 = 5; ennuste-EPS 10/10 = 1; osinko 0 -> ennusteoma pääoma 6
        val f = Fundamentals("X", price = 10.0, currency = "EUR", forwardPe = 10.0, priceToBook = 2.0, returnOnEquity = 0.05)
        val x = ReturnModel.analyze(Holding("X", "X", "X"), f)
        val k = KeyFigures.of(x.copy(expected = x.expected.copy(dividendPart = 0.0)))
        assertEquals(10.0 / 6.0, k.priceToBook!!, 1e-6)          // ennuste-P/B, ei toteutunut 2,0
        assertTrue(k.pbForward)
        assertEquals(1.0 / 5.5, k.roe!!, 1e-6)                    // ennuste-ROE, ei toteutunut 5 %
        assertTrue(k.roeForward)
    }

    @Test fun epsLimits() {
        fun e(name: String, growth: Double?, rev: Double?) = ReturnModel.analyze(Holding(name, name, name),
            Fundamentals(name, price = 10.0, currency = "EUR", forwardPe = 10.0, growthNextYear = growth,
                epsNextYearNow = rev?.let { 1.0 + it }, epsNextYear90d = rev?.let { 1.0 }))
        val list = listOf(e("Kasvaa", 0.15, 0.12), e("Hidas", 0.03, 0.0), e("Laskee", -0.05, -0.15), e("Ei tietoa", null, null))
        assertEquals(listOf("Kasvaa"), list.filter { ScreenSettings(minEpsGrowth = 0.10).passesFigures(it) }.map { it.holding.name })
        assertEquals(listOf("Kasvaa", "Hidas"), list.filter { ScreenSettings(minEpsTrend = EpsTrend.Level.NEUTRAL).passesFigures(it) }.map { it.holding.name })
        assertEquals(listOf("Kasvaa"), list.filter { ScreenSettings(minEpsTrend = EpsTrend.Level.STRONG_UP).passesFigures(it) }.map { it.holding.name })
    }

    @Test fun combined() {
        assertEquals(listOf("B"), pass(ScreenSettings(minDividendYield = 0.04, minRoe = 0.10, maxPe = 15.0, maxPb = 2.0, minExpected = 0.08)))
        assertTrue(ScreenSettings(maxPb = 1.0).hasFigureLimits)
    }
}

class BestFiveTest {
    private fun a(name: String, total: Double, pe: Double, pb: Double, de: Double, debt: Double, cash: Double): Analysis {
        val f = Fundamentals(name, price = 10.0, currency = "EUR", forwardPe = pe, priceToBook = pb,
            debtToEquity = de, totalDebt = debt, totalCash = cash)
        val b = ReturnModel.analyze(Holding(name, name, name), f)
        return b.copy(expected = b.expected.copy(total = total, dividendPart = 0.0))
    }

    @Test fun overridesEverything() {
        val user = ScreenSettings(minCapUsd = 5e7, regions = setOf("fi"), count = 2, minDividendYield = 0.08, maxPe = 5.0,
            divMonths = setOf(3), sortMode = SortMode.DIVIDEND, bestMode = true)
        val e = user.effective()
        assertEquals(5, e.count)
        assertEquals(SortMode.SMART, e.sortMode)
        assertEquals(WorldScreener.REGIONS.size, e.regions.size)
        assertFalse(e.hasFigureLimits)
        assertTrue(e.divMonths.isEmpty())
        assertEquals(user.copy(bestMode = false), user.copy(bestMode = false).effective())   // ilman rastia ennallaan
    }

    @Test fun smartRanksAllFactors() {
        // Halpa, laadukas, velaton ja hyvä tuotto-odotus voittaa pelkän korkean tuotto-odotuksen
        val good = a("Hyvä", 0.15, 8.0, 1.5, 20.0, 100.0, 200.0)
        val hype = a("Kallis", 0.20, 40.0, 10.0, 200.0, 1000.0, 0.0)
        val mid = a("Keski", 0.12, 15.0, 3.0, 80.0, 400.0, 100.0)
        val r = Ranking.sort(listOf(hype, mid, good), SortMode.SMART)
        assertEquals("Hyvä", r.first().analysis.holding.name)
        assertEquals(3, r.size)
    }
}

class FinancialGearingTest {
    @Test fun banksHaveNoNetGearing() {
        // Pankki: valtava "kassa" -> ilman korjausta nettovelka −300 % ja paras velkasija
        val bank = ReturnModel.analyze(Holding("b", "Pankki", "B"), Fundamentals("B", price = 10.0, currency = "EUR", forwardPe = 7.0,
            sector = "Financial Services", industry = "Banks - Regional", totalDebt = 100.0, totalCash = 400.0, debtToEquity = 100.0))
        assertEquals(null, KeyFigures.of(bank).netGearing)
        assertFalse(ScreenSettings(maxNetGearing = 0.5).passesFigures(bank))
    }
}

class BeatMeTest {
    private fun a(name: String, pe: Double, pb: Double): Analysis {
        val f = Fundamentals(name, price = 10.0, currency = "EUR", forwardPe = pe, priceToBook = pb,
            debtToEquity = 10.0, totalDebt = 10.0, totalCash = 100.0)
        return ReturnModel.analyze(Holding(name, name, name), f)
    }

    @Test fun overridesEverythingAndKeepsMyFigures() {
        val my = MyFigures(roe = 0.195, pe = 5.4, pb = 1.1, dividendYield = 0.041, netGearing = -0.028)
        val user = ScreenSettings(regions = setOf("fi"), maxPe = 3.0, bestMode = false, beatMe = true, my = my)
        val e = user.effective()
        assertTrue(e.beatMe); assertEquals(my, e.my)
        assertEquals(WorldScreener.REGIONS.size, e.regions.size)
        assertFalse(e.hasFigureLimits)
    }

    @Test fun beatsComparesOnlyGivenFigures() {
        val s = ScreenSettings(beatMe = true, my = MyFigures(pe = 10.0, pb = 2.0))
        val (yes, no) = s.beats(a("Halpa", 5.0, 6.0))   // ennuste-P/B = 10 / (1,67 + 2) ≈ 2,7
        assertEquals(listOf("P/E"), yes)
        assertEquals(listOf("P/B"), no)
        assertTrue(ScreenSettings(beatMe = true).beats(a("X", 5.0, 1.0)).let { it.first.isEmpty() && it.second.isEmpty() })
    }
}

class CashModeTest {
    private fun a(div: Double, eps: Double, fcf: Double, netIncome: Double, debt: Double = 10.0, cash: Double = 100.0,
                  country: String? = "Finland", symbol: String = "X.HE"): Analysis {
        val f = Fundamentals(symbol, price = 100.0, currency = "EUR", forwardPe = 100.0 / eps, forwardEps = eps, priceToBook = 2.0,
            debtToEquity = 10.0, totalDebt = debt, totalCash = cash, freeCashflow = fcf, profitMargins = 0.1, totalRevenue = netIncome * 10,
            country = country)
        val b = ReturnModel.analyze(Holding("X", "X", symbol), f)
        return b.copy(expected = b.expected.copy(dividendPart = div))
    }

    @Test fun overridesEverything() {
        val e = ScreenSettings(regions = setOf("fi"), minRoe = 0.5, cashMode = true, beatMe = true).effective()
        assertTrue(e.cashMode); assertEquals(5, e.count); assertFalse(e.hasFigureLimits)
        assertEquals(WorldScreener.REGIONS.size, e.regions.size)
    }

    @Test fun dumbRisksOut() {
        // EPS 10 → E/P 10 %, kassavirtamuunto 100 % → kassavirtatuotto 10 %, osinko 5 %, jako-osuus 50 %: kelpaa
        assertEquals(null, ScreenSettings.cashRisk(a(0.05, 10.0, 1000.0, 1000.0)))
        assertEquals("jako-osuus yli 80 %", ScreenSettings.cashRisk(a(0.09, 10.0, 1000.0, 1000.0)))
        assertEquals(null, ScreenSettings.cashRisk(a(0.05, 10.0, 300.0, 1000.0)))       // toteutunut kassavirta ei vaikuta
        assertEquals("osinkotuotto yli 15 %", ScreenSettings.cashRisk(a(0.20, 30.0, 1000.0, 1000.0)))
        assertEquals("ei osinkoa", ScreenSettings.cashRisk(a(0.0, 10.0, 1000.0, 1000.0)))
    }

    @Test fun optionalCriteria() {
        val hiPayout = a(0.09, 10.0, 1000.0, 1000.0)                                     // jako-osuus 90 %
        assertEquals("jako-osuus yli 80 %", ScreenSettings.cashRisk(hiPayout))
        assertEquals(null, ScreenSettings.cashRisk(hiPayout, ScreenSettings(cashMode = true, cashMaxPayout = null)))
        assertEquals(null, ScreenSettings.cashRisk(hiPayout, ScreenSettings(cashMode = true, cashMaxPayout = 0.95)))
        val e = ScreenSettings(cashMode = true, modeMinCapUsd = 1e10, noAdr = false, noPolitical = false, cashMaxYield = 0.2).effective()
        assertEquals(1e10, e.minCapUsd); assertFalse(e.noAdr); assertFalse(e.noPolitical); assertEquals(0.2, e.cashMaxYield)
        assertEquals(1e9, ScreenSettings(cashMode = true).effective().minCapUsd)
    }

    @Test fun historicalRisksDoNotExclude() {
        // Toteutunut negatiivinen kassavirta on taustapeiliä: näkyy varoituksena, mutta ei karsi hausta
        val x = a(0.05, 10.0, -100.0, 1000.0)
        assertTrue(x.risks.isNotEmpty() && x.risks.all { it.historical })
        assertTrue(WorldScreener.eligible(x, 0) || x.expected.total == null)
    }

    @Test fun politicalRiskOut() {
        fun p(sym: String, c: String?) = ScreenSettings.politicalRisk(a(0.05, 10.0, 1000.0, 1000.0, symbol = sym, country = c))
        assertEquals("Kiina / Hongkong", p("2628.HK", "China"))
        assertEquals("Kiina / Hongkong", p("EDU", "China"))            // USA:ssa listattu kiinalainen
        assertEquals("Kiina / Hongkong", p("F03.SI", "Hong Kong"))
        assertEquals("Kiina / Hongkong", p("9988.HK", null))
        assertEquals("India", p("INFY", "India"))                       // USA:ssa listattu intialainen
        assertEquals("Brazil", p("PBR", "Brazil"))
        assertEquals("Mexico", p("GFNORTEO.MX", "Mexico"))
        assertEquals("Israel", p("TEVA", "Israel"))
        assertEquals("kotimaa ei tiedossa", p("X.SA", null))
        assertEquals(null, p("OSB.L", "United Kingdom"))
        assertEquals(null, p("NOKIA.HE", null))
        assertEquals("Kiina / Hongkong", p("PDD", "Ireland"))          // Temu/Pinduoduo, kotipaikka Irlanti
        assertEquals("Kiina / Hongkong", p("YUMC", "United States"))
        assertEquals(null, p("NVDA", "United States"))
    }

    @Test fun adrOut() {
        fun adr(sym: String, c: String?, name: String = "X") =
            ScreenSettings.isAdr(a(0.05, 10.0, 1000.0, 1000.0, symbol = sym, country = c).let { it.copy(holding = it.holding.copy(name = name)) })
        assertTrue(adr("NWG", "United Kingdom"))       // NatWest USA:ssa = ADR
        assertTrue(adr("NVO", "Denmark"))
        assertFalse(adr("NWG.L", "United Kingdom"))    // kotipörssi
        assertFalse(adr("NVDA", "United States"))
        assertFalse(adr("ACN", "Ireland"))             // Accenture: tavallinen osake
        assertFalse(adr("SHOP", "Canada"))
        assertTrue(adr("RYAAY", "Ireland", "Ryanair Holdings plc ADR"))
        assertTrue(adr("PDD", "Ireland", "PDD Holdings Inc."))
    }
}
