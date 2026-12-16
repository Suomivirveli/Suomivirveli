package fi.suomivirveli.tuotto
import kotlin.test.Test
class LiveLimitCheck {
    @Test fun live() {
        if (System.getProperty("live") != "true") return
        val st = ScreenSettings(regions = setOf("fi", "se", "no", "dk"), minCapUsd = 3e8, minAnalysts = 1,
            minDividendYield = 0.04, minRoe = 0.12, maxPe = 12.0, maxPb = 2.5, minExpected = 0.10)
        val r = kotlinx.coroutines.runBlocking { WorldScreener().search(st) }
        println("LIM analyzed=${r.analyzed} eligible=${r.eligible} rl=${r.rateLimited}")
        r.best.forEach { a -> val k = KeyFigures.of(a)
            println("LIM ${a.holding.name} (${a.holding.symbol}) exp=${a.expected.total?.let(ReturnModel::pct)} div=${k.dividendYield} roe=${k.roe} pe=${k.forwardPe} pb=${k.priceToBook}") }
    }
}
