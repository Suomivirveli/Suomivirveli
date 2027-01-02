// Copyright (c) 2026 Rauno Asp. All rights reserved.
package fi.suomivirveli.tuotto

/**
 * Greenblattin taikakaava ja Lynchin PEGY ennusteista.
 *
 * Taikakaava (The Little Book That Beats the Market): sijat tulostuoton EBIT/EV ja pääoman tuoton
 * EBIT/(nettokäyttöpääoma + aineelliset käyttöomaisuushyödykkeet) mukaan, sijojen summa, pienin paras.
 * Rahoitusyhtiöt sekä sähkö- ja vesilaitokset eivät kuulu kaavaan.
 *
 * Ennusteversio (valuutaton, jotta kurssin ja tilinpäätöksen eri valuutat eivät sekoita):
 *  - EBIT/markkina-arvo = ennusteen E/P × (EBIT/nettotulos viimeisimmästä tilinpäätöksestä)
 *  - EV/markkina-arvo = 1 + nettovelkaantumisaste / P/B   (nettovelka / markkina-arvo)
 *  - pääoman tuotto = viimeisin EBIT × (ennuste-EPS / toteutunut EPS) / viimeisin sijoitettu pääoma
 *
 * PEGY (Lynch) = P/E ÷ (EPS-kasvu % + osinkotuotto %); alle 1 houkutteleva.
 */
object Formulas {
    /** Lynchin nopeiden kasvajien yläpää (20–25 %/v). */
    const val DEFAULT_PEGY_MAX_GROWTH = 0.25

    data class Magic(val earningsYield: Double, val returnOnCapital: Double)

    fun excludedFromMagic(a: Analysis): Boolean {
        val f = a.fundamentals ?: return true
        return f.finKind != Fundamentals.FinKind.NONE || f.sector?.contains("Utilities", ignoreCase = true) == true
    }

    fun magic(a: Analysis, c: YahooClient.CapitalData?): Magic? {
        if (excludedFromMagic(a) || c == null) return null
        val k = KeyFigures.of(a)
        val pe = k.forwardPe?.takeIf { it > 0 } ?: return null
        val ratio = c.ebitToNet ?: return null
        val pb = k.priceToBook?.takeIf { it > 0 } ?: return null
        val gear = k.netGearing ?: return null
        val evToCap = 1 + gear / pb
        if (evToCap < 0.2) return null   // kassa lähes markkina-arvon suuruinen: EV ei mielekäs
        val ey = (1 / pe) * ratio / evToCap
        val f = a.fundamentals!!
        val growth = if (f.forwardEps != null && f.trailingEps != null && f.forwardEps > 0 && f.trailingEps > 0)
            (f.forwardEps / f.trailingEps).coerceIn(0.5, 2.0) else 1.0
        val ebit = c.ebit?.takeIf { it > 0 } ?: return null
        val cap = c.capital ?: return null
        return Magic(ey, ebit * growth / cap)
    }

    /** PEGY ja sen osat; null jos kasvu + osinko ≤ 1 % tai P/E puuttuu. */
    data class Pegy(val value: Double, val pe: Double, val growth: Double, val dividend: Double)

    /**
     * @param maxGrowth kasvun yläraja (null = ei rajaa). Lynch tarkoitti kestävää pitkän aikavälin kasvua; ensi vuoden
     * kasvu voi olla satoja prosentteja, kun tulos palautuu pohjalta, mikä veisi yhtiön virheellisesti kärkeen.
     */
    fun pegy(a: Analysis, maxGrowth: Double? = DEFAULT_PEGY_MAX_GROWTH): Pegy? {
        val k = KeyFigures.of(a)
        val pe = k.forwardPe?.takeIf { it > 0 } ?: return null
        val g = k.pegGrowth?.let { g -> maxGrowth?.let { minOf(g, it) } ?: g } ?: return null
        val d = k.dividendYield ?: 0.0
        val sum = g + d
        if (sum <= 0.01) return null
        return Pegy(pe / (sum * 100), pe, g, d)
    }

    /**
     * Buffett-henkinen laatu kohtuuhintaan, ennusteista (Buffett itse torjui ennusteet, joten tämä on tulkinta):
     *  - Berkshiren yritysostokriteerit: hyvä oman pääoman tuotto vähällä velalla, tasainen tuloskyky, järkevä hinta
     *  - Frazzini–Kabiller–Pedersen, "Buffett's Alpha" (FAJ 2018): tuotto selittyy laadulla, halpuudella ja matalalla riskillä
     * Ennusteversio: ROE ennustevuoden omasta pääomasta, nettovelkaantumisaste (Inderesin ennuste, varalla viimeisin tase),
     * tuloskyvyn tasaisuus = analyytikoiden ensi vuoden EPS-ennusteiden hajonta, tulos ei ennusteen mukaan laske.
     * Järjestys: sija ennuste-ROE:n ja tulostuoton (1 / ennuste-P/E) mukaan, sijojen summa.
     */
    data class BuffettLimits(val minRoe: Double? = 0.15, val maxGearing: Double? = 0.5, val maxDispersion: Double? = 0.3)
    data class Buffett(val roe: Double, val earningsYield: Double, val gearing: Double?, val dispersion: Double?, val growth: Double?)

    /** Buffett-luvut tai syy, miksi yhtiö ei kelpaa (Pair.second). */
    fun buffett(a: Analysis, lim: BuffettLimits = BuffettLimits()): Pair<Buffett?, String?> {
        val f = a.fundamentals ?: return null to "ei tunnuslukuja"
        val k = KeyFigures.of(a)
        val pe = k.forwardPe?.takeIf { it > 0 } ?: return null to "ei P/E-ennustetta"
        val roe = k.roe?.takeIf { k.roeForward } ?: return null to "ei ROE-ennustetta"
        lim.minRoe?.let { if (roe < it - 1e-9) return null to "ROE alle ${ReturnModel.pct0(it)}" }
        val gear = k.netGearing
        if (f.finKind == Fundamentals.FinKind.NONE) lim.maxGearing?.let { m ->
            if ((gear ?: return null to "velkaantumisaste puuttuu") > m + 1e-9) return null to "velkaantumisaste yli ${ReturnModel.pct0(m)}" }
        val disp = f.epsDispersion
        lim.maxDispersion?.let { m -> if ((disp ?: return null to "ennusteiden hajonta ei tiedossa") > m + 1e-9) return null to "ennusteiden hajonta yli ${ReturnModel.pct0(m)}" }
        val g = k.pegGrowth
        if (g != null && g < 0) return null to "tulosennuste laskeva"
        val t = EpsTrend.of(a).level
        if (t == EpsTrend.Level.DOWN || t == EpsTrend.Level.STRONG_DOWN) return null to "EPS-ennusteita lasketaan"
        return Buffett(roe, 1 / pe, gear.takeIf { f.finKind == Fundamentals.FinKind.NONE }, disp, g) to null
    }
}
