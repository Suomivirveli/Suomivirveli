package fi.suomivirveli.tuotto
import kotlin.test.Test
class LiveDivCheck {
    @Test fun live() {
        if (System.getProperty("live") != "true") return
        val list = kotlinx.coroutines.runBlocking { PortfolioService().analyzeAll(DefaultPortfolio.holdings) }
        list.forEach { println("DIV ${it.holding.name.padEnd(16)} ${it.dividendSchedule?.text()}") }
        val r = kotlinx.coroutines.runBlocking { WorldScreener().search(ScreenSettings(regions = setOf("fi", "se", "no", "dk"), minCapUsd = 3e8, divPerYear = 4, minAnalysts = 1)) }
        println("DIV screen 4x Nordics: analyzed=${r.analyzed} eligible=${r.eligible} rl=${r.rateLimited}")
        r.best.forEach { println("DIV BEST ${it.holding.name} ${it.holding.symbol} ${it.expected.total?.let(ReturnModel::pct)} ${it.dividendSchedule?.text()}") }
        val r2 = kotlinx.coroutines.runBlocking { WorldScreener().search(ScreenSettings(regions = setOf("fi"), minCapUsd = 1e8, divMonths = setOf(3), minAnalysts = 1)) }
        r2.best.forEach { println("DIV BEST-MAR ${it.holding.name} ${it.expected.total?.let(ReturnModel::pct)} ${it.dividendSchedule?.text()}") }
    }
}
