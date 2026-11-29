package fi.suomivirveli.tuotto

import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class FinnishEstimatesTest {
    private val h = Holding("k", "Kesko B", "KESKOB.HE")
    private val dec31 = LocalDate.of(2026, 12, 31)
    private val jan1 = LocalDate.of(2026, 1, 1)

    private val overview = """<html><script id="__NEXT_DATA__" type="application/json">{"props":{"pageProps":{"payload":{"data":{"company":{
        "defaultInstrument":{"priceData":{"lastPrice":25.28},"riskData":[{"businessRisk":1,"valuationRisk":3}],
        "estimateData":{"estimates":{"date":"2026-11-06T05:43:47.000Z","recommendation":2,"targetPrice":25,
        "firstEstimateYear":{"year":2026,"epsAdjusted":1.15602,"dividendA":0.9215}}}}}}}}}}</script></html>"""
    private val financials = """<script id="__NEXT_DATA__" type="application/json">{"props":{"pageProps":{"payload":{"data":{"company":{
        "defaultInstrument":{"estimateTransactions":[{"estimates":[
        {"year":2026,"quarter":0,"epsAdjusted":1.15602,"dividend":0.9215},
        {"year":2026,"quarter":3,"epsAdjusted":0.38},
        {"year":2027,"quarter":0,"epsAdjusted":1.49151,"dividend":1.1155},
        {"year":2028,"quarter":0,"epsAdjusted":1.64225,"dividend":1.164},
        {"year":2029,"quarter":0,"epsAdjusted":1.70763,"dividend":1.36611}]}]}}}}}}}</script>"""

    @Test fun parsesInderes() {
        val e = InderesClient().parse(overview, financials)
        assertNotNull(e)
        assertEquals(25.0, e.targetPrice)
        assertEquals("Vähennä", e.recommendation)
        assertEquals(listOf(2026, 2027, 2028, 2029), e.eps.keys.toList())
        assertEquals(1.1155, e.dps[2027])
        assertEquals(1, e.businessRisk)
        assertEquals(25.28, e.lastPrice)
        assertEquals("2026-11-06", e.date)
    }

    @Test fun ntmWeighting() {
        val m = mapOf(2026 to 1.0, 2027 to 2.0)
        assertEquals(1.0, ReturnModel.ntm(m, jan1)!!, 1e-9)
        assertTrue(ReturnModel.ntm(m, dec31)!! > 1.99)
    }

    @Test fun averagesInderesAndOp() {
        val ind = AnalystEstimate("Inderes", 25.0, "Vähennä", mapOf(2027 to 1.5), mapOf(2027 to 1.0), null)
        val op = OpInput(2027, targetPrice = 27.0, eps1 = 1.7, dps1 = 1.2).toEstimate()!!
        val c = ReturnModel.consensus(listOf(ind, op), dec31)!!
        assertEquals(26.0, c.targetPrice!!, 1e-9)
        assertEquals(1.6, c.ntmEps!!, 0.01)
        assertEquals(1.1, c.ntmDps!!, 0.01)
    }

    @Test fun finnishEstimatesDriveModel() {
        val e = InderesClient().parse(overview, financials)!!
        val f = Fundamentals("KESKOB.HE", price = 25.28, forwardPe = 99.0, dividendYield = 0.0)
        val r = ReturnModel.expectedReturn(h, f, 15.0, listOf(e), dec31)
        assertEquals("Inderes", r.source)
        // 12 kk P/E ≈ 25,28 / ~1,49 ≈ 17, ei Yahoon 99
        assertTrue(r.forwardPe!! in 16.0..17.5, "pe=${r.forwardPe}")
        assertTrue(r.dividendPart!! in 0.043..0.045)
        // kasvu: CAGR 2027->2029 ≈ 7,0 % -> (3*7 + 2*3)/5 ≈ 5,4 %
        assertEquals(0.054, r.growthPart!!, 0.002)
        assertNotNull(r.analystReturn)
    }

    @Test fun usesInderesPriceWhenYahooFails() {
        val e = InderesClient().parse(overview, financials)!!
        val a = ReturnModel.analyze(h, null, estimates = listOf(e), today = dec31)
        assertEquals(25.28, a.fundamentals?.price)
        assertNotNull(a.expected.total)
    }

    @Test fun estimateRisks() {
        val e = AnalystEstimate("OP", null, "Myy", mapOf(2026 to 1.0, 2027 to 0.7), emptyMap(), null, businessRisk = 4)
        val r = ReturnModel.risks(Fundamentals("X"), listOf(e), 2026)
        assertEquals(3, r.size)
    }

    @Test fun codecKeepsOp() {
        val x = h.copy(inderesSlug = "Kesko", op = OpInput(2027, 27.0, 1.7, 1.8, 1.2, "Osta", "20.11.2026"))
        assertEquals(listOf(x), HoldingsCodec.decode(HoldingsCodec.encode(listOf(x))))
    }
}
