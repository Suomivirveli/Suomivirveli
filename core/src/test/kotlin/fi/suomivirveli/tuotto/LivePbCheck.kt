package fi.suomivirveli.tuotto
import kotlin.test.Test
class LivePbCheck {
    @Test fun live() {
        if (System.getProperty("live") != "true") return
        val y = YahooClient()
        for (s in listOf("NDA-FI.HE", "KESKOB.HE", "TELIA1.HE", "TELIA.ST", "SHEL.L", "NVDA", "SSABBH.HE")) {
            val (code, body) = y.debugGet("https://query2.finance.yahoo.com/v10/finance/quoteSummary/$s?modules=defaultKeyStatistics,financialData,price")
            val r = kotlinx.serialization.json.Json.parseToJsonElement(body).obj?.get("quoteSummary").obj?.get("result").arr?.firstOrNull().obj
            val ks = r?.get("defaultKeyStatistics").obj; val fd = r?.get("financialData").obj; val pr = r?.get("price").obj
            println("PB $s code=$code px=${pr?.get("regularMarketPrice").raw} ${pr?.get("currency").str} fin=${fd?.get("financialCurrency").str} pb=${ks?.get("priceToBook").raw} bvps=${ks?.get("bookValue").raw} roe=${fd?.get("returnOnEquity").raw}")
        }
        for (slug in listOf("Nordea", "Kesko", "Telia-Company")) {
            val e = InderesClient().estimate(slug)
            println("PB inderes $slug last=${e?.lastPrice} ${e?.currency}")
        }
    }
}
