package fi.suomivirveli.tuotto

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

class PortfolioService(private val yahoo: YahooClient = YahooClient()) {

    /** Hakee kaikki yhtiöt rinnakkain ja palauttaa analyysit parhaasta tuotto-odotuksesta alkaen. */
    suspend fun analyzeAll(holdings: List<Holding>, defaultFairPe: Double = ReturnModel.DEFAULT_FAIR_PE): List<Analysis> =
        withContext(Dispatchers.IO) {
            val gate = Semaphore(4)
            val cache = mutableMapOf<String, Result<Fundamentals>>()
            val unique = holdings.map { it.symbol.uppercase() }.distinct()
            coroutineScope {
                unique.map { sym -> async { gate.withPermit { sym to runCatching { yahoo.fundamentals(sym) } } } }
                    .awaitAll().forEach { (s, r) -> cache[s] = r }
            }
            val list = holdings.map { h ->
                val r = cache[h.symbol.uppercase()]!!
                ReturnModel.analyze(h, r.getOrNull(), defaultFairPe, r.exceptionOrNull()?.message)
            }
            ReturnModel.sort(list)
        }

    suspend fun vix(): VixInfo = withContext(Dispatchers.IO) { yahoo.vix() }
}
