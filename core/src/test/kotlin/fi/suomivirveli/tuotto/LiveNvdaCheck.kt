package fi.suomivirveli.tuotto

import kotlin.test.Test

class LiveNvdaCheck {
    @Test fun live() {
        if (System.getProperty("live") != "true") return
        val y = YahooClient()
        val f = y.fundamentals("NVDA")
        println("NV f: px=${f.price} fpe=${f.forwardPe} tpe=${f.trailingPe} fEps=${f.forwardEps} tEps=${f.trailingEps} g1=${f.growthNextYear} tp=${f.targetMeanPrice} n=${f.analystCount} dy=${f.dividendYield} fcf=${f.freeCashflow} de=${f.debtToEquity} sector=${f.sector}")
        val a = ReturnModel.analyze(Holding("n", "NVIDIA", "NVDA"), f)
        println("NV a: total=${a.expected.total?.let(ReturnModel::pct)} div=${a.expected.dividendPart} g=${a.expected.growthPart} val=${a.expected.valuationPart} model=${a.expected.modelReturn} anal=${a.expected.analystReturn} risks=${a.risks.map { it.reason }}")
        println("NV eligible=${WorldScreener(y).eligible(a)}")
        val us = y.screen("us", 100)
        val row = us.firstOrNull { it.symbol == "NVDA" }
        println("NV in us screen (${us.size} rows): ${row != null}; row=$row")
        println("NV quickScore=${row?.let { WorldScreener.quickScore(it) }}")
        val all = WorldScreener.REGIONS.flatMap { y.screen(it) }
        val scored = all.mapNotNull { r -> WorldScreener.quickScore(r)?.let { r.symbol to it } }.sortedByDescending { it.second }
        val pre = all.filter { WorldScreener.preFilter(it) }
        println("NV prefilter pass=${pre.size}, NVDA passes=${pre.any { it.symbol == "NVDA" }}")
        val t0 = System.currentTimeMillis()
        val best = kotlinx.coroutines.runBlocking { WorldScreener(y).findBest(4) }
        println("NV TIME ${(System.currentTimeMillis() - t0) / 1000} s")
        best.forEach { println("NV BEST ${it.holding.name} ${it.holding.symbol} ${it.expected.total?.let(ReturnModel::pct)} risks=${it.risks.size} anal=${it.expected.analystReturn?.let(ReturnModel::pct)}") }
        println("NV total rows=${all.size}, scored=${scored.size}, 80th quickScore=${scored.getOrNull(79)?.second}, NVDA rank=${scored.indexOfFirst { it.first == "NVDA" } + 1}")
    }
}
