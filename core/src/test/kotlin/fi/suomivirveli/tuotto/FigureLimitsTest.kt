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
        assertEquals(listOf("B", "C"), pass(ScreenSettings(minRoe = 0.12)))                // D: ROE puuttuu -> ei läpäise
        assertEquals(listOf("B", "C", "D"), pass(ScreenSettings(maxPe = 12.0)))
        assertEquals(listOf("A", "B"), pass(ScreenSettings(maxPb = 3.0)))                  // D: P/B puuttuu
        assertEquals(listOf("A", "B"), pass(ScreenSettings(minExpected = 0.10)))
    }

    @Test fun debtToEquity() {
        fun d(name: String, de: Double?) = ReturnModel.analyze(Holding(name, name, name),
            Fundamentals(name, price = 10.0, currency = "EUR", forwardPe = 10.0, debtToEquity = de))
        val list = listOf(d("Matala", 30.0), d("Raja", 50.0), d("Korkea", 120.0), d("Puuttuu", null))
        assertEquals(listOf("Matala", "Raja"), list.filter { ScreenSettings(maxDebtToEquity = 0.5).passesFigures(it) }.map { it.holding.name })
        assertTrue(ScreenSettings(maxDebtToEquity = 1.0).hasFigureLimits)
    }

    @Test fun combined() {
        assertEquals(listOf("B"), pass(ScreenSettings(minDividendYield = 0.04, minRoe = 0.10, maxPe = 15.0, maxPb = 2.0, minExpected = 0.08)))
        assertTrue(ScreenSettings(maxPb = 1.0).hasFigureLimits)
    }
}
