package fi.suomivirveli.tuotto
import kotlin.test.Test
class LiveCapCheck {
    @Test fun live() {
        if (System.getProperty("live") != "true") return
        val y = YahooClient()
        for (s in listOf("ISP.MI", "UCG.MI", "OSB.L", "NDA-FI.HE", "PAG.L")) {
            val (c, b) = y.debugGet("https://query2.finance.yahoo.com/v10/finance/quoteSummary/$s?modules=price")
            val cap = Regex("\"marketCap\":\\{\"raw\":([0-9.E]+)").find(b)?.groupValues?.get(1)
            val cur = Regex("\"currency\":\"([A-Za-z]+)\"").find(b)?.groupValues?.get(1)
            println("CAP $s $c cap=$cap cur=$cur")
        }
    }
}
