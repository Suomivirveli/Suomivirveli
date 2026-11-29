package fi.suomivirveli.tuotto

import kotlinx.coroutines.runBlocking
import kotlin.test.Test

class LiveScreenerCheck {
    @Test fun live() {
        if (System.getProperty("live") != "true") return
        val y = YahooClient()
        val rows = y.screen("fi", 10)
        println("SCREEN fi: ${rows.size} " + rows.take(5).joinToString { "${it.symbol} pe=${it.forwardPe} dy=${it.dividendYield} epsF=${it.epsForward} epsT=${it.epsTrailing}" })
        if (rows.isEmpty()) return
        val t0 = System.currentTimeMillis()
        val best = runBlocking { WorldScreener(y).findBest(4) { p -> if (p.done == p.total) println("PROGRESS ${p.step} ${p.done}/${p.total}") } }
        println("TIME ${(System.currentTimeMillis() - t0) / 1000} s")
        best.forEach { a ->
            println("BEST ${a.holding.name} ${a.holding.symbol} (${a.holding.note}) total=${a.expected.total?.let { ReturnModel.pct(it) }} pe=${a.expected.forwardPe} src=${a.expected.source} risks=${a.risks.map { it.reason }}")
            AnalysisWriter.write(a).forEach { (t, b) -> println("   [$t] $b") }
        }
    }
}
