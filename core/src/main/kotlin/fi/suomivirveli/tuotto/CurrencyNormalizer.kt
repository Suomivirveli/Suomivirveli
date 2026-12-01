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
     * P/B lasketaan itse: kurssi / (oma pääoma per osake muunnettuna kurssin valuuttaan).
     * Yahoon valmis priceToBook on väärä, kun valuutat eroavat (Telia Helsinki 0,34 vs oikea 3,6).
     */
    private fun withPriceToBook(f: Fundamentals): Fundamentals {
        val price = f.price ?: return f
        val bv = f.bookValuePerShare?.takeIf { it > 0 } ?: return f.copy(priceToBook = null)
        val cur = f.currency ?: return f.copy(priceToBook = null)
        val fin = f.financialCurrency ?: cur
        val r = if (fin == cur) 1.0 else rate(fin, cur) ?: return f.copy(priceToBook = null)
        return f.copy(priceToBook = price / (bv * r))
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
