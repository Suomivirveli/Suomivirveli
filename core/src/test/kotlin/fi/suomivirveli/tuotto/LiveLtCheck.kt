package fi.suomivirveli.tuotto
import kotlin.test.Test
class LiveLtCheck {
    @Test fun live() {
        if (System.getProperty("live") != "true") return
        val y = YahooClient()
        val f = y.fundamentals("LASTIK.HE")
        println("LT px=${f.price} ${f.currency} est=${f.estimateCurrency} fEps=${f.forwardEps} tEps=${f.trailingEps} epsNow=${f.epsNextYearNow} eps90=${f.epsNextYear90d} n=${f.epsAnalysts}/${f.analystCount} revNext=${f.revenueEstimateNextYear} revThis=${f.revenueEstimateThisYear} totalRev=${f.totalRevenue} fpe=${f.forwardPe}")
        val (c, b) = y.debugGet("https://query2.finance.yahoo.com/v10/finance/quoteSummary/LASTIK.HE?modules=earningsTrend")
        val tr = kotlinx.serialization.json.Json.parseToJsonElement(b).obj?.get("quoteSummary").obj?.get("result").arr?.firstOrNull().obj?.get("earningsTrend").obj?.get("trend").arr
        tr?.forEach { t -> val o = t.obj!!; println("LT period=${o["period"].str} end=${o["endDate"].str} avg=${o["earningsEstimate"].obj?.get("avg").raw} trendNow=${o["epsTrend"].obj?.get("current").raw}") }
        val e = InderesClient().estimate("Lassila-Tikanoja")
        println("LT inderes eps=${e?.eps} last=${e?.lastPrice}")
    }
}
