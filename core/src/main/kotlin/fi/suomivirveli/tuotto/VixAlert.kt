// Copyright (c) 2026 Rauno Asp. All rights reserved.
package fi.suomivirveli.tuotto

import java.time.LocalDate

/** VIX-hälytysten päätöslogiikka (taustatarkistus kutsuu tätä). */
object VixAlert {
    enum class Level(val title: String) { NONE(""), BUY("OSTA"), SCREAMING("HUUTAVA OSTA") }

    fun level(vix: Double): Level = when {
        vix >= 50 -> Level.SCREAMING
        vix >= 30 -> Level.BUY
        else -> Level.NONE
    }

    /** Taso, josta käyttäjä haluaa hälytyksen (huomioi päällä olevat hälytykset). */
    fun effective(vix: Double, buyEnabled: Boolean, screamingEnabled: Boolean): Level = when (level(vix)) {
        Level.SCREAMING -> if (screamingEnabled) Level.SCREAMING else if (buyEnabled) Level.BUY else Level.NONE
        Level.BUY -> if (buyEnabled) Level.BUY else Level.NONE
        Level.NONE -> Level.NONE
    }

    /**
     * Palauttaa tason, josta pitää ilmoittaa, tai null.
     * - Ilmoitetaan, kun taso nousee edellisestä ilmoitetusta (esim. 30 -> 50).
     * - Samalla tasolla muistutetaan enintään kerran päivässä.
     * Kun VIX laskee alle hälytysrajan, kutsuja nollaa [lastLevel]:n NONE:ksi, jolloin uusi nousu hälyttää heti.
     */
    fun decide(
        vix: Double,
        lastLevel: Level,
        lastDay: LocalDate?,
        today: LocalDate,
        buyEnabled: Boolean,
        screamingEnabled: Boolean,
    ): Level? {
        val eff = effective(vix, buyEnabled, screamingEnabled)
        if (eff == Level.NONE) return null
        if (eff.ordinal > lastLevel.ordinal) return eff
        if (eff == lastLevel && (lastDay == null || lastDay.isBefore(today))) return eff
        return null
    }

    /**
     * Seuraavan tarkistuksen väli minuutteina – tiheämpi, kun VIX lähestyy päällä olevaa hälytysrajaa:
     *  - lähellä rajaa (enintään 3 pistettä alle: 27–30 OSTA, 47–50 HUUTAVA OSTA) -> 5 min
     *  - kohonnut (VIX ≥ 25 tai alle 10 pistettä rajasta)                          -> 15 min
     *  - muuten                                                                        -> 60 min
     */
    fun nextCheckMinutes(vix: Double?, buyEnabled: Boolean, screamingEnabled: Boolean): Int {
        if (vix == null) return 15                         // ei tietoa -> yritetään pian uudelleen
        val limits = listOfNotNull(30.0.takeIf { buyEnabled }, 50.0.takeIf { screamingEnabled })
        if (limits.isEmpty()) return 60
        val gaps = limits.map { it - vix }.filter { it > 0 }   // matka rajoihin, joita ei vielä ylitetty
        return when {
            gaps.any { it <= 3.0 } -> 5
            vix >= 25 || gaps.any { it <= 10.0 } -> 15
            else -> 60
        }
    }

    fun intervalText(min: Int): String = when (min) {
        5 -> "5 min (VIX lähellä hälytysrajaa)"
        15 -> "15 min (VIX kohonnut)"
        else -> "60 min"
    }

    fun message(level: Level, vix: Double): String = when (level) {
        Level.SCREAMING -> "VIX ${ReturnModel.fmt1(vix)} – äärimmäinen paniikki. HUUTAVA OSTA: tankkaa reilusti."
        Level.BUY -> "VIX ${ReturnModel.fmt1(vix)} – paniikki. OSTA: historiallisesti hyvä tankkaushetki."
        Level.NONE -> ""
    }
}
