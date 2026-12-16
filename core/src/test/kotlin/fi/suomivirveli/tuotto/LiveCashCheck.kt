package fi.suomivirveli.tuotto
import kotlin.test.Test
/** Ajo: -Plive=true [-Pmy="roe;pe;pb;osinko;nettovelka"] – kassavirtahaku ja (luvuilla) parempia kuin minä samalla välimuistilla. */
class LiveCashCheck {
    @Test fun live() {
        if (System.getProperty("live") != "true") return
        val w = WorldScreener()
        val r = kotlinx.coroutines.runBlocking { w.search(ScreenSettings(cashMode = true)) }
        println("CASH analyzed=${r.analyzed}/${r.toAnalyze} eligible=${r.eligible} rl=${r.rateLimited}")
        r.ranked.forEach { x -> val a = x.analysis; val k = KeyFigures.of(a)
            println("CASH ${x.rank}. ${a.holding.name} (${a.holding.symbol}) exp=${a.expected.total?.let(ReturnModel::pct)} pe=${k.forwardPe} conv=${k.cashConversion} gear=${k.netGearing} ${a.dividendSchedule?.text()} | ${x.note}") }
        val v = (System.getProperty("my") ?: return).split(";").map { it.toDoubleOrNull() }
        val b = kotlinx.coroutines.runBlocking { w.search(ScreenSettings(beatMe = true, my = MyFigures(v[0], v[1], v[2], v[3], v[4]))) }
        println("BEAT analyzed=${b.analyzed}/${b.toAnalyze} beatAll=${b.beatAll} near=${b.beatNear} rl=${b.rateLimited}")
        b.ranked.forEach { x -> println("BEAT ${x.rank}. [${x.group}] ${x.analysis.holding.name} exp=${x.analysis.expected.total?.let(ReturnModel::pct)} | ${x.note}") }
    }
}
