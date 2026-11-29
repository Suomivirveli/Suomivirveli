// Copyright (c) 2026 Rauno Asp. All rights reserved.
package fi.suomivirveli.tuotto

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Hakutulos: kaikki mitä yhtiön lisäämiseen tarvitaan. */
data class CompanyCandidate(
    val name: String,
    val yahooSymbol: String,
    val inderesSlug: String?,
    val price: Double? = null,
    val currency: String? = null,
    val exchange: String? = null,
)

/**
 * Muuttaa käyttäjän syötteen (nimi tai tunnus, esim. "Neste", "NESTE", "Wärtsilä", "AAPL")
 * valmiiksi yhtiöksi: nimi, Yahoo-tunnus ja Inderes-tunniste.
 *
 * 1. Inderesin yhtiöhakemisto (pohjoismaiset yhtiöt) – nimen alku.
 * 2. Jos syöte näyttää tunnukselta: Yahoo-kurssirajapinta (TUNNUS.HE, TUNNUS, TUNNUS.ST).
 * 3. Yahoo-nimihaku (kaikki pörssit).
 */
class CompanyResolver(
    private val yahoo: YahooClient = YahooClient(),
    private val inderes: InderesClient = InderesClient(),
) {
    suspend fun search(query: String): List<CompanyCandidate> = withContext(Dispatchers.IO) { searchBlocking(query) }

    fun searchBlocking(query: String): List<CompanyCandidate> {
        val q = query.trim()
        if (q.isEmpty()) return emptyList()
        val out = LinkedHashMap<String, CompanyCandidate>()

        // 1) Tunnus suoraan Yahoosta
        if (looksLikeTicker(q)) {
            val tries = if (q.contains('.')) listOf(q.uppercase()) else listOf("${q.uppercase()}.HE", q.uppercase(), "${q.uppercase()}.ST")
            for (sym in tries) {
                val c = runCatching { yahoo.chart(sym, "5d") }.getOrNull() ?: continue
                if (c.instrumentType != null && c.instrumentType != "EQUITY") continue
                val name = cleanName(c.name ?: sym)
                val slug = findInderes(listOfNotNull(c.name, c.shortName).map(::cleanName), sym)
                out[sym] = CompanyCandidate(name, sym, slug, c.last, c.currency, sym.substringAfterLast('.', ""))
                break
            }
        }

        // 2) Inderesin hakemisto nimellä
        val dir = runCatching { inderes.searchDirectory(q) }.getOrDefault(emptyList())
        for (e in dir) {
            val sym = InderesClient.yahooSymbol(e.symbol, e.region) ?: continue
            if (sym in out) continue
            out[sym] = CompanyCandidate(e.name, sym, e.slug, exchange = e.region)
        }

        // 3) Yahoo-nimihaku (myös ulkomaiset)
        if (out.size < 3) {
            val seen = out.values.map { InderesClient.matchKey(it.name) }.toMutableSet()
            for (h in yahoo.search(q).sortedBy { symbolRank(it.symbol) }) {
                if (h.symbol in out) continue
                val name = cleanName(h.name)
                // Sama yhtiö toisessa pörssissä (OTC, Saksa jne.) -> ohitetaan
                // (Helsingin listaus pidetään aina, koska se on euroissa.)
                if (!seen.add(InderesClient.matchKey(name)) && !h.symbol.endsWith(".HE")) continue
                val slug = if (h.symbol.endsWith(".HE")) findInderes(listOfNotNull(h.name, h.shortName).map(::cleanName), h.symbol) else null
                out[h.symbol] = CompanyCandidate(name, h.symbol, slug, exchange = h.exchange)
                if (out.size >= 6) break
            }
        }
        return out.values.sortedBy { symbolRank(it.yahooSymbol) }.take(6)
    }

    /**
     * Valmistelee lisättävän yhtiön: jos valitulla listauksella ei ole Yahoossa ennusteita,
     * etsitään saman yhtiön toinen listaus (esim. SSABBH.HE -> SSAB-B.ST) ennusteiden lähteeksi.
     */
    fun toHolding(c0: CompanyCandidate, id: String, avgPrice: Double? = null): Holding {
        // Pohjoismaiselle yhtiölle etsitään Inderes-tunniste, jos sitä ei vielä ole
        val c = if (c0.inderesSlug == null && symbolRank(c0.yahooSymbol) <= 2)
            c0.copy(inderesSlug = findInderes(listOf(c0.name), c0.yahooSymbol)) else c0
        var dataSymbol: String? = null
        val hasInderes = c.inderesSlug != null && runCatching { inderes.estimate(c.inderesSlug) }.getOrNull() != null
        if (!hasInderes) {
            val f = runCatching { yahoo.fundamentals(c.yahooSymbol) }.getOrNull()
            // Etsitään toista listausta vain, jos Yahoo vastasi mutta ennusteet puuttuvat
            if (f != null && f.forwardPe == null && f.targetMeanPrice == null) {
                val key = InderesClient.matchKey(c.name)
                dataSymbol = yahoo.search(c.name)
                    .filter { it.symbol != c.yahooSymbol && InderesClient.matchKey(cleanName(it.name)) == key }
                    .sortedBy { symbolRank(it.symbol) }
                    .take(3)
                    .firstOrNull { h -> runCatching { yahoo.fundamentals(h.symbol) }.getOrNull()?.forwardPe != null }
                    ?.symbol
            }
        }
        return Holding(
            id = id, name = c.name, symbol = c.yahooSymbol, avgPrice = avgPrice,
            inderesSlug = c.inderesSlug ?: "", dataSymbol = dataSymbol,
            note = dataSymbol?.let { "Ennusteet listaukselta $it" },
        )
    }

    /** Etsii Inderes-tunnisteen nimien perusteella ja varmistaa sen tunnuksella, jos mahdollista. */
    private fun findInderes(names: List<String>, yahooSymbol: String): String? {
        for (name in names.distinct()) {
            val hits = runCatching { inderes.searchDirectory(name) }.getOrDefault(emptyList())
            val hit = hits.firstOrNull { InderesClient.yahooSymbol(it.symbol, it.region).equals(yahooSymbol, ignoreCase = true) }
                ?: hits.firstOrNull { InderesClient.matchKey(it.name) == InderesClient.matchKey(name) }
            if (hit != null) return hit.slug
        }
        return null
    }

    companion object {
        fun looksLikeTicker(q: String): Boolean =
            !q.contains(' ') && q.length <= 12 && Regex("^[A-Za-z0-9.\\-^]+$").matches(q) &&
                (q.contains('.') || q == q.uppercase())

        /** "Neste Oyj" -> "Neste", "SSAB AB (publ)" -> "SSAB" */
        fun cleanName(n: String): String = n
            .replace(Regex("\\((publ)\\)", RegexOption.IGNORE_CASE), "")
            .trim().trimEnd(',', ';', ' ')
            .replace(Regex("\\s+(Oyj|Abp|Plc|Oy|AB|ASA|A/S|Corporation|Corp\\.?|Inc\\.?|Ltd\\.?)\\s*$", RegexOption.IGNORE_CASE), "")
            .trim().trimEnd(',', ';', ' ')

        /** Helsinki ensin, sitten muut Pohjoismaat, USA (ei päätettä), muut. */
        fun symbolRank(symbol: String): Int = when (symbol.substringAfterLast('.', "").uppercase()) {
            "HE" -> 0
            "ST" -> 1
            "OL", "CO" -> 2
            "" -> 3
            else -> 4
        }
    }
}
