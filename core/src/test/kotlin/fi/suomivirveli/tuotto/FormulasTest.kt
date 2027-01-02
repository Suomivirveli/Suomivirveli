package fi.suomivirveli.tuotto

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FormulasTest {
    // Kurssi 100, ennuste-EPS 10 (P/E 10), toteutunut EPS 8, P/B 2 (oma pääoma 50/osake), velka 60, kassa 10 (vipu nettovelka/OP = 50 / OP)
    private fun a(sector: String = "Industrials", industry: String? = null, div: Double = 0.03, growth: Double? = 0.10): Analysis {
        val f = Fundamentals("X", price = 100.0, currency = "EUR", forwardPe = 10.0, forwardEps = 10.0, trailingEps = 8.0,
            priceToBook = 2.0, debtToEquity = 50.0, totalDebt = 60.0, totalCash = 10.0, sector = sector, industry = industry,
            growthNextYear = growth, analystCount = 5)
        val b = ReturnModel.analyze(Holding("X", "X", "X"), f)
        return b.copy(expected = b.expected.copy(dividendPart = div))
    }

    private val cap = YahooClient.CapitalData(ebit = 150.0, netIncome = 100.0, currentAssets = 300.0, currentLiabilities = 200.0,
        cash = 50.0, currentDebt = 30.0, netPpe = 420.0)

    @Test fun capitalIsGreenblatt() {
        // NWC = (300 − 50) − (200 − 30) = 80; pääoma = 80 + 420 = 500
        assertEquals(500.0, cap.capital!!, 1e-9)
        assertEquals(1.5, cap.ebitToNet!!, 1e-9)
        // negatiivinen nettokäyttöpääoma lasketaan nollaksi
        assertEquals(420.0, cap.copy(currentLiabilities = 900.0).capital!!, 1e-9)
    }

    @Test fun magicFromForecasts() {
        val x = a()
        val m = Formulas.magic(x, cap)
        assertNotNull(m)
        val k = KeyFigures.of(x)
        val expectEy = (1 / k.forwardPe!!) * 1.5 / (1 + k.netGearing!! / k.priceToBook!!)
        assertEquals(expectEy, m.earningsYield, 1e-9)
        // ROC = EBIT 150 × (10/8) / 500 = 0,375
        assertEquals(0.375, m.returnOnCapital, 1e-9)
    }

    @Test fun magicExcludesFinancialsAndUtilities() {
        assertNull(Formulas.magic(a(sector = "Financial Services", industry = "Banks - Regional"), cap))
        assertNull(Formulas.magic(a(sector = "Utilities"), cap))
        assertNull(Formulas.magic(a(), null))
    }

    @Test fun pegyIsLynch() {
        val x = a(div = 0.03)
        val p = Formulas.pegy(x)!!
        val k = KeyFigures.of(x)
        assertEquals(k.forwardPe!! / ((k.pegGrowth!! + 0.03) * 100), p.value, 1e-9)
        assertNull(Formulas.pegy(a(div = 0.0, growth = -0.05)))   // kasvu + osinko ≤ 1 %
    }

    @Test fun pegyGrowthCapped() {
        val x = a(div = 0.0, growth = 15.0)                          // tulos palautuu pohjalta: +1 500 %
        assertEquals(0.25, Formulas.pegy(x)!!.growth, 1e-9)
        assertEquals(KeyFigures.of(x).pegGrowth!!, Formulas.pegy(x, null)!!.growth, 1e-9)
    }

    @Test fun parseTimeseries() {
        val body = """{"timeseries":{"result":[
            {"meta":{"type":["annualEBIT"]},"annualEBIT":[{"reportedValue":{"raw":1.0}},{"reportedValue":{"raw":1.3672E9}}]},
            {"meta":{"type":["annualNetPPE"]},"annualNetPPE":[{"reportedValue":{"raw":9.425E8}}]}]}}"""
        val c = YahooClient().parseCapitalData(body)!!
        assertEquals(1.3672E9, c.ebit!!, 1.0)
        assertEquals(9.425E8, c.netPpe!!, 1.0)
        assertNull(c.capital)
    }

    @Test fun formulaModesOverrideAndCombine() {
        val e = ScreenSettings(regions = setOf("fi"), minRoe = 0.3, magic = true, pegy = true, cashMode = true, modeMinCapUsd = 5e9).effective()
        assertTrue(e.magic && e.pegy); assertFalse(e.cashMode); assertFalse(e.hasFigureLimits)
        assertEquals(5e9, e.minCapUsd); assertEquals(10, e.count)
        assertEquals(WorldScreener.REGIONS.size, e.regions.size)
        assertTrue(ScreenSettings(pegy = true).effective().let { it.pegy && !it.magic })
    }

    private fun b(roeEps: Double = 10.0, low: Double? = 9.0, high: Double? = 11.0, debt: Double = 60.0, growth: Double? = 0.10): Analysis {
        val f = Fundamentals("X", price = 100.0, currency = "EUR", forwardPe = 100.0 / roeEps, forwardEps = roeEps, trailingEps = 8.0,
            priceToBook = 2.0, debtToEquity = debt, totalDebt = debt, totalCash = 10.0, sector = "Industrials",
            growthNextYear = growth, analystCount = 5, epsAnalysts = 5, epsNextYearLow = low, epsNextYearHigh = high, epsNextYearAvg = roeEps)
        return ReturnModel.analyze(Holding("X", "X", "X"), f)
    }

    @Test fun buffettFromForecasts() {
        val (x, why) = Formulas.buffett(b())
        assertNull(why); assertNotNull(x)
        assertEquals(KeyFigures.of(b()).roe!!, x.roe, 1e-9)
        assertEquals(0.1, x.earningsYield, 1e-9)
        assertEquals(0.2, x.dispersion!!, 1e-9)                      // (11 − 9) / 10
    }

    @Test fun buffettLimits() {
        assertEquals("ennusteiden hajonta yli 30 %", Formulas.buffett(b(low = 5.0, high = 15.0)).second)
        assertEquals("ennusteiden hajonta ei tiedossa", Formulas.buffett(b(low = null)).second)
        assertNull(Formulas.buffett(b(low = null), Formulas.BuffettLimits(maxDispersion = null)).second)   // raja pois
        assertEquals("ROE alle 15 %", Formulas.buffett(b(roeEps = 2.0)).second)
        assertEquals("velkaantumisaste yli 50 %", Formulas.buffett(b(debt = 200.0)).second)
        assertEquals("tulosennuste laskeva", Formulas.buffett(b(growth = -0.1)).second)
    }

    @Test fun buffettCombines() {
        val e = ScreenSettings(buffett = true, bestMode = true).effective()
        assertTrue(e.buffett && e.formulaMode); assertFalse(e.bestMode)
        assertEquals(0.15, e.buffettLimits.minRoe)
    }

    @Test fun indexAggregateIsCapWeighted() {
        fun x(exp: Double, pe: Double): Analysis { val y = b(); return y.copy(expected = y.expected.copy(total = exp, forwardPe = pe)) }
        val r = IndexComparison.aggregate("T", "", listOf(x(0.10, 10.0) to 3.0, x(0.02, 20.0) to 1.0))
        assertEquals(0.08, r.expected!!, 1e-9)                       // (0,10·3 + 0,02·1) / 4
        assertEquals(4.0 / (3.0 / 10 + 1.0 / 20), r.pe!!, 1e-9)       // kokonaisarvo / kokonaistulos
        assertEquals(1.0, r.capCoverage!!, 1e-9)
    }
}

class BuffettIndicatorTest {
    @Test fun marketCapCountsPrimaryListingOnce() {
        fun l(r: String, k: String, cap: Double, t: Double, fc: String? = "USD") = IndexComparison.Listing(r, "$r-$k-$cap", k, cap, t, fc)
        val ls = listOf(
            l("us", "apple", 4e12, 5e10),                 // pääpörssi
            l("de", "apple", 4e12, 1e7),                  // Frankfurtin rinnakkaislistaus
            l("fi", "nordea", 5e10, 1e8, "EUR"),
            l("se", "nordea", 5e10, 5e7, "EUR"),
            l("se", "volvo", 5e10, 2e8, "SEK"),           // B-osake
            l("se", "volvo", 4e10, 1e6, "SEK"),           // A-osake: sama yhtiö kerran
            l("at", "tsmc", 1.7e12, 1e6, "TWD"),          // pääpörssi Taiwanissa (ei seulottu): ei Itävallalle
            l("gb", "virhe", 4e16, 1e9),                  // Yahoon yksikkövirhe karsitaan
            l("us", "asml", 5e11, 3e9, "EUR"),            // Nasdaq-todistus, suurempi vaihto
            l("nl", "asml", 5e11, 1e9, "EUR"),            // kotipörssi ≥ 1/5 vaihdosta -> Alankomaat
        )
        val c = IndexComparison.marketCaps(IndexComparison.primaryListings(ls, setOf("USD", "EUR", "SEK")))
        assertEquals(4e12, c["us"]!!.first); assertNull(c["de"]); assertNull(c["gb"]); assertNull(c["at"])
        assertEquals(5e11, c["nl"]!!.first)
        val p = IndexComparison.primaryListings(listOf(
            IndexComparison.Listing("gb", "0HKP.L", "bp", 8.85e11, 5e9, "USD"),     // Lontoon kansainvälinen lista: pois
            IndexComparison.Listing("gb", "BP.L", "bp", 8e10, 1e9, "USD"),
            IndexComparison.Listing("au", "MQGPD.AX", "macquarie", 2.1e10, 1e6, "AUD"), // etuoikeutettu: vähän vaihtoa
            IndexComparison.Listing("au", "MQG.AX", "macquarie", 1.9e10, 3e8, "AUD"),
        ), setOf("USD", "AUD", "GBP"))
        assertEquals(setOf("BP.L", "MQG.AX"), p.map { it.symbol }.toSet())
        assertEquals(5e10, c["fi"]!!.first); assertEquals(5e10 to 1, c["se"])
    }

    @Test fun gdpForecastOfCurrentYear() {
        val g = ImfClient.parse("""{"values":{"NGDPD":{"FIN":{"2025":318.23,"2026":338.564,"2027":349.815},"USA":{"2026":32642.373}}}}""")
        assertEquals(349.815e9 to 2027, IndexComparison.gdp(g, "fi", 2027))
        assertEquals(32642.373e9 to 2026, IndexComparison.gdp(g, "us", 2027))   // lähin aiempi ennuste
        assertNull(IndexComparison.gdp(g, "jp", 2027))
        val b = IndexComparison.BuffettIndicator(700e9, 349.815e9, 2027, 100)
        assertEquals(2.001, b.ratio, 1e-3)
    }
}
