package fi.suomivirveli.tuotto
import kotlin.test.Test
class LiveIndexCheck {
    @Test fun live() {
        if (System.getProperty("live") != "true") return
        val w = WorldScreener()
        val r = kotlinx.coroutines.runBlocking { w.compareIndices() }
        println("IDX rl=${r.rateLimited} failed=${r.failed}")
        (r.rows + r.world).forEach { x ->
            println("IDX ${x.name}: exp=${x.expected?.let(ReturnModel::pct)} div=${x.dividend?.let(ReturnModel::pct)} g=${x.growth?.let(ReturnModel::pct)} val=${x.valuation?.let(ReturnModel::pct)} pe=${x.pe?.let(ReturnModel::fmt1)} n=${x.withExpected}/${x.companies} cov=${x.capCoverage?.let(ReturnModel::pct0)} " +
                "buf=${x.buffett?.let { ReturnModel.pct0(it.ratio) + " cap=" + (it.marketCapUsd / 1e9).toLong() + " gdp=" + (it.gdpUsd / 1e9).toLong() + " y=" + it.gdpYear + " n=" + it.companies }} top=${x.top.joinToString { it.first + " " + ReturnModel.pct0(it.second) }}") }
        if (System.getProperty("my") == "skip") return
        val b = kotlinx.coroutines.runBlocking { w.search(ScreenSettings(buffett = true)) }
        println("BUF analyzed=${b.analyzed}/${b.toAnalyze} eligible=${b.eligible} rl=${b.rateLimited}")
        b.ranked.forEach { x -> val a = x.analysis
            println("BUF ${x.rank}. ${a.holding.name} (${a.holding.symbol}) ${a.fundamentals?.country} exp=${a.expected.total?.let(ReturnModel::pct)} | ${x.note}") }
    }
}
