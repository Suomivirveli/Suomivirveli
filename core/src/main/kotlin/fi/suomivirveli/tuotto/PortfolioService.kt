// Copyright (c) 2026 Rauno Asp. All rights reserved.
package fi.suomivirveli.tuotto

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

class PortfolioService(
    private val yahoo: YahooClient = YahooClient(),
    private val inderes: InderesClient = InderesClient(),
) {

    /** Hakee kaikki yhtiöt rinnakkain ja palauttaa analyysit parhaasta tuotto-odotuksesta alkaen. */
    suspend fun analyzeAll(holdings: List<Holding>, defaultFairPe: Double = ReturnModel.DEFAULT_FAIR_PE): List<Analysis> =
        withContext(Dispatchers.IO) {
            val gate = Semaphore(3)
            // Osinkokalenteri haetaan rinnakkain ennusteiden kanssa, ettei se hidasta niitä
            val calJob = async { runCatching { inderes.dividendCalendar() }.getOrDefault(emptyMap()) }
            val cache = mutableMapOf<String, Result<Fundamentals>>()
            val unique = holdings.map { (it.dataSymbol ?: it.symbol).uppercase() }.distinct()
            val quoteSymbols = holdings.filter { it.dataSymbol != null }.map { it.symbol.uppercase() }.distinct()
            val quotes = coroutineScope {
                quoteSymbols.map { s -> async { gate.withPermit { s to runCatching { yahoo.chart(s, "5d") }.getOrNull() } } }
                    .awaitAll().toMap()
            }
            coroutineScope {
                unique.map { sym -> async { gate.withPermit { sym to runCatching { yahoo.fundamentals(sym) } } } }
                    .awaitAll().forEach { (s, r) -> cache[s] = r }
            }
            // Uusintayritys: tunnusluvut jäivät saamatta (esim. Yahoon pyyntörajoitus) -> tauko ja yksi kerrallaan
            val failed = cache.filter { (_, r) -> r.isFailure || r.getOrNull()?.fetchProblem != null }.keys
            if (failed.isNotEmpty()) {
                kotlinx.coroutines.delay(3_000)
                for (sym in failed) {
                    val r = runCatching { yahoo.fundamentals(sym) }
                    if (r.getOrNull()?.fetchProblem == null && r.isSuccess) cache[sym] = r
                    else if (yahoo.rateLimited) break
                }
            }
            // Inderes: haetaan kerran per yhtiö
            val slugs = holdings.mapNotNull { slugFor(it) }.distinct()
            val inderesCache = coroutineScope {
                slugs.map { s -> async { gate.withPermit { s to runCatching { inderes.estimate(s) }.getOrNull() } } }
                    .awaitAll().toMap()
            }
            val norm = CurrencyNormalizer(yahoo::fxRate)
            val list = holdings.map { h ->
                val raw = cache[(h.dataSymbol ?: h.symbol).uppercase()]!!
                val r = raw.map { norm.fundamentals(it) }
                // Ennusteet muunnetaan sen kurssin valuuttaan, jota malli käyttää
                val priceCurrency = r.getOrNull()?.currency
                val ests = listOfNotNull(
                    slugFor(h)?.let { inderesCache[it] }?.let { e -> if (priceCurrency == null) e else norm.estimate(e, priceCurrency) }
                        ?.takeIf { norm.sameCompany(it, r.getOrNull()) },   // väärä tunniste -> ei toisen yhtiön ennusteita
                    h.op?.toEstimate(),
                )
                val err = if (r.isFailure && ests.isEmpty()) r.exceptionOrNull()?.message else null
                val quote = if (h.dataSymbol != null) quotes[h.symbol.uppercase()] else null
                ReturnModel.analyze(h, r.getOrNull(), defaultFairPe, err, ests, quote = quote)
            }
            // Osinkoaikataulu: Inderesin kalenteri (irtoamis- ja maksupäivät), muuten Yahoo (vain irtoaminen)
            // Enintään 20 s: osinkotiedot eivät saa koskaan estää ennusteiden näyttämistä
            val sched = withTimeoutOrNull(20_000) {
                val cal = calJob.await()
                coroutineScope {
                    list.map { it.holding.dataSymbol ?: it.holding.symbol }.distinct().map { sym ->
                        async { gate.withPermit { sym to (cal[sym.uppercase()]?.let { DividendSchedule.fromEvents(it) }
                            ?: yahooDividends(sym)) } }
                    }.awaitAll().toMap()
                }
            } ?: emptyMap<String, DividendSchedule?>().also { calJob.cancel() }
            ReturnModel.sort(list.map { a -> a.copy(dividendSchedule = sched[a.holding.dataSymbol ?: a.holding.symbol]) })
        }

    /**
     * Yahoon osinkohistoria (vain yhtiöille, joita Inderesin kalenterissa ei ole). Muistissa 24 h, jotta
     * päivitys ei tuplaa Yahoo-hakuja eikä laukaise pyyntörajoitusta. Ei haeta, jos Yahoo jo rajoittaa.
     */
    private fun yahooDividends(sym: String): DividendSchedule? {
        val key = sym.uppercase()
        divCache[key]?.let { (t, v) -> if (System.currentTimeMillis() - t < 24 * 3600_000L) return v }
        if (yahoo.rateLimited) return null
        val v = runCatching { yahoo.dividendSchedule(sym) }.getOrNull() ?: return null
        divCache[key] = System.currentTimeMillis() to v
        return v
    }

    /** Inderes-tunniste: oma, tai nimestä johdettu Helsingin osakkeille. Tyhjä = ei haeta. */
    private fun slugFor(h: Holding): String? = when {
        h.inderesSlug != null -> h.inderesSlug.takeIf { it.isNotBlank() }
        h.symbol.endsWith(".HE", ignoreCase = true) -> InderesClient.slugFromName(h.name)
        else -> null
    }

    suspend fun helsinkiVolatility(): MarketVolatility? = withContext(Dispatchers.IO) { yahoo.helsinkiVolatility() }

    suspend fun vix(): VixInfo = withContext(Dispatchers.IO) { yahoo.vix() }

    companion object {
        private val divCache = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, DividendSchedule>>()
    }
}
