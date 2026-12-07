package fi.suomivirveli.tuotto
import kotlin.test.Test
class LiveIndustryCheck {
    @Test fun live() {
        if (System.getProperty("live") != "true") return
        val extra = listOf("NVDA", "PBR", "3360.HK", "HAUTO.OL", "LASTIK.HE", "NESTE.HE", "ELISA.HE", "KNEBV.HE", "ORNBV.HE", "NOKIA.HE", "STERV.HE", "WRT1V.HE", "CTY1S.HE", "HARVIA.HE")
            .map { Holding(it, it, it, inderesSlug = "") }
        val list = kotlinx.coroutines.runBlocking { PortfolioService().analyzeAll(DefaultPortfolio.holdings + extra) }
        list.forEach { a -> println("IND ${a.holding.symbol.padEnd(11)} ${Industry.of(a)}   [${a.fundamentals?.sector} / ${a.fundamentals?.industry}]") }
    }
}
