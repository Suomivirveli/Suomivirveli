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
            val gate = Semaphore(4)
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
                            ?: runCatching { yahoo.dividendSchedule(sym) }.getOrNull()) } }
                    }.awaitAll().toMap()
                }
            } ?: emptyMap<String, DividendSchedule?>().also { calJob.cancel() }
            ReturnModel.sort(list.map { a -> a.copy(dividendSchedule = sched[a.holding.dataSymbol ?: a.holding.symbol]) })
        }

    /** Inderes-tunniste: oma, tai nimestä johdettu Helsingin osakkeille. Tyhjä = ei haeta. */
    private fun slugFor(h: Holding): String? = when {
        h.inderesSlug != null -> h.inderesSlug.takeIf { it.isNotBlank() }
        h.symbol.endsWith(".HE", ignoreCase = true) -> InderesClient.slugFromName(h.name)
        else -> null
    }

    suspend fun helsinkiVolatility(): MarketVolatility? = withContext(Dispatchers.IO) { yahoo.helsinkiVolatility() }

    suspend fun vix(): VixInfo = withContext(Dispatchers.IO) { yahoo.vix() }
}
