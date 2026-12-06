// Copyright (c) 2026 Rauno Asp. All rights reserved.
package fi.suomivirveli.tuotto

import kotlin.math.ln
import kotlin.math.sqrt

/**
 * Helsingin pörssin (OMXH25) TOTEUTUNUT volatiliteetti – katsoo taaksepäin, ei ole VIX:n kaltainen odotus.
 * 30 päivän (21 kaupankäyntipäivän) päivittäisten log-tuottojen keskihajonta × √252.
 */
data class MarketVolatility(
    /** Nykyinen 30 pv toteutunut volatiliteetti (desimaali, vuositasolla). */
    val current: Double,
    /** Liukuva 30 pv volatiliteetti viimeisen vuoden ajalta (sparkline). */
    val history: List<Double>,
    /** Osuus vuoden päivistä, jolloin heilunta oli nykyistä pienempää (0..1). */
    val percentile1y: Double,
    val average1y: Double,
    /** Samat rajat ja sanat kuin VIX:llä: <15 tyyni, 15–20 normaali, 20–30 kohonnut, ≥30 OSTA, ≥50 HUUTAVA OSTA. */
    val level: VixZone,
    val indexLast: Double,
) {
    /** Volatiliteetti prosentteina (VIX-asteikko). */
    val currentPct: Double get() = current * 100

    companion object {
        const val WINDOW = 21

        /** Samat rajat kuin VIX:llä (prosentteina). */
        fun levelOf(v: Double): VixZone {
            val pct = v * 100
            return when {
                pct >= 50 -> VixZone.EXTREME
                pct >= 30 -> VixZone.PANIC
                pct >= 20 -> VixZone.ELEVATED
                pct >= 15 -> VixZone.NORMAL
                else -> VixZone.CALM
            }
        }

        /** Annualisoitu volatiliteetti päätöskursseista (vähintään WINDOW + 1 kurssia). */
        fun realized(closes: List<Double>): Double? {
            val c = closes.filter { it > 0 }
            if (c.size < 3) return null
            val r = c.zipWithNext { a, b -> ln(b / a) }
            val mean = r.average()
            val variance = r.sumOf { (it - mean) * (it - mean) } / (r.size - 1)
            return sqrt(variance) * sqrt(252.0)
        }

        /** Laskee nykyisen ja liukuvan 30 pv volatiliteetin (data: noin 2 vuotta päätöskursseja). */
        fun of(closes: List<Double>): MarketVolatility? {
            val c = closes.filter { it > 0 }
            if (c.size < WINDOW + 2) return null
            val rolling = (WINDOW until c.size).mapNotNull { i -> realized(c.subList(i - WINDOW, i + 1)) }
            val cur = rolling.lastOrNull() ?: return null
            val year = rolling.takeLast(252)
            val below = year.count { it < cur }.toDouble() / year.size
            return MarketVolatility(cur, year, below, year.average(), levelOf(cur), c.last())
        }
    }
}
