// Copyright (c) 2026 Rauno Asp. All rights reserved.
package fi.suomivirveli.tuotto

import kotlin.test.Test
import kotlin.test.assertEquals

class RankingTest {
    private fun a(name: String, total: Double, div: Double, roe: Double?, pe: Double, pb: Double?): Analysis {
        val f = Fundamentals(name, price = 10.0, currency = "EUR", forwardPe = pe, dividendYield = div,
            priceToBook = pb, returnOnEquity = roe, growthNextYear = 0.03)
        val base = ReturnModel.analyze(Holding(name, name, name), f)
        return base.copy(expected = base.expected.copy(total = total, dividendPart = div))
    }

    private val list = listOf(
        a("A", 0.20, 0.02, 0.10, 20.0, 3.0),   // paras tuotto-odotus
        a("B", 0.10, 0.08, 0.12, 8.0, 0.9),    // halpa, iso osinko
        a("C", 0.05, 0.04, 0.30, 12.0, 4.0),   // korkea ROE
        a("D", 0.08, 0.05, null, 6.0, null),   // halvin P/E, puuttuvia lukuja
    )

    @Test fun singleMetricSorts() {
        assertEquals(listOf("A", "B", "D", "C"), Ranking.sort(list, SortMode.EXPECTED).map { it.analysis.holding.name })
        assertEquals(listOf("B", "D", "C", "A"), Ranking.sort(list, SortMode.DIVIDEND).map { it.analysis.holding.name })
        // ROE ennusteesta (ennuste-EPS / keskim. ennusteoma pääoma): A 14 %, B 11 %; D:ltä puuttuu P/B -> toteutunut puuttuu -> viimeiseksi
        assertEquals(listOf("C", "A", "B", "D"), Ranking.sort(list, SortMode.ROE).map { it.analysis.holding.name })
        assertEquals(listOf("D", "B", "C", "A"), Ranking.sort(list, SortMode.PE).map { it.analysis.holding.name })
        assertEquals(listOf("B", "A", "C", "D"), Ranking.sort(list, SortMode.PB).map { it.analysis.holding.name })
    }

    @Test fun combinedAveragesRanks() {
        val r = Ranking.sort(list, SortMode.COMBINED)
        // B: osinko 1, ROE 3 (ennuste), P/E 2, P/B 1 -> Ø 1,75 = paras
        assertEquals("B", r.first().analysis.holding.name)
        assertEquals(1.75, r.first().avgRank!!, 1e-9)
        assertEquals(listOf(1, 2, 3, 4), r.map { it.rank })
        // tuotto-odotus säilyy analyysissä
        assertEquals(0.10, r.first().analysis.expected.total)
    }
}
