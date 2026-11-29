package fi.suomivirveli.tuotto

import kotlinx.coroutines.runBlocking
import kotlin.test.Test

/** Live-tarkistus verkkoa vasten. Ajetaan vain: ./gradlew :core:test -Plive=true */
class LiveInderesCheck {
    @Test fun live() {
        if (System.getProperty("live") != "true") return
        val list = runBlocking { PortfolioService().analyzeAll(DefaultPortfolio.holdings) }
        for (a in list) {
            val e = a.expected
            println(String.format("%-18s %-24s total=%s pe=%s div=%s g=%s val=%s anal=%s | %s | risks=%s",
                a.holding.name, e.source, e.total?.let { ReturnModel.pct(it) }, e.forwardPe?.let { ReturnModel.fmt1(it) },
                e.dividendPart?.let { ReturnModel.pct(it) }, e.growthPart?.let { ReturnModel.pct(it) },
                e.valuationPart?.let { ReturnModel.pct(it) }, e.analystReturn?.let { ReturnModel.pct(it) },
                a.estimates.joinToString { "${it.source} ${it.recommendation} TP ${it.targetPrice} eps ${it.eps}" },
                a.risks.map { it.reason }))
        }
    }
}
