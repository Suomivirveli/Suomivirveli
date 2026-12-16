// Copyright (c) 2026 Rauno Asp. All rights reserved.
package fi.suomivirveli.tuotto

import java.time.LocalDate

/** Yhtiön keskeiset tunnusluvut näytettäväksi. */
data class KeyFigures(
    /** 12 kk ennustettu osinkotuotto (desimaali). */
    val dividendYield: Double?,
    /** P/B kurssin valuutassa. */
    val priceToBook: Double?,
    /** Oman pääoman tuotto (desimaali). */
    val roe: Double?,
    /** true = ROE on ennuste (Inderes), false = toteutunut (Yahoo). */
    val roeForward: Boolean,
    /** 12 kk ennuste-P/E. */
    val forwardPe: Double?,
    /** 12 kk ennuste-EPS kurssin valuutassa. */
    val eps: Double? = null,
    val epsCurrency: String? = null,
    /** PEG = 12 kk P/E / (analyytikoiden EPS-kasvu %). */
    val peg: Double? = null,
    /** Liikevaihto (absoluuttinen) ja sen vuosi (null = toteutunut 12 kk). */
    val revenue: Double? = null,
    val revenueYear: Int? = null,
    val revenueCurrency: String? = null,
    /** Liikevaihdon kasvu (desimaali). */
    val revenueGrowth: Double? = null,
    /** EBIT (absoluuttinen) samalta vuodelta kuin liikevaihto. */
    val ebit: Double? = null,
    /** EBIT-% (desimaali). */
    val ebitMargin: Double? = null,
    /** 12 kk ennustettu osinko per osake, samassa valuutassa kuin EPS ([epsCurrency]). */
    val dps: Double? = null,
    /** Ensi vuoden EPS-ennusteen muutos 90 päivässä (Yahoo). */
    val epsRevision90d: Double? = null,
    val revisionsUp30: Int? = null,
    val revisionsDown30: Int? = null,
    /** Analyytikoiden määrä (Yahoo). */
    val analysts: Int? = null,
    /** PEG:n laskennassa käytetty EPS-kasvu (desimaali); PEG puuttuu, jos kasvu < 1 %. */
    val pegGrowth: Double? = null,
    /** true = P/B ennusteesta (Inderesin ennustevuoden oma pääoma tai nykyinen oma pääoma + ennuste-EPS − ennusteosinko). */
    val pbForward: Boolean = false,
    /** Nettovelkaantumisaste = nettovelka / oma pääoma (desimaali). */
    val netGearing: Double? = null,
    /** true = nettovelkaantumisaste on ennuste (Inderes); false = viimeisin tase (Yahoo), koska ennustetta ei ole. */
    val netGearingForward: Boolean = false,
    /** Kassavirtamuunto = toteutunut vapaa kassavirta / nettotulos (12 kk); vain muille kuin rahoitusyhtiöille. */
    val cashConversion: Double? = null,
    /** Arvioitu vapaa kassavirtatuotto = ennuste-E/P × kassavirtamuunto (enintään 1,5). */
    val fcfYield: Double? = null,
) {
    /** Jako-osuus = osinko / EPS (12 kk ennusteet). */
    val payout: Double? get() = if (dps != null && eps != null && eps > 0) dps / eps else null

    companion object {
        fun of(a: Analysis, today: LocalDate = LocalDate.now()): KeyFigures {
            val f = a.fundamentals
            val price = f?.price
            val est = a.estimates.firstOrNull { it.bookValuePerShare != null || it.roe != null }

            // EPS 12 kk: sama aikapainotettu ennuste kuin mallissa, varalla Yahoo
            val cons = ReturnModel.consensus(a.estimates, today)
            val eps = cons?.ntmEps ?: f?.forwardEps
                ?: a.expected.forwardPe?.takeIf { it > 0 && price != null }?.let { price!! / it } // Yahoo: vain P/E annettu
            // Osinko/osake: sama 12 kk ennuste kuin osinkotuotossa (Inderes/OP), varalla tuotto × kurssi
            // -> aina kurssin valuutassa, joten suoraan verrattavissa EPS:ään
            val dps = cons?.ntmDps ?: a.expected.dividendPart?.takeIf { it > 0 && price != null }?.let { it * price!! }

            // P/B ja ROE ENNUSTEISTA (mennyt ei kerro tulevasta):
            //  1) Inderesin ennustevuoden oma pääoma ja ROE
            //  2) muuten: ennusteoma pääoma = nykyinen oma pääoma + ennuste-EPS − ennusteosinko;
            //     ROE = ennuste-EPS / keskimääräinen oma pääoma
            //  3) vasta jos EPS-ennustetta ei ole: toteutunut (Yahoo)
            val bvNow = f?.priceToBook?.takeIf { it > 0 && price != null }?.let { price!! / it }
            val bvFwd = est?.bookValuePerShare?.takeIf { it > 0 }
                ?: if (bvNow != null && eps != null) (bvNow + eps - (dps ?: 0.0)).takeIf { it > 0 } else null
            val pb = bvFwd?.takeIf { price != null }?.let { price!! / it } ?: f?.priceToBook
            val roeDerived = if (bvNow != null && bvFwd != null && eps != null) eps / ((bvNow + bvFwd) / 2) else null
            val roe = est?.roe ?: roeDerived ?: f?.returnOnEquity
            val roeFwd = est?.roe != null || roeDerived != null

            // Nettovelkaantumisaste: Inderesin ennuste; muuten viimeisin tase (velka − kassa) / oma pääoma
            // Pankeille ja vakuutusyhtiöille nettovelka on merkityksetön (kassa = asiakkaiden varoja) -> ei lukua;
            // niiden vipu arvioidaan riskisäännöissä omavaraisuudella.
            val financial = f != null && f.finKind != Fundamentals.FinKind.NONE
            val gearFwd = if (financial) null else a.estimates.firstNotNullOfOrNull { it.netGearing }
            val gearNow = if (financial) null else f?.let { x ->
                val debt = x.totalDebt ?: return@let null
                val equity = x.debtToEquity?.takeIf { it > 0 }?.let { debt / (it / 100) } ?: x.totalEquity?.takeIf { it > 0 } ?: return@let null
                (debt - (x.totalCash ?: 0.0)) / equity
            }
            // PEG: analyytikoiden EPS-kasvu (Inderes 3 v, varalla Yahoo +1 v tai forward/trailing)
            val g = cons?.growth3y ?: f?.growthNextYear
                ?: if (f?.forwardEps != null && f.trailingEps != null && f.trailingEps > 0 && f.forwardEps > 0) f.forwardEps / f.trailingEps - 1 else null
            val pe = a.expected.forwardPe
            val peg = if (pe != null && g != null && g > 0.01) pe / (g * 100) else null

            // Liikevaihto ja EBIT: Inderesin ennustevuosi (loppuvuodesta ensi vuosi), varalla Yahoo
            val rev = a.estimates.firstOrNull { it.revenue.isNotEmpty() }
            val y0 = if (today.monthValue >= 7) today.year + 1 else today.year
            val year = rev?.let { e -> listOf(y0, today.year, today.year + 1).firstOrNull { it in e.revenue } }
            // Varalla Yahoon liikevaihtoennuste (kuluva / ensi tilikausi), vasta sitten toteutunut 12 kk
            val yYear: Int? = if (year == null && f != null) {
                when {
                    today.monthValue >= 7 && f.revenueEstimateNextYear != null -> today.year + 1
                    f.revenueEstimateThisYear != null -> today.year
                    f.revenueEstimateNextYear != null -> today.year + 1
                    else -> null
                }
            } else null
            val yRev = when (yYear) { today.year + 1 -> f?.revenueEstimateNextYear; today.year -> f?.revenueEstimateThisYear; else -> null }
            val revenue = year?.let { rev.revenue[it] } ?: yRev ?: f?.totalRevenue
            // Valuutta: Inderes = raportointivaluutta; Yahoon ennuste = sen oma liikevaihtovaluutta (EI EPS:n valuutta);
            // toteutunut liikevaihto = tilinpäätösvaluutta
            val revCur = when {
                year != null -> rev.reportCurrency
                yRev != null -> f?.revenueCurrency ?: f?.financialCurrency ?: f?.currency
                else -> f?.financialCurrency ?: f?.currency
            }
            val revGrowth = year?.let { y -> rev.revenue[y - 1]?.takeIf { it > 0 }?.let { prev -> rev.revenue[y]!! / prev - 1 } }
                ?: if (yYear == today.year + 1 && f?.revenueEstimateThisYear != null && f.revenueEstimateThisYear > 0 && yRev != null) yRev / f.revenueEstimateThisYear - 1 else null
                ?: f?.revenueGrowth
            val ebit = year?.let { rev.ebit[it] }
            val ebitMargin = if (ebit != null && revenue != null && revenue > 0) ebit / revenue else f?.operatingMargins

            // Kassavirtamuunto: vapaa kassavirta ja nettotulos samassa (tilinpäätös)valuutassa, joten suhde on valuutaton
            val ni = if (f != null && f.profitMargins != null && f.totalRevenue != null && f.profitMargins > 0 && f.totalRevenue > 0)
                f.profitMargins * f.totalRevenue else null
            val conv = if (f?.finKind == Fundamentals.FinKind.NONE && ni != null) f.freeCashflow?.let { it / ni } else null
            val fcfY = if (conv != null && pe != null && pe > 0) conv.coerceAtMost(1.5) / pe else null
            return KeyFigures(a.expected.dividendPart, pb, roe, roeFwd, pe,
                eps, f?.currency ?: a.estimates.firstOrNull()?.currency, peg,
                revenue, year ?: yYear, revCur, revGrowth, ebit, ebitMargin, dps,
                f?.epsRevision90d, f?.revisionsUp30, f?.revisionsDown30, maxOf(f?.analystCount ?: 0, f?.epsAnalysts ?: 0).takeIf { it > 0 }, g,
                pbForward = bvFwd != null && price != null, netGearing = gearFwd ?: gearNow, netGearingForward = gearFwd != null,
                cashConversion = conv, fcfYield = fcfY)
        }

        /** Iso luku luettavaksi: 13,6 mrd EUR / 726 milj. EUR. */
        fun money(v: Double, cur: String?): String {
            val c = cur?.let { " $it" } ?: ""
            val abs = kotlin.math.abs(v)
            return when {
                abs >= 1e9 -> ReturnModel.fmt1(v / 1e9) + " mrd" + c
                abs >= 1e6 -> (v / 1e6).toLong().toString() + " milj." + c
                else -> ReturnModel.fmt1(v) + c
            }
        }
    }
}
