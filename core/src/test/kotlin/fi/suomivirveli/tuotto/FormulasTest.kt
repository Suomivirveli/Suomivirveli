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
}
