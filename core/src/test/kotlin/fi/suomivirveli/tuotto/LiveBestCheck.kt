package fi.suomivirveli.tuotto
import kotlin.test.Test
class LiveBestCheck {
    @Test fun live() {
        if (System.getProperty("live") != "true") return
        val t0 = System.currentTimeMillis()
        val r = kotlinx.coroutines.runBlocking { WorldScreener().search(ScreenSettings(bestMode = true)) { p -> } }
        println("BEST s=${(System.currentTimeMillis() - t0) / 1000} scanned=${r.scanned} toAnalyze=${r.toAnalyze} analyzed=${r.analyzed} eligible=${r.eligible} rl=${r.rateLimited} failed=${r.failedRegions}")
        r.ranked.forEach { x -> val a = x.analysis; val k = KeyFigures.of(a)
            println("BEST ${x.rank}. ${a.holding.name} (${a.holding.symbol}) Ø${x.avgRank} exp=${a.expected.total?.let(ReturnModel::pct)} pe=${k.forwardPe} roe=${k.roe} rev=${a.fundamentals?.epsRevision90d} gear=${k.netGearing}") }
    }
}
