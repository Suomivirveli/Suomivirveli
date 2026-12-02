package fi.suomivirveli.tuotto
import kotlin.test.Test
class LiveRelCheck {
    @Test fun live() {
        if (System.getProperty("live") != "true") return
        val list = kotlinx.coroutines.runBlocking { PortfolioService().analyzeAll(DefaultPortfolio.holdings + listOf(Holding("lt", "Lassila & Tikanoja", "LASTIK.HE", inderesSlug = "Lassila-Tikanoja"), Holding("lt2", "Lassila & Tikanoja (haku)", "LASTIK.HE", inderesSlug = CompanyResolver().searchBlocking("Lassila").firstOrNull { it.yahooSymbol == "LASTIK.HE" }?.inderesSlug))) }
        list.forEach { a ->
            val r = Reliability.of(a); val k = KeyFigures.of(a)
            println("REL ${a.holding.name.padEnd(17)} ${r.level.label.padEnd(11)} s=${r.score} rev90=${k.epsRevision90d?.let(ReturnModel::pct)} n=${k.analysts} rev=${k.revenue?.let { KeyFigures.money(it, k.revenueCurrency) }} ${k.revenueYear} | ${r.reasons.joinToString(" ")}".take(330))
        }
    }
}
