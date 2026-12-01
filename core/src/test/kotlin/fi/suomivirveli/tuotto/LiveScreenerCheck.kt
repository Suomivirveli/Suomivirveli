package fi.suomivirveli.tuotto

import kotlinx.coroutines.runBlocking
import kotlin.test.Test

/** Live: ./gradlew -PcoreOnly=true -Plive=true :core:test --tests '*LiveScreenerCheck*' [-Pscreen=small|default] */
class LiveScreenerCheck {
    @Test fun live() {
        if (System.getProperty("live") != "true") return
        val mode = System.getProperty("screen") ?: "default"
        val settings = when (mode) {
            "small" -> ScreenSettings(minCapUsd = 3e8, maxCapUsd = 2e9, minAnalysts = 1, count = 10)
            "smallnordic" -> ScreenSettings(minCapUsd = 5e7, maxCapUsd = 2e9, regions = setOf("fi", "se", "no", "dk"), minAnalysts = 1, count = 10)
            else -> ScreenSettings()
        }
        val sc = WorldScreener()
        val t0 = System.currentTimeMillis()
        var last = ""
        val r = runBlocking { sc.search(settings) { p -> val s = "${p.step}"; if (s != last) { println("STEP $s"); last = s } } }
        println("RESULT mode=$mode time=${(System.currentTimeMillis() - t0) / 1000}s scanned=${r.scanned} covered=${r.covered} toAnalyze=${r.toAnalyze} analyzed=${r.analyzed} eligible=${r.eligible} rateLimited=${r.rateLimited} failed=${r.failedRegions}")
        r.best.forEachIndexed { i, a ->
            println("BEST ${i + 1}. ${a.holding.name} ${a.holding.symbol} (${a.holding.note}) ${a.expected.total?.let(ReturnModel::pct)} src=${a.expected.source} n=${a.fundamentals?.analystCount} pe=${a.expected.forwardPe?.let(ReturnModel::fmt1)} g=${a.expected.growthPart?.let(ReturnModel::pct)} anal=${a.expected.analystReturn?.let(ReturnModel::pct)}")
        }
    }
}
