package fi.suomivirveli.tuotto

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlin.math.pow

/**
 * Etsii maailman pörsseistä yhtiöt, joilla on paras tuotto-odotus samalla mallilla kuin omassa salkussa.
 *
 * 1. Yahoo-seulonta ~25 maasta: kunkin maan suurimmat yhtiöt (markkina-arvo > 2 mrd USD, P/E 2–30).
 * 2. Pikapisteytys seulonnan luvuilla (osinko + kasvu + arvostus).
 * 3. Täysi analyysi 20 parhaalle (Yahoo-tunnusluvut + Inderes pohjoismaisille), vakavat riskit pois.
 */
class WorldScreener(
    private val yahoo: YahooClient = YahooClient(),
    private val inderes: InderesClient = InderesClient(),
) {
    companion object {
        val REGIONS = listOf(
            "us", "ca", "gb", "de", "fr", "nl", "ch", "se", "no", "dk", "fi", "it", "es", "be", "at",
            "ie", "pt", "jp", "au", "hk", "sg", "kr", "tw", "in", "br", "mx",
        )

        /** Nopea arvio seulonnan luvuista samalla kaavalla kuin ReturnModel (ilman analyytikkotavoitetta). */
        fun quickScore(r: YahooClient.ScreenRow, fairPe: Double = ReturnModel.DEFAULT_FAIR_PE): Double? {
            val pe = r.forwardPe?.takeIf { it > 0 }
                ?: if (r.price != null && r.epsForward != null && r.epsForward > 0) r.price / r.epsForward else null
                ?: return null
            if (pe > 60) return null
            val div = (r.dividendYield ?: 0.0).coerceIn(0.0, 0.15)
            val near = if (r.epsForward != null && r.epsTrailing != null && r.epsTrailing > 0 && r.epsForward > 0)
                (r.epsForward / r.epsTrailing - 1).coerceIn(-0.30, 0.40) else 0.0
            val g = ((near + ReturnModel.LONG_TERM_GROWTH) / 2).coerceIn(-0.10, 0.15)
            val v = ((fairPe / pe).pow(1 / ReturnModel.YEARS) - 1).coerceIn(-0.08, 0.08)
            return div + g + v
        }
    }

    data class Progress(val step: String, val done: Int, val total: Int)

    suspend fun findBest(
        count: Int = 4,
        fairPe: Double = ReturnModel.DEFAULT_FAIR_PE,
        onProgress: (Progress) -> Unit = {},
    ): List<Analysis> = withContext(Dispatchers.IO) {
        val gate = Semaphore(4)
        var doneRegions = 0
        onProgress(Progress("Seulotaan pörssejä", 0, REGIONS.size))
        val rows = coroutineScope {
            REGIONS.map { region ->
                async {
                    gate.withPermit {
                        val r = runCatching { yahoo.screen(region) }.getOrDefault(emptyList())
                        synchronized(this@WorldScreener) { doneRegions++ }
                        onProgress(Progress("Seulotaan pörssejä", doneRegions, REGIONS.size))
                        r
                    }
                }
            }.awaitAll().flatten()
        }.distinctBy { it.symbol }
        if (rows.isEmpty()) throw IllegalStateException("Seulonta ei palauttanut yhtiöitä (Yahoo ei vastannut).")

        val shortlist = rows.mapNotNull { r -> quickScore(r, fairPe)?.let { r to it } }
            .sortedByDescending { it.second }
            .take(20)
            .map { it.first }

        var analysed = 0
        onProgress(Progress("Analysoidaan ${shortlist.size} parasta ehdokasta", 0, shortlist.size))
        val analyses = coroutineScope {
            shortlist.map { row ->
                async {
                    gate.withPermit {
                        val h = Holding(id = "scr-" + row.symbol, name = CompanyResolver.cleanName(row.name), symbol = row.symbol, note = row.exchange)
                        val f = runCatching { yahoo.fundamentals(row.symbol) }
                        val est = if (isNordic(row.symbol)) {
                            runCatching {
                                inderes.searchDirectory(h.name).firstOrNull {
                                    InderesClient.yahooSymbol(it.symbol, it.region).equals(row.symbol, ignoreCase = true)
                                }?.let { inderes.estimate(it.slug) }
                            }.getOrNull()
                        } else null
                        val a = ReturnModel.analyze(h.copy(inderesSlug = ""), f.getOrNull(), fairPe, f.exceptionOrNull()?.message, listOfNotNull(est))
                        synchronized(this@WorldScreener) { analysed++ }
                        onProgress(Progress("Analysoidaan ${shortlist.size} parasta ehdokasta", analysed, shortlist.size))
                        a
                    }
                }
            }.awaitAll()
        }
        // Vakavan riskivaroituksen yhtiöt jätetään pois parhaiden listalta.
        ReturnModel.sort(analyses.filter { it.expected.total != null && !it.hasHighRisk }).take(count)
    }

    private fun isNordic(symbol: String) = symbol.substringAfterLast('.', "").uppercase() in setOf("HE", "ST", "OL", "CO")
}
