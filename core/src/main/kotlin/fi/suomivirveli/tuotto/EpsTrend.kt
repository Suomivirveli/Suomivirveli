// Copyright (c) 2026 Rauno Asp. All rights reserved.
package fi.suomivirveli.tuotto

import java.time.LocalDate

/**
 * EPS-ennusteen suunta sanoin (erillään luotettavuudesta):
 * vahvasti nouseva (≥ +10 %), nouseva (+2…+10 %), neutraali (−2…+2 %, EPS vakaa),
 * laskeva (−2…−10 %), vahvasti laskeva (≤ −10 %).
 * Ensisijaisesti ensi vuoden EPS-konsensuksen muutos 90 päivässä (Yahoo); jos sitä ei ole,
 * ensi vuoden EPS vs. kuluvan vuoden EPS ennusteissa (Inderes/OP, varalla Yahoo).
 */
data class EpsTrend(val level: Level, val change: Double?, val basis: String) {
    enum class Level(val label: String, val arrow: String) {
        STRONG_UP("Vahvasti nouseva", "⇈"),
        UP("Nouseva", "↑"),
        NEUTRAL("Neutraali", "→"),
        DOWN("Laskeva", "↓"),
        STRONG_DOWN("Vahvasti laskeva", "⇊"),
        UNKNOWN("Ei suuntatietoa", ""),
    }

    companion object {
        /** Luokitellaan samalla tarkkuudella kuin luku näytetään (0,1 %-yks.), jotta luku ja sana täsmäävät. */
        fun classify(raw: Double): Level {
            val x = Math.round(raw * 1000).toDouble() / 1000
            return when {
                x >= 0.10 -> Level.STRONG_UP
                x >= 0.02 -> Level.UP
                x > -0.02 -> Level.NEUTRAL
                x > -0.10 -> Level.DOWN
                else -> Level.STRONG_DOWN
            }
        }

        fun of(a: Analysis, today: LocalDate = LocalDate.now()): EpsTrend {
            val f = a.fundamentals
            f?.epsRevision90d?.let { return EpsTrend(classify(it), it, "EPS-ennuste 90 pv") }
            val y = today.year
            val epsThis = a.estimates.firstNotNullOfOrNull { it.eps[y] }
            val epsNext = a.estimates.firstNotNullOfOrNull { it.eps[y + 1] }
            val path = if (epsThis != null && epsNext != null && epsThis > 0) epsNext / epsThis - 1
                else if (f?.forwardEps != null && f.trailingEps != null && f.trailingEps > 0) f.forwardEps / f.trailingEps - 1 else null
            return if (path != null) EpsTrend(classify(path), path, "EPS ${y + 1}e vs ${y}e")
            else EpsTrend(Level.UNKNOWN, null, "")
        }
    }
}
