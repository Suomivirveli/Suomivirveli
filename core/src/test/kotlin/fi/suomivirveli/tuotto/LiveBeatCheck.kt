package fi.suomivirveli.tuotto
import kotlin.test.Test
/** Ajo: -Plive=true -Dmy="roe;pe;pb;osinko;nettovelka" (luvut annetaan ajossa, ei koodissa). */
class LiveBeatCheck {
    @Test fun live() {
        if (System.getProperty("live") != "true") return
        val v = (System.getProperty("my") ?: return).split(";").map { it.toDoubleOrNull() }
        val st = ScreenSettings(beatMe = true, my = MyFigures(v[0], v[1], v[2], v[3], v[4]))
        val r = kotlinx.coroutines.runBlocking { WorldScreener().search(st) }
        println("BEAT analyzed=${r.analyzed}/${r.toAnalyze} eligible=${r.eligible} beatAll=${r.beatAll} rl=${r.rateLimited}")
        r.ranked.forEach { x -> val a = x.analysis; val k = KeyFigures.of(a)
            println("BEAT ${x.rank}. ${a.holding.name} (${a.holding.symbol}) exp=${a.expected.total?.let(ReturnModel::pct)} roe=${k.roe} pe=${k.forwardPe} pb=${k.priceToBook} div=${k.dividendYield} gear=${k.netGearing} | ${x.note}") }
    }
}
