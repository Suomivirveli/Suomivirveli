// Copyright (c) 2026 Rauno Asp. All rights reserved.
package fi.suomivirveli.tuotto

import java.time.LocalDate

/**
 * Tuotto-odotuksen luotettavuus: kuinka vankalla pohjalla ennusteet ovat.
 * Pisteet: lähteiden määrä ja laatu, analyytikkomäärä, ennusteiden ikä, lähteiden keskinäinen ero,
 * mallin rajaukset (kasvu katossa) ja ennusteiden suunta. Ei sijoitussuositus – kertoo datan pohjasta.
 */
data class Reliability(val level: Level, val score: Int, val reasons: List<String>) {
    enum class Level(val label: String) { HIGH("Korkea"), MEDIUM("Kohtalainen"), LOW("Matala") }

    companion object {
        fun of(a: Analysis, today: LocalDate = LocalDate.now()): Reliability {
            val f = a.fundamentals
            val plus = mutableListOf<String>()
            val minus = mutableListOf<String>()
            var s = 0
            val inderes = a.estimates.firstOrNull { it.source == "Inderes" }
            val op = a.estimates.firstOrNull { it.source == "OP" }
            val n = maxOf(f?.analystCount ?: 0, f?.epsAnalysts ?: 0)

            if (inderes != null) { s += 2; plus += "Inderesin ennusteet (useampi vuosi)" }
            if (op != null) { s += 1; plus += "OP:n ennusteet" }
            when {
                n >= 10 -> { s += 2; plus += "laaja konsensus ($n analyytikkoa)" }
                n >= 3 -> { s += 1; plus += "konsensus $n analyytikolta" }
                n in 1..2 -> minus += "vain $n analyytikko(a) Yahoossa"
                inderes == null && op == null -> { s -= 2; minus += "ei analyytikkoennusteita" }
            }
            // Ennusteiden ikä (Inderes)
            inderes?.date?.let { d -> runCatching { LocalDate.parse(d.take(10)) }.getOrNull() }?.let { d ->
                val days = java.time.temporal.ChronoUnit.DAYS.between(d, today)
                if (days > 120) { s -= 1; minus += "Inderesin ennuste $days päivää vanha" }
            }
            // Lähteiden ero: Inderes vs Yahoo-konsensus ensi vuoden EPS (vain samassa valuutassa)
            if (inderes != null && f?.epsNextYearNow != null && f.epsNextYearNow > 0) {
                // Verrataan vain samassa valuutassa (Inderesin luvut ovat kurssin valuutassa, Yahoon ennusteet omassaan)
                val cur = inderes.currency
                val y = today.year + 1
                val ie = inderes.eps[y]
                if (ie != null && ie > 0 && (cur == null || f.estimateCurrency == null || f.estimateCurrency == cur)) {
                    val diff = ie / f.epsNextYearNow - 1
                    if (kotlin.math.abs(diff) > 0.25) { s -= 1; minus += "Inderes ja konsensus eroavat ${ReturnModel.pct(diff)} (EPS ${y}e)" }
                    else plus += "Inderes ja konsensus samansuuntaiset (ero ${ReturnModel.pct(diff)})"
                }
            }
            // Mallin rajaus: kasvu katossa -> ennuste nojaa poikkeuksellisen suureen kasvuun
            if ((a.expected.growthPart ?: 0.0) >= 0.15 - 1e-9) { s -= 1; minus += "kasvuoletus mallin ylärajalla (15 %)" }
            // Ennusteiden suunta
            f?.epsRevision90d?.let { rv ->
                if (rv <= -0.10) { s -= 1; minus += "ennusteita laskettu ${ReturnModel.pct(rv)} / 90 pv" }
                else if (rv >= 0.05) plus += "ennusteita nostettu ${ReturnModel.pct(rv)} / 90 pv"
            }
            if (a.expected.total == null) { s -= 2; minus += "tuotto-odotusta ei voitu laskea" }

            val level = when { s >= 3 -> Level.HIGH; s >= 1 -> Level.MEDIUM; else -> Level.LOW }
            return Reliability(level, s, minus.map { "– $it" } + plus.map { "+ $it" })
        }
    }
}
