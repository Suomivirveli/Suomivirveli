package fi.suomivirveli.tuotto
import kotlin.test.Test
class LivePbrCheck {
    @Test fun live() {
        if (System.getProperty("live") != "true") return
        val list = kotlinx.coroutines.runBlocking { PortfolioService().analyzeAll(listOf("PBR", "TSM", "NVO", "KESKOB.HE").map { Holding(it, it, it, inderesSlug = if (it == "KESKOB.HE") "Kesko" else "") }) }
        list.forEach { a -> val k = KeyFigures.of(a)
            println("PBR ${a.holding.symbol} rev=${k.revenue?.let { KeyFigures.money(it, k.revenueCurrency) }} ${k.revenueYear} eps=${k.eps?.let(ReturnModel::fmt2)} ${k.epsCurrency} pe=${k.forwardPe?.let(ReturnModel::fmt1)} div=${k.dividendYield?.let { ReturnModel.fmt1(it * 100) }}%") }
    }
}
