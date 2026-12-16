package fi.suomivirveli.tuotto
import kotlin.test.Test
class LiveCompareCheck {
    @Test fun live() {
        if (System.getProperty("live") != "true") return
        val st = ScreenSettings.bestFive().copy(bestMode = false, sortMode = SortMode.EXPECTED, count = 10)
        val r = kotlinx.coroutines.runBlocking { WorldScreener().search(st) }
        println("CMP analyzed=${r.analyzed}/${r.toAnalyze} eligible=${r.eligible} rl=${r.rateLimited}")
        r.ranked.forEach { x -> val a = x.analysis; val k = KeyFigures.of(a); val e = a.expected; val f = a.fundamentals
            val fcfY = f?.freeCashflow?.let { if (it > 0) "pos" else "neg" }
            println("CMP ${x.rank}. ${a.holding.name} (${a.holding.symbol}) exp=${e.total?.let(ReturnModel::pct)} div=${e.dividendPart} growth=${e.growthPart} val=${e.valuationPart} pe=${k.forwardPe} roe=${k.roe} rev=${f?.epsRevision90d} fcfY=$fcfY") }
    }
}
