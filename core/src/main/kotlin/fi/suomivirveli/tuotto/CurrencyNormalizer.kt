// Copyright (c) 2026 Rauno Asp. All rights reserved.
package fi.suomivirveli.tuotto

/**
 * Varmistaa, että tavoitehinnat, EPS ja osingot ovat samassa valuutassa kuin kurssi.
 *
 * Esim. Telia: Helsingin listauksen kurssi on euroissa, mutta Inderesin tavoitehinta ja
 * ennusteet kruunuissa (pääpörssi Tukholma). Ilman muunnosta nousuvara olisi ~+850 %.
 *
 * @param rate valuuttakurssi: 1 from = rate(from, to) to; null jos ei saatavilla.
 */
class CurrencyNormalizer(private val rate: (String, String) -> Double?) {

    /** Muuntaa ennusteen kurssin valuuttaan. null = muunnos ei onnistunut (ennustetta ei pidä käyttää). */
    fun estimate(e: AnalystEstimate, quoteCurrency: String?): AnalystEstimate? {
        val from = e.currency ?: return e
        val to = quoteCurrency ?: return e
        if (from == to) return e   // kirjainkoko merkitsee: GBp (penni) ≠ GBP (punta)
        val r = rate(from, to) ?: return null
        return e.copy(
            targetPrice = e.targetPrice?.times(r),
            eps = e.eps.mapValues { it.value * r },
            dps = e.dps.mapValues { it.value * r },
            lastPrice = e.lastPrice?.times(r),
            bookValuePerShare = e.bookValuePerShare?.times(r),
            currency = to,
            convertedFrom = from,
        )
    }

    /**
     * Varmistaa, että ennuste kuuluu samalle yhtiölle: Inderesin kurssin (muunnettuna kurssin valuuttaan)
     * pitää olla lähellä Yahoon kurssia. Yli 30 %:n ero = todennäköisesti väärä yhtiö (väärä tunniste).
     */
    fun sameCompany(e: AnalystEstimate, f: Fundamentals?): Boolean {
        val p1 = e.lastPrice ?: return true
        val p2 = f?.price ?: return true
        if (e.currency != null && f.currency != null && e.currency != f.currency) return true // ei vertailukelpoinen
        return kotlin.math.abs(p1 / p2 - 1) <= 0.30
    }

    /**
     * P/B lasketaan itse ja tarkistetaan.
     *
     * Yahoon "oma pääoma per osake" on epäjohdonmukaisessa valuutassa: joskus tilinpäätösvaluutassa
     * (Telia Helsinki: SEK, Shell Lontoo: USD), joskus jo kurssin valuutassa (Oslon USD-raportoijat
     * Höegh Autoliners, Equinor, Frontline: NOK). Siksi lasketaan molemmat vaihtoehdot ja valitaan se,
     * joka on lähempänä identiteettiä P/B ≈ toteutunut P/E × ROE. Jos tarkistus ei ole mahdollinen
     * eikä valuutta ole yksiselitteinen, P/B jätetään tyhjäksi (ei arvata).
     */
    private fun withPriceToBook(f: Fundamentals): Fundamentals {
        val price = f.price ?: return f
        val bv = f.bookValuePerShare?.takeIf { it > 0 } ?: return f.copy(priceToBook = null)
        val cur = f.currency ?: return f.copy(priceToBook = null)
        val fin = f.financialCurrency ?: cur
        val asIs = price / bv                                                    // pääoma jo kurssin valuutassa
        val converted = if (fin == cur) null else rate(fin, cur)?.let { price / (bv * it) } // pääoma tilinpäätösvaluutassa
        val implied = if ((f.trailingPe ?: 0.0) > 0 && (f.returnOnEquity ?: 0.0) > 0) f.trailingPe!! * f.returnOnEquity!! else null
        fun dist(x: Double) = implied?.let { kotlin.math.abs(kotlin.math.ln(x / it)) } ?: 0.0
        val pb = when {
            converted == null && fin == cur -> asIs
            converted == null -> if (implied != null && dist(asIs) < kotlin.math.ln(3.0)) asIs else null
            implied == null -> null                                              // valuutta epäselvä, ei voida tarkistaa
            else -> listOf(asIs, converted).minByOrNull { dist(it) }!!.takeIf { dist(it) < kotlin.math.ln(3.0) }
        }
        return f.copy(priceToBook = pb)
    }

    /**
     * Yahoo: jos tilinpäätösvaluutta poikkeaa kurssin valuutasta ja tavoitehinta tai ennuste-EPS on
     * selvästi väärää suuruusluokkaa, ne muunnetaan (tai hylätään, jos muunnoskaan ei auta).
     */
    fun fundamentals(f0: Fundamentals): Fundamentals {
        val f = withPriceToBook(f0)
        val price = f.price ?: return f
        val cur = f.currency ?: return f
        val fin = f.financialCurrency ?: return f
        if (cur == fin) return f   // kirjainkoko merkitsee: GBp (penni) ≠ GBP (punta)
        val r by lazy { rate(fin, cur) }
        fun plausibleTarget(t: Double) = t / price in 0.33..3.0
        fun plausiblePe(eps: Double) = eps <= 0 || (price / eps) in 4.0..200.0

        var out = f
        f.targetMeanPrice?.let { t ->
            if (!plausibleTarget(t)) {
                val conv = r?.let { t * it }
                out = out.copy(targetMeanPrice = conv?.takeIf { plausibleTarget(it) })
            }
        }
        f.forwardEps?.let { eps ->
            if (!plausiblePe(eps)) {
                val conv = r?.let { eps * it }?.takeIf { plausiblePe(it) }
                out = out.copy(forwardEps = conv, forwardPe = conv?.takeIf { it > 0 }?.let { price / it })
            }
        }
        f.trailingEps?.let { eps ->
            if (!plausiblePe(eps)) out = out.copy(trailingEps = r?.let { eps * it }?.takeIf { plausiblePe(it) })
        }
        // Yahoon valmis forward-P/E voi olla laskettu sekavaluutoilla: lasketaan uudelleen EPS:stä
        out.forwardEps?.takeIf { it > 0 }?.let { eps ->
            val pe = price / eps
            if (out.forwardPe == null || kotlin.math.abs(out.forwardPe!! - pe) / pe > 0.5) out = out.copy(forwardPe = pe)
        }
        return out
    }
}
