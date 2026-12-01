package fi.suomivirveli.tuotto
import kotlin.test.Test
class LiveTrendCheck {
    @Test fun live() {
        if (System.getProperty("live") != "true") return
        val y = YahooClient()
        for (s in listOf("NVDA", "KESKOB.HE", "TOKMAN.HE")) {
            val (c, b) = y.debugGet("https://query2.finance.yahoo.com/v10/finance/quoteSummary/$s?modules=earningsTrend")
            val tr = kotlinx.serialization.json.Json.parseToJsonElement(b).obj?.get("quoteSummary").obj?.get("result").arr?.firstOrNull().obj?.get("earningsTrend").obj?.get("trend").arr
            println("TREND $s code=$c n=${tr?.size}")
            tr?.forEach { t -> val o = t.obj!!
                println("  period=${o["period"].str} growth=${o["growth"].raw} epsTrend=${o["epsTrend"]} rev=${o["epsRevisions"]} eeN=${o["earningsEstimate"].obj?.get("numberOfAnalysts").raw} revAvg=${o["revenueEstimate"].obj?.get("avg").raw} revN=${o["revenueEstimate"].obj?.get("numberOfAnalysts").raw}".take(700)) }
        }
    }
}
