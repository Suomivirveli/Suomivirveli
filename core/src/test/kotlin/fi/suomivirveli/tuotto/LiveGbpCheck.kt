package fi.suomivirveli.tuotto
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
class LiveGbpCheck {
    @Test fun live() {
        if (System.getProperty("live") != "true") return
        val y = YahooClient()
        val norm = CurrencyNormalizer(y::fxRate)
        for (s in listOf("DOTD.L", "SHEL.L", "BARC.L")) {
            val f = norm.fundamentals(y.fundamentals(s))
            println("GBP $s px=${f.price} ${f.currency} fpe=${f.forwardPe?.let(ReturnModel::fmt1)} tp=${f.targetMeanPrice}")
        }
        val sc = WorldScreener(y)
        val page = y.screenPage("gb", listOf("LSE"), 0.0, null, 0, 250)!!.second
        page.filter { it.symbol in setOf("HSBA.L", "SHEL.L", "BARC.L") }.forEach { println("GBP cap ${it.symbol} ${sc.capUsd(it)?.let { c -> (c / 1e9).toLong() }} mrd USD") }
        val r = runBlocking { sc.search(ScreenSettings(regions = setOf("gb"), count = 6)) }
        println("GBP result scanned=${r.scanned} analyzed=${r.analyzed}/${r.toAnalyze} rl=${r.rateLimited}")
        r.best.forEach { println("GBP BEST ${it.holding.name} ${it.holding.symbol} ${it.expected.total?.let(ReturnModel::pct)} pe=${it.expected.forwardPe?.let(ReturnModel::fmt1)} anal=${it.expected.analystReturn?.let(ReturnModel::pct)}") }
        println("GBP dotdigital in rows? " + r.best.any { it.holding.symbol == "DOTD.L" })
    }
}
