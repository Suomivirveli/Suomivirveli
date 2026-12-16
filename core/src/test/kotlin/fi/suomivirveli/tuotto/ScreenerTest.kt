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

    @Test fun eligibilityRejectsAdrCurrencyMismatch() {
        val ok = Fundamentals("A", price = 10.0, forwardPe = 10.0, trailingPe = 12.0, analystCount = 5, dividendYield = 0.03,
            freeCashflow = 1e9, debtToEquity = 50.0, sector = "Industrials")
        val s = WorldScreener()
        assertTrue(s.eligible(ReturnModel.analyze(Holding("a", "A", "A"), ok)))
        // ADR: ennuste-P/E 1,5 vs toteutunut 13 -> hylätään
        assertTrue(!s.eligible(ReturnModel.analyze(Holding("b", "B", "B"), ok.copy(forwardPe = 1.5, trailingPe = 13.0))))
        // liian vähän analyytikoita
        assertTrue(!s.eligible(ReturnModel.analyze(Holding("c", "C", "C"), ok.copy(analystCount = 2))))
        // taustapeili (kurssi -50 % huipusta, toteutunut kassavirta) ei karsi – vain ennusteisiin perustuvat varoitukset
        assertTrue(s.eligible(ReturnModel.analyze(Holding("d", "D", "D"), ok.copy(fiftyTwoWeekHigh = 20.0))))
        assertTrue(s.eligible(ReturnModel.analyze(Holding("e", "E", "E"), ok.copy(freeCashflow = -1e8))))
        // ennusteeseen perustuva varoitus (tappiollinen ennuste) karsii
        assertTrue(!s.eligible(ReturnModel.analyze(Holding("e2", "E", "E"), ok.copy(forwardEps = -1.0))))
        // rahoitusyhtiö: ilman vipu-/taselukuja ei kelpaa, pankki jolla tase-tiedot kelpaa
        assertTrue(!s.eligible(ReturnModel.analyze(Holding("f", "F", "F"), ok.copy(debtToEquity = null, sector = "Financial Services"))))
        assertTrue(s.eligible(ReturnModel.analyze(Holding("g", "G", "G"), ok.copy(debtToEquity = null, sector = "Financial Services",
            industry = "Banks - Regional", totalAssets = 7e11, totalEquity = 3.1e10))))
    }

    @Test fun preFilterKeepsOnlyRuleBasedExclusions() {
        val nvda = YahooClient.ScreenRow("NVDA", "NVIDIA", "NasdaqGS", 150.49, "USD", 9.06, 16.6, 9.38, 0.0035, 3.6e12,
            trailingPe = 16.0, fiftyTwoWeekHigh = 190.0, analystRating = 1.4)
        assertTrue(WorldScreener.preFilter(nvda))                                        // matala pikapiste ei karsi
        assertTrue(WorldScreener.preFilter(nvda.copy(fiftyTwoWeekHigh = 260.0)))        // -42 % huipusta: taustapeiliä, ei karsi
        assertTrue(!WorldScreener.preFilter(nvda.copy(analystRating = null)))           // ei seurantaa
        assertTrue(!WorldScreener.preFilter(nvda.copy(forwardPe = 1.5)))                // ADR-virhe
        assertTrue(!WorldScreener.preFilter(nvda.copy(epsForward = -1.0, forwardPe = null)))
    }

    @Test fun cleansNames() {
        assertEquals("Weichai Power Co.", CompanyResolver.cleanName("Weichai Power Co.,"))
        assertEquals("Neste", CompanyResolver.cleanName("Neste Oyj"))
        assertEquals("SSAB", CompanyResolver.cleanName("SSAB AB (publ)"))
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
