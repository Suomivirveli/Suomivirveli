// Copyright (c) 2026 Rauno Asp. All rights reserved.
package fi.suomivirveli.tuotto

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LeverageTest {
    private fun fin(industry: String, de: Double?, debt: Double?, assets: Double, equity: Double) =
        Fundamentals("X", price = 10.0, sector = "Financial Services", industry = industry, debtToEquity = de,
            totalDebt = debt, totalAssets = assets, totalEquity = equity, forwardPe = 6.0, freeCashflow = null)

    @Test fun farEastHorizonGetsLeverageWarning() {
        // 3360.HK: Credit Services, D/E 442 %, oma pääoma 52,9 / tase 373,2 mrd
        val f = fin("Credit Services", 441.8, 2.70e11, 3.732e11, 5.29e10)
        val r = ReturnModel.risks(f)
        assertEquals(1, r.size)
        assertEquals(Severity.MEDIUM, r[0].severity)
        assertTrue(r[0].reason.contains("Korkea velkavipu") && r[0].reason.contains("441 %") && r[0].reason.contains("omavaraisuus 14,2 %"), r[0].reason)
        // -> ei kelpaa maailman parhaiden listalle (varoitus)
        val a = ReturnModel.analyze(Holding("f", "Far East Horizon", "3360.HK"), f.copy(analystCount = 6))
        assertTrue(!WorldScreener.eligible(a, 3))
    }

    @Test fun extremeLeverageIsHigh() {
        val r = ReturnModel.risks(fin("Credit Services", 700.0, null, 1e11, 1.2e10))
        assertEquals(Severity.HIGH, r[0].severity)
    }

    @Test fun normalBankAndInsurerNoWarning() {
        // Nordea: omavaraisuus 4,4 % (pankille tavallinen), Sampo 29 %
        assertTrue(ReturnModel.risks(fin("Banks - Regional", null, 2.16e11, 7.046e11, 3.129e10)).isEmpty())
        assertTrue(ReturnModel.risks(fin("Insurance - Diversified", 34.4, 2.6e9, 2.635e10, 7.64e9)).isEmpty())
        // Synchrony: kuluttajarahoitus talletuksilla, velka/oma pääoma 103 %, omavaraisuus 13,5 % -> ei varoitusta
        assertTrue(ReturnModel.risks(fin("Credit Services", null, 1.70e10, 1.2247e11, 1.655e10)).isEmpty())
    }

    @Test fun thinBankCapitalWarns() {
        val r = ReturnModel.risks(fin("Banks - Diversified", null, null, 1e12, 3.0e10))   // 3 %
        assertTrue(r.single().reason.contains("Pankin ohut oma pääoma"))
    }

    @Test fun parsesBalanceTimeseries() {
        val body = """{"timeseries":{"result":[
          {"meta":{"type":["quarterlyTotalAssets"]},"quarterlyTotalAssets":[{"reportedValue":{"raw":3.6E11}},{"reportedValue":{"raw":3.732E11}}]},
          {"meta":{"type":["quarterlyStockholdersEquity"]},"quarterlyStockholdersEquity":[{"reportedValue":{"raw":5.29E10}}]},
          {"meta":{"type":["annualTotalAssets"]},"annualTotalAssets":[{"reportedValue":{"raw":3.6E11}}]}]}}"""
        assertEquals(3.732e11 to 5.29e10, YahooClient().parseBalance(body))
    }
}
