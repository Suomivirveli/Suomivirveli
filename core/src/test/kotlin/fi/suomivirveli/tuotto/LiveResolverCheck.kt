package fi.suomivirveli.tuotto

import kotlin.test.Test

class LiveResolverCheck {
    @Test fun live() {
        if (System.getProperty("live") != "true") return
        val r = CompanyResolver()
        for (q in listOf("Neste", "NESTE", "Wärtsilä", "wartsila", "Nokian Renkaat", "Elisa", "kone", "SSAB", "Volvo", "AAPL", "Apple", "Harvia", "nordea")) {
            val t0 = System.currentTimeMillis()
            val res = r.searchBlocking(q)
            println("Q '$q' (${System.currentTimeMillis() - t0} ms): " + res.joinToString(" | ") { "${it.name} ${it.yahooSymbol} slug=${it.inderesSlug}" })
        }
        val t0 = System.currentTimeMillis()
        println("W: " + r.toHolding(CompanyCandidate("Wärtsilä", "WRT1V.HE", "Wartsila"), "w") + " ${System.currentTimeMillis() - t0} ms")
        for (q in listOf("SSAB", "Neste", "Olvi")) {
            val c = r.searchBlocking(q).first()
            println("H '$q': " + r.toHolding(c, "x"))
        }
    }
}
