// Copyright (c) 2026 Rauno Asp. All rights reserved.
package fi.suomivirveli.tuotto

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class IndustryTest {
    private fun a(f: Fundamentals?, ests: List<AnalystEstimate> = emptyList()) = ReturnModel.analyze(Holding("x", "X", "X"), f, estimates = ests)

    @Test fun yahooFirstInFinnish() {
        assertEquals("Teollisuus · Teollisuuskoneet", Industry.of(a(Fundamentals("KALMAR.HE", price = 35.0, sector = "Industrials", industry = "Specialty Industrial Machinery"))))
        assertEquals("Rahoitus · Pankit", Industry.of(a(Fundamentals("NDA", price = 16.0, sector = "Financial Services", industry = "Banks - Regional"))))
        assertEquals("Perusteollisuus · Paperi ja sellu", Industry.of(a(Fundamentals("UPM", price = 22.0, sector = "Basic Materials", industry = "Paper & Paper Products"))))
    }

    @Test fun inderesFallbackAndUnknownKept() {
        val est = AnalystEstimate("Inderes", 25.0, null, mapOf(2027 to 1.4), emptyMap(), null, lastPrice = 25.0,
            sectorName = "Consumer Goods & Services", industryName = "Retailers")
        assertEquals("Kulutustavarat ja -palvelut · Vähittäiskauppa", Industry.of(a(null, listOf(est))))
        // tuntematon toimiala näytetään alkuperäisenä
        assertEquals("Teknologia · Quantum Widgets", Industry.of(a(Fundamentals("Q", price = 1.0, sector = "Technology", industry = "Quantum Widgets"))))
        assertNull(Industry.of(a(Fundamentals("Z", price = 1.0))))
    }

    @Test fun parsesInderesSector() {
        val html = """<script id="__NEXT_DATA__" type="application/json">{"props":{"pageProps":{"payload":{"data":{"company":{
          "sector":{"sectorname":"Consumer Goods & Services","industry":"Retailers"},
          "defaultInstrument":{"priceData":{"lastPrice":25.06,"tradeCurrency":"EUR"},"estimateData":{"estimates":{"targetPrice":25,"recommendation":2}}}}}}}}}</script>"""
        val e = InderesClient().parse(html, null)!!
        assertEquals("Consumer Goods & Services", e.sectorName)
        assertEquals("Retailers", e.industryName)
    }
}
