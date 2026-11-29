package fi.suomivirveli.tuotto

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ReturnModelTest {
    private val h = Holding("x", "X", "X.HE")

    @Test fun modelComponents() {
        val f = Fundamentals("X.HE", price = 10.0, forwardPe = 15.0, dividendYield = 0.05, growthNextYear = 0.07)
        val e = ReturnModel.expectedReturn(h, f)
        assertEquals(0.05, e.dividendPart!!, 1e-9)
        assertEquals(0.05, e.growthPart!!, 1e-9)      // (7 % + 3 %) / 2
        assertEquals(0.0, e.valuationPart!!, 1e-9)    // P/E = normaali
        assertEquals(0.10, e.total!!, 1e-9)
    }

    @Test fun cheapStockGetsValuationTailwind() {
        val f = Fundamentals("X.HE", price = 10.0, forwardPe = 10.0, dividendYield = 0.0, growthNextYear = 0.03)
        val e = ReturnModel.expectedReturn(h, f)
        assertTrue(e.valuationPart!! > 0.08 - 1e-9)   // (15/10)^(1/5)-1 = 8.4 % -> rajattu 8 %
    }

    @Test fun analystBlend() {
        val f = Fundamentals("X.HE", price = 10.0, forwardPe = 15.0, dividendYield = 0.0, growthNextYear = 0.03,
            targetMeanPrice = 12.0, analystCount = 5)
        val e = ReturnModel.expectedReturn(h, f)
        assertEquals(0.7 * 0.03 + 0.3 * 0.20, e.total!!, 1e-9)
    }

    @Test fun lossMakingNoModel() {
        val f = Fundamentals("X.HE", price = 10.0, forwardEps = -0.5)
        val a = ReturnModel.analyze(h, f)
        assertNull(a.expected.total)
        assertTrue(a.hasHighRisk)
    }

    @Test fun overridesWork() {
        val a = ReturnModel.analyze(h.copy(manualForwardPe = 15.0, manualDividendYield = 0.04, manualGrowth = 0.02),
            Fundamentals("X.HE", price = 5.0))
        assertEquals(0.06, a.expected.total!!, 1e-9)
    }

    @Test fun risksDetected() {
        val f = Fundamentals("X.HE", price = 5.0, fiftyTwoWeekHigh = 10.0, payoutRatio = 1.4,
            debtToEquity = 300.0, forwardEps = 0.5, trailingEps = 1.0, sector = "Industrials")
        val r = ReturnModel.risks(f)
        assertEquals(Severity.HIGH, r.first().severity)
        assertTrue(r.size >= 4)
        // pankeilta ei velkavaroitusta
        assertTrue(ReturnModel.risks(f.copy(sector = "Financial Services")).none { it.reason.contains("velka") })
    }

    @Test fun sortingBestFirstNullsLast() {
        fun a(t: Double?) = Analysis(h, null, ExpectedReturn(t, null, null, null, null, null, null, emptyList()), emptyList(), null)
        val s = ReturnModel.sort(listOf(a(0.05), a(null), a(0.12), a(-0.02)))
        assertEquals(listOf(0.12, 0.05, -0.02, null), s.map { it.expected.total })
    }

    @Test fun vixZones() {
        val v = ReturnModel.vixInfo(List(250) { 15.0 + it % 10 }, 32.0, 30.0)
        assertEquals(VixZone.PANIC, v.zone)
        assertTrue(v.buyScore > 70)
        assertEquals(VixZone.CALM, ReturnModel.vixInfo(listOf(14.0, 20.0), 13.0, null).zone)
        val x = ReturnModel.vixInfo(List(250) { 20.0 }, 55.0, 45.0)
        assertEquals(VixZone.EXTREME, x.zone)
        assertEquals(100, x.buyScore)
        assertTrue(ReturnModel.vixInfo(List(250) { 40.0 }, 30.5, 29.0).buyScore >= 80)
    }

    @Test fun parsesQuoteSummary() {
        val body = """{"quoteSummary":{"result":[{
          "price":{"regularMarketPrice":{"raw":16.22,"fmt":"16.22"},"currency":"EUR"},
          "summaryDetail":{"dividendYield":{"raw":0.058},"payoutRatio":{"raw":0.62},"fiftyTwoWeekHigh":{"raw":16.5}},
          "financialData":{"targetMeanPrice":{"raw":17.0},"numberOfAnalystOpinions":{"raw":14},"debtToEquity":{}},
          "defaultKeyStatistics":{"forwardPE":{"raw":11.2},"forwardEps":{"raw":1.45},"trailingEps":{"raw":1.5}},
          "earningsTrend":{"trend":[{"period":"0y","growth":{"raw":-0.05}},{"period":"+1y","growth":{"raw":0.04}}]},
          "assetProfile":{"sector":"Financial Services"}}],"error":null}}"""
        val f = YahooClient().parseQuoteSummary("NDA-FI.HE", body)
        assertNotNull(f)
        assertEquals(16.22, f.price)
        assertEquals(11.2, f.forwardPe)
        assertEquals(0.04, f.growthNextYear)
        assertEquals(14, f.analystCount)
        assertNull(f.debtToEquity)
        assertEquals("Financial Services", f.sector)
    }

    @Test fun parsesChart() {
        val body = """{"chart":{"result":[{"meta":{"currency":"USD","regularMarketPrice":17.5},
          "indicators":{"quote":[{"close":[15.0,null,16.0,17.0]}]}}]}}"""
        val c = YahooClient().parseChart(body)!!
        assertEquals(17.5, c.last)
        assertEquals(16.0, c.previousClose)
        assertEquals(3, c.closes.size)
    }

    @Test fun parsesCboe() {
        val csv = "DATE,OPEN,HIGH,LOW,CLOSE\n11/26/2026,27.18,27.54,26.57,26.80\n11/27/2026,24.89,27.52,23.81,23.81\n"
        assertEquals(listOf(26.80, 23.81), YahooClient().parseCboeCsv(csv))
    }

    @Test fun codecRoundTrip() {
        val list = DefaultPortfolio.holdings
        assertEquals(list, HoldingsCodec.decode(HoldingsCodec.encode(list)))
    }
}
