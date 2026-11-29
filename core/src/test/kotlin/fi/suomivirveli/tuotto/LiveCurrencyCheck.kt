package fi.suomivirveli.tuotto

import kotlin.test.Test

class LiveCurrencyCheck {
    @Test fun live() {
        if (System.getProperty("live") != "true") return
        val y = YahooClient()
        for (s in listOf("TELIA1.HE", "TELIA.ST", "SSABBH.HE", "NDA-FI.HE")) {
            val f = runCatching { y.fundamentals(s) }.getOrElse { println("CUR $s ERR $it"); null } ?: continue
            println("CUR $s px=${f.price} ${f.currency} fin=${f.financialCurrency} tp=${f.targetMeanPrice} n=${f.analystCount} fpe=${f.forwardPe} tpe=${f.trailingPe} fEps=${f.forwardEps} tEps=${f.trailingEps} dy=${f.dividendYield} payout=${f.payoutRatio}")
        }
        val e = InderesClient().estimate("Telia-Company")
        println("CUR inderes Telia tp=${e?.targetPrice} last=${e?.lastPrice} eps=${e?.eps} dps=${e?.dps}")
        val h = Holding("t", "Telia", "TELIA1.HE", inderesSlug = "Telia-Company")
        val a = kotlinx.coroutines.runBlocking { PortfolioService(y).analyzeAll(listOf(h)) }.first()
        println("CUR TELIA analysis total=${a.expected.total?.let(ReturnModel::pct)} pe=${a.expected.forwardPe} div=${a.expected.dividendPart} anal=${a.expected.analystReturn?.let(ReturnModel::pct)} est=${a.estimates.map { "${it.source} tp=${it.targetPrice} ${it.currency} from=${it.convertedFrom}" }}")
        println("CUR fx SEKEUR " + runCatching { y.chart("SEKEUR=X", "5d").last }.getOrElse { it.toString() })
    }
}
