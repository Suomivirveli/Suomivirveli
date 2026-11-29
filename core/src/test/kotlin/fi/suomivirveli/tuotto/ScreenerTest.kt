package fi.suomivirveli.tuotto

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ScreenerTest {
    @Test fun parsesScreener() {
        val body = """{"finance":{"result":[{"total":2,"quotes":[
          {"symbol":"7203.T","longName":"Toyota Motor Corporation","fullExchangeName":"Tokyo","regularMarketPrice":3000,"currency":"JPY",
           "forwardPE":9.5,"epsForward":315,"epsTrailingTwelveMonths":300,"trailingAnnualDividendYield":0.03,"marketCap":4.0E13},
          {"symbol":"X","shortName":"Xco","dividendYield":2.5}]}],"error":null}}"""
        val rows = YahooClient().parseScreen(body)
        assertEquals(2, rows.size)
        assertEquals("Toyota Motor Corporation", rows[0].name)
        assertEquals(0.03, rows[0].dividendYield)
        assertEquals(0.025, rows[1].dividendYield!!, 1e-9)
    }

    @Test fun quickScoreMatchesModel() {
        val r = YahooClient.ScreenRow("A", "A", null, 10.0, "EUR", 15.0, 1.07, 1.0, 0.04, null)
        // div 4 % + kasvu (7 %+3 %)/2 = 5 % + arvostus 0
        assertEquals(0.09, WorldScreener.quickScore(r)!!, 1e-9)
        assertNull(WorldScreener.quickScore(r.copy(forwardPe = null, epsForward = -1.0)))
    }

    @Test fun writerProducesSections() {
        val f = Fundamentals("A", price = 10.0, forwardPe = 10.0, dividendYield = 0.05, growthNextYear = 0.1,
            targetMeanPrice = 12.0, analystCount = 5, recommendationMean = 2.0, totalDebt = 100.0, totalCash = 20.0, ebitda = 40.0)
        val a = ReturnModel.analyze(Holding("a", "A", "A"), f)
        val w = AnalysisWriter.write(a).toMap()
        assertTrue(w.keys.containsAll(listOf("Tuotto-odotus", "Arvostus", "Analyytikot", "Tase ja kassavirta", "Riskit", "Yhteenveto")))
        assertTrue(w["Arvostus"]!!.contains("edullisempi"))
        assertTrue(w["Yhteenveto"]!!.startsWith("Erittäin houkutteleva") || w["Yhteenveto"]!!.startsWith("Hyvä"))
    }
}
