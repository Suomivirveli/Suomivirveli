package fi.suomivirveli.tuotto
import kotlin.test.Test
class LiveNvdaCheck {
    @Test fun live() {
        if (System.getProperty("live") != "true") return
        val y = YahooClient()
        for (s in listOf("NVDA", "WDC")) {
            val f = y.fundamentals(s)
            println("NV $s price=${f.price} cur=${f.currency} fwdEps=${f.forwardEps} trEps=${f.trailingEps} fwdPe=${f.forwardPe} trPe=${f.trailingPe} g1y=${f.growthNextYear} epsNext=${f.epsNextYearNow} target=${f.targetMeanPrice}")
            val (c, b) = y.debugGet("https://query2.finance.yahoo.com/v10/finance/quoteSummary/$s?modules=earningsTrend")
            Regex("\"period\":\"([^\"]+)\".{0,400}?\"growth\":\\{\"raw\":([-0-9.Ee]+)").findAll(b).forEach { println("NV $s trend ${it.groupValues[1]} growth=${it.groupValues[2]}") }
        }
    }
}
