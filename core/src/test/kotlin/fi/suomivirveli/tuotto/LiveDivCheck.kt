package fi.suomivirveli.tuotto
import kotlin.test.Test
class LiveDivCheck {
    @Test fun live() {
        if (System.getProperty("live") != "true") return
        val list = kotlinx.coroutines.runBlocking { PortfolioService().analyzeAll(DefaultPortfolio.holdings) }
        list.forEach { println("DIV ${it.holding.name.padEnd(16)} ${it.dividendSchedule?.text()}") }
        val r2 = kotlinx.coroutines.runBlocking { WorldScreener().search(ScreenSettings(regions = setOf("fi"), minCapUsd = 1e8, divMonths = setOf(4), divByPayment = true, minAnalysts = 1)) }
        r2.best.forEach { println("DIV BEST-PAY-APR ${it.holding.name} ${it.expected.total?.let(ReturnModel::pct)} ${it.dividendSchedule?.text()}") }
    }
}
