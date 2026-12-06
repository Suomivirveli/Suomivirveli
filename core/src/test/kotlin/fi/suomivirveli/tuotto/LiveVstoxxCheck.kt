package fi.suomivirveli.tuotto
import kotlin.test.Test
class LiveVstoxxCheck {
    @Test fun live() {
        if (System.getProperty("live") != "true") return
        val y = YahooClient()
        for (s in listOf("^OMXH25", "^OMXHPI")) {
            val r = runCatching { y.chart(s, "1mo") }
            println("VS $s -> " + r.fold({ "ok last=${it.last} ${it.currency} n=${it.closes.size} name=${it.name}" }, { "ERR ${it.message}" }))
        }
    }
}
