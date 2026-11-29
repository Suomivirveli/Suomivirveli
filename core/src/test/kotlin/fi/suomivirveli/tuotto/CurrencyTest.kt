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
