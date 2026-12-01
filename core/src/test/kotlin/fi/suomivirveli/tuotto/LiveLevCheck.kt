package fi.suomivirveli.tuotto
import kotlin.test.Test
class LiveLevCheck {
    @Test fun live() {
        if (System.getProperty("live") != "true") return
        val list = kotlinx.coroutines.runBlocking {
            PortfolioService().analyzeAll(listOf("3360.HK", "NDA-FI.HE", "SAMPO.HE", "MANTA.HE").map { Holding(it, it, it, inderesSlug = "") })
        }
        list.forEach { a -> val f = a.fundamentals
            println("LEV ${a.holding.symbol} kind=${f?.finKind} eq=${f?.equityRatio?.let { ReturnModel.fmt1(it * 100) }} lev=${f?.leveragePct?.toInt()} risks=${a.risks.map { it.reason }}") }
    }
}
