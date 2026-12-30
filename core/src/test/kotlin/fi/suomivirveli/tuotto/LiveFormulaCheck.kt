package fi.suomivirveli.tuotto
import kotlin.test.Test
class LiveFormulaCheck {
    @Test fun live() {
        if (System.getProperty("live") != "true") return
        val w = WorldScreener()
        for ((name, st) in listOf("MAGIC" to ScreenSettings(magic = true), "PEGY" to ScreenSettings(pegy = true), "BOTH" to ScreenSettings(magic = true, pegy = true))) {
            val r = kotlinx.coroutines.runBlocking { w.search(st) }
            println("$name analyzed=${r.analyzed}/${r.toAnalyze} eligible=${r.eligible} rl=${r.rateLimited}")
            r.ranked.forEach { x -> val a = x.analysis
                println("$name ${x.rank}. ${a.holding.name} (${a.holding.symbol}) ${a.fundamentals?.country} exp=${a.expected.total?.let(ReturnModel::pct)} | ${x.note}") }
        }
    }
}
