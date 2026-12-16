// Copyright (c) 2026 Rauno Asp. All rights reserved.
package fi.suomivirveli.tuotto

import java.time.LocalDate
import kotlin.math.pow

/**
 * Eteenpäin katsova tuotto-odotusmalli (vuotuinen, 5 vuoden horisontti):
 *
 *   tuotto-odotus = osinkotuotto (12 kk ennuste) + tuloskasvu + arvostuskertoimen muutos
 *
 * Ennusteiden lähde, tärkeysjärjestyksessä:
 *  1. Inderes ja OP – molempien keskiarvo, tai se joka on saatavilla.
 *  2. Yahoo Finance -konsensus (esim. ulkomaiset yhtiöt tai jos Inderes/OP ei seuraa).
 *
 * Suomalaisilla ennusteilla:
 *  - 12 kk EPS ja osinko = kuluvan ja ensi vuoden ennusteen aikapainotettu keskiarvo.
 *  - Kasvu = ensi vuoden -> 3. vuoden EPS-ennusteiden vuosikasvu (3 v) + pitkän aikavälin 3 % (2 v),
 *    painotettuna 3/5 ja 2/5. Rajattu -10...+15 %.
 *  - Forward P/E = kurssi / 12 kk EPS.
 * Arvostusmuutos: P/E palautuu "normaaliin" P/E:hen 5 vuodessa, rajattu ±8 %/v.
 * Lopputulos = 70 % malli + 30 % analyytikoiden tavoitehinta (+ osinko), jos tavoitehinta on.
 */
object ReturnModel {
    const val DEFAULT_FAIR_PE = 15.0
    const val LONG_TERM_GROWTH = 0.03
    const val YEARS = 5.0
    private const val MODEL_WEIGHT = 0.7

    fun analyze(
        holding: Holding,
        fetched: Fundamentals?,
        defaultFairPe: Double = DEFAULT_FAIR_PE,
        error: String? = null,
        estimates: List<AnalystEstimate> = emptyList(),
        today: LocalDate = LocalDate.now(),
        quote: YahooClient.Chart? = null,
    ): Analysis {
        // Jos Yahoo ei antanut kurssia, käytetään Inderesin kurssia.
        val inderesPrice = estimates.firstNotNullOfOrNull { it.lastPrice }
        val withPrice = when {
            fetched?.price != null -> fetched
            inderesPrice != null -> (fetched ?: Fundamentals(holding.symbol, currency = estimates.firstNotNullOfOrNull { it.currency } ?: "EUR"))
                .copy(price = inderesPrice)
            else -> fetched
        }
        val f = applyOverrides(holding, withPrice)
        if (f == null) {
            return Analysis(
                holding, null,
                ExpectedReturn(null, null, null, null, null, null, null, listOf("Tietoja ei saatu haettua.")),
                emptyList(), null, error ?: "Ei dataa", estimates,
            )
        }
        val expected = expectedReturn(holding, f, defaultFairPe, estimates, today)
        val ownPrice = quote?.last ?: f.price
        val own = if (holding.avgPrice != null && holding.avgPrice > 0 && ownPrice != null) ownPrice / holding.avgPrice - 1 else null
        return Analysis(holding, f, expected, risks(f, estimates, today.year), own, error, estimates, quote?.last, quote?.currency)
    }

    /** Käyttäjän omat syötteet ohittavat haetut luvut. */
    fun applyOverrides(h: Holding, f: Fundamentals?): Fundamentals? {
        if (h.manualForwardPe == null && h.manualDividendYield == null) return f
        val base = f ?: Fundamentals(symbol = h.symbol)
        return base.copy(
            forwardPe = h.manualForwardPe ?: base.forwardPe,
            dividendYield = h.manualDividendYield ?: base.dividendYield,
        )
    }

    /** Suomalaisten analyytikoiden (Inderes/OP) keskiarvoistetut 12 kk ennusteet. */
    data class Consensus(
        val sources: List<String>,
        val ntmEps: Double?,
        val ntmDps: Double?,
        val growth3y: Double?,
        val targetPrice: Double?,
    )

    /** Kuluvan vuoden osuus, joka on jo kulunut (0..1). */
    fun yearFraction(today: LocalDate): Double = (today.dayOfYear - 1).toDouble() / today.lengthOfYear()

    /** 12 kk eteenpäin: kuluva vuosi painolla (1 - kulunut osuus), ensi vuosi painolla kulunut osuus. */
    fun ntm(values: Map<Int, Double>, today: LocalDate): Double? {
        val y = today.year
        val a = values[y]
        val b = values[y + 1]
        val w = yearFraction(today)
        return when {
            a != null && b != null -> (1 - w) * a + w * b
            b != null -> b
            a != null -> a
            else -> null
        }
    }

    fun growth3y(eps: Map<Int, Double>, today: LocalDate): Double? {
        val y = today.year
        val start = listOf(y + 1, y).firstOrNull { (eps[it] ?: 0.0) > 0 } ?: return null
        val end = (start + 3 downTo start + 1).firstOrNull { (eps[it] ?: 0.0) > 0 } ?: return null
        return (eps[end]!! / eps[start]!!).pow(1.0 / (end - start)) - 1
    }

    fun consensus(estimates: List<AnalystEstimate>, today: LocalDate): Consensus? {
        if (estimates.isEmpty()) return null
        fun avg(xs: List<Double?>) = xs.filterNotNull().takeIf { it.isNotEmpty() }?.average()
        return Consensus(
            sources = estimates.map { it.source },
            ntmEps = avg(estimates.map { ntm(it.eps, today) }),
            ntmDps = avg(estimates.map { ntm(it.dps, today) }),
            growth3y = avg(estimates.map { growth3y(it.eps, today) }),
            targetPrice = avg(estimates.map { it.targetPrice }),
        )
    }

    fun expectedReturn(
        holding: Holding,
        f: Fundamentals,
        defaultFairPe: Double = DEFAULT_FAIR_PE,
        estimates: List<AnalystEstimate> = emptyList(),
        today: LocalDate = LocalDate.now(),
    ): ExpectedReturn {
        val notes = mutableListOf<String>()
        val c = consensus(estimates, today)
        val price = f.price
        val source = when {
            c == null -> "Yahoo-konsensus"
            c.sources.size >= 2 -> c.sources.joinToString(" + ") + " (keskiarvo)"
            else -> c.sources.first()
        }

        // --- Osinko
        val finDiv = if (c?.ntmDps != null && price != null && price > 0) c.ntmDps / price else null
        val div = (holding.manualDividendYield ?: finDiv ?: f.dividendYield ?: 0.0).coerceIn(0.0, 0.15)
        if (holding.manualDividendYield == null && finDiv == null && f.dividendYield == null) notes += "Osinkoennustetta ei saatu – oletettu 0 %."

        // --- Kasvu
        val growth: Double = when {
            holding.manualGrowth != null -> { notes += "Kasvu: oma oletus."; holding.manualGrowth }
            c?.growth3y != null ->
                ((3 * c.growth3y.coerceIn(-0.30, 0.40) + 2 * LONG_TERM_GROWTH) / 5).coerceIn(-0.10, 0.15)
            else -> {
                val near: Double? = f.growthNextYear
                    ?: if (f.forwardEps != null && f.trailingEps != null && f.trailingEps > 0 && f.forwardEps > 0)
                        f.forwardEps / f.trailingEps - 1 else null
                if (near != null) ((near.coerceIn(-0.30, 0.40) + LONG_TERM_GROWTH) / 2).coerceIn(-0.10, 0.15)
                else { notes += "Kasvuennustetta ei saatu – käytetty pitkän aikavälin 3 %."; LONG_TERM_GROWTH }
            }
        }

        // --- Arvostus
        val finPe = if (c?.ntmEps != null && c.ntmEps > 0 && price != null) price / c.ntmEps else null
        val lossForecast = c?.ntmEps != null && c.ntmEps <= 0
        val fwdPe = holding.manualForwardPe
            ?: finPe
            ?: if (lossForecast) null else f.forwardPe?.takeIf { it > 0 }
                ?: if (price != null && f.forwardEps != null && f.forwardEps > 0) price / f.forwardEps else null
        val fairPe = holding.fairPe ?: defaultFairPe
        val valuation: Double? = fwdPe?.let { ((fairPe / it).pow(1 / YEARS) - 1).coerceIn(-0.08, 0.08) }
        if (fwdPe == null) notes += "Forward-P/E puuttuu tai tulos ennustetaan tappiolliseksi – mallia ei voi laskea."

        val model = if (fwdPe != null) div + growth + (valuation ?: 0.0) else null

        // --- Analyytikoiden tavoitehinta
        val analyst = when {
            price == null || price <= 0 -> null
            c?.targetPrice != null -> (c.targetPrice / price - 1) + div
            f.targetMeanPrice != null && (f.analystCount ?: 0) >= 3 -> (f.targetMeanPrice / price - 1) + div
            else -> null
        }

        val total = when {
            model != null && analyst != null -> MODEL_WEIGHT * model + (1 - MODEL_WEIGHT) * analyst
            model != null -> model
            analyst != null -> { notes += "Vain tavoitehintaan perustuva arvio."; analyst }
            else -> null
        }
        if (fwdPe != null) notes.add(0, "12 kk P/E ${fmt1(fwdPe)} vs. normaali ${fmt1(fairPe)}.")
        return ExpectedReturn(total, div, growth, valuation, model, analyst, fairPe, notes, source, fwdPe)
    }

    private val financialSectors = setOf("Financial Services", "Financial", "Insurance", "Banks")

    fun risks(f: Fundamentals, estimates: List<AnalystEstimate> = emptyList(), year: Int = LocalDate.now().year): List<RiskFlag> {
        val r = mutableListOf<RiskFlag>()
        for (e in estimates) {
            val cur = e.eps[year]
            val next = e.eps[year + 1]
            when {
                next != null && next <= 0 ->
                    r += RiskFlag(Severity.HIGH, "${e.source}: ensi vuoden tulos ennustetaan tappiolliseksi (EPS ${fmt2(next)}).")
                cur != null && next != null && cur > 0 && next / cur - 1 <= -0.15 ->
                    r += RiskFlag(Severity.MEDIUM, "${e.source}: EPS-ennuste laskee ${pct(next / cur - 1)} ensi vuonna.")
            }
            if (e.recommendation.equals("Myy", ignoreCase = true)) {
                r += RiskFlag(Severity.MEDIUM, "${e.source}: suositus MYY.")
            }
            if ((e.businessRisk ?: 0) >= 4) {
                r += RiskFlag(Severity.MEDIUM, "${e.source}: liiketoimintariski korkein (4/4).")
            }
        }
        val financial = f.sector != null && financialSectors.any { f.sector.contains(it, ignoreCase = true) }

        if (f.forwardEps != null && f.forwardEps <= 0) {
            r += RiskFlag(Severity.HIGH, "Ensi vuoden tulos ennustetaan tappiolliseksi (EPS ${fmt2(f.forwardEps)}).")
        } else if (f.forwardEps != null && f.trailingEps != null && f.trailingEps > 0) {
            val ch = f.forwardEps / f.trailingEps - 1
            if (ch <= -0.30) r += RiskFlag(Severity.HIGH, "Tulosennuste romahtaa ${pct(ch)} viime 12 kk:sta.")
            else if (ch <= -0.15) r += RiskFlag(Severity.MEDIUM, "Tulosennuste laskee ${pct(ch)} viime 12 kk:sta.")
        }
        if (f.growthNextYear != null && f.growthNextYear <= -0.20) {
            r += RiskFlag(Severity.MEDIUM, "Analyytikot ennustavat tuloksen laskevan ${pct(f.growthNextYear)} ensi vuonna.")
        }
        if (f.profitMargins != null && f.profitMargins < 0) {
            r += RiskFlag(Severity.HIGH, "Liiketoiminta tappiollista (nettomarginaali ${pct(f.profitMargins)}).", historical = true)
        }
        if (f.payoutRatio != null && f.payoutRatio > 1.0) {
            r += RiskFlag(Severity.MEDIUM, "Osinko ylittää tuloksen (jako-osuus ${pct0(f.payoutRatio)}) – leikkausriski.", historical = true)
        }
        if (f.revenueGrowth != null && f.revenueGrowth <= -0.10) {
            r += RiskFlag(Severity.MEDIUM, "Liikevaihto laskee ${pct(f.revenueGrowth)} vuodessa.", historical = true)
        }
        if (!financial) {
            if (f.debtToEquity != null) {
                if (f.debtToEquity > 250) r += RiskFlag(Severity.HIGH, "Erittäin korkea velkaantuminen (velka/oma pääoma ${f.debtToEquity.toInt()} %).")
                else if (f.debtToEquity > 150) r += RiskFlag(Severity.MEDIUM, "Korkea velkaantuminen (velka/oma pääoma ${f.debtToEquity.toInt()} %).")
            }
            if (f.totalDebt != null && f.ebitda != null) {
                val netDebt = f.totalDebt - (f.totalCash ?: 0.0)
                if (f.ebitda <= 0 && netDebt > 0) {
                    r += RiskFlag(Severity.HIGH, "Nettovelkaa, mutta käyttökate (EBITDA) negatiivinen.")
                } else if (f.ebitda > 0) {
                    val lev = netDebt / f.ebitda
                    if (lev > 5) r += RiskFlag(Severity.HIGH, "Nettovelka/EBITDA ${fmt1(lev)}x – raskas velkataakka.")
                    else if (lev > 3.5) r += RiskFlag(Severity.MEDIUM, "Nettovelka/EBITDA ${fmt1(lev)}x – kohonnut velkataakka.")
                }
            }
            if (f.currentRatio != null && f.currentRatio < 0.8) {
                r += RiskFlag(Severity.MEDIUM, "Heikko maksuvalmius (current ratio ${fmt2(f.currentRatio)}).", historical = true)
            }
            if (f.freeCashflow != null && f.freeCashflow < 0) {
                r += RiskFlag(Severity.MEDIUM, "Vapaa kassavirta negatiivinen.", historical = true)
            }
        }
        // Ennusteiden muutossuunta: analyytikot laskeneet ensi vuoden EPS-ennustetta selvästi
        f.epsRevision90d?.let { rv ->
            val down = f.revisionsDown30 ?: 0; val up = f.revisionsUp30 ?: 0
            if (rv <= -0.20) r += RiskFlag(Severity.HIGH, "Analyytikot ovat leikanneet ensi vuoden EPS-ennustetta ${pct(rv)} 90 päivässä.")
            else if (rv <= -0.10) r += RiskFlag(Severity.MEDIUM, "Ensi vuoden EPS-ennustetta laskettu ${pct(rv)} 90 päivässä" +
                (if (down > 0 || up > 0) " (30 pv: $up nostoa, $down laskua)." else "."))
        }
        // Rahoitusyhtiöiden velkavipu: velka/oma pääoma ei sovellu pankeille, joten jako ryhmiin
        val eq = f.equityRatio
        val lev = f.leveragePct
        fun eqText() = eq?.let { ", omavaraisuus ${ReturnModel.fmt1(it * 100)} %" } ?: ""
        when (f.finKind) {
            Fundamentals.FinKind.OTHER_FINANCIAL -> when {
                // leasing, kuluttajarahoitus, sijoituspalvelut: velalla rahoitettu liiketoiminta
                lev != null && lev > 600 -> r += RiskFlag(Severity.HIGH, "Erittäin korkea velkavipu (velka/oma pääoma ${lev.toInt()} %${eqText()}) – luottotappiot syövät nopeasti oman pääoman.")
                lev != null && lev > 300 -> r += RiskFlag(Severity.MEDIUM, "Korkea velkavipu (velka/oma pääoma ${lev.toInt()} %${eqText()}) – saamisten laatu ja luottotappiot ratkaisevat.")
                // omavaraisuutta käytetään vain, jos velkatietoa ei ole (esim. henkivakuuttajan tase = vakuutusvastuut, ei lainaa)
                lev == null && eq != null && eq < 0.10 -> r += RiskFlag(Severity.MEDIUM, "Matala omavaraisuus ${ReturnModel.fmt1(eq * 100)} % (vipu ${fmt1(1 / eq)}x).")
            }
            Fundamentals.FinKind.BANK -> if (eq != null && eq < 0.04) {
                r += RiskFlag(Severity.MEDIUM, "Pankin ohut oma pääoma: omavaraisuus ${ReturnModel.fmt1(eq * 100)} % (vipu ${fmt1(1 / eq)}x).")
            }
            Fundamentals.FinKind.INSURER -> if (eq != null && eq < 0.05) {
                r += RiskFlag(Severity.MEDIUM, "Vakuutusyhtiön ohut oma pääoma: omavaraisuus ${ReturnModel.fmt1(eq * 100)} %.")
            }
            Fundamentals.FinKind.NONE -> {}
        }
        if (f.price != null && f.fiftyTwoWeekHigh != null && f.fiftyTwoWeekHigh > 0) {
            val dd = f.price / f.fiftyTwoWeekHigh - 1
            if (dd <= -0.40) r += RiskFlag(Severity.MEDIUM, "Kurssi ${pct(dd)} 52 viikon huipusta – markkina hinnoittelee ongelmia.", historical = true)
        }
        if (f.recommendationMean != null && f.recommendationMean >= 3.5 && (f.analystCount ?: 0) >= 3) {
            r += RiskFlag(Severity.MEDIUM, "Analyytikoiden konsensus negatiivinen (${fmt1(f.recommendationMean)}/5, myy-suositus).")
        }
        return r.sortedBy { it.severity.ordinal }
    }

    /** Järjestys: paras tuotto-odotus ensin, laskemattomat viimeisinä. */
    fun sort(list: List<Analysis>): List<Analysis> =
        list.sortedWith(compareBy<Analysis> { it.expected.total == null }.thenByDescending { it.expected.total ?: 0.0 })

    // ---------------- VIX
    fun vixInfo(closes: List<Double>, current: Double, previousClose: Double?): VixInfo {
        val hist = closes.filter { it > 0 }
        val below = if (hist.isEmpty()) 0.5 else hist.count { it < current }.toDouble() / hist.size
        val avg = if (hist.isEmpty()) current else hist.average()
        val zone = when {
            current >= 50 -> VixZone.EXTREME
            current >= 30 -> VixZone.PANIC
            current >= 20 -> VixZone.ELEVATED
            current >= 15 -> VixZone.NORMAL
            else -> VixZone.CALM
        }
        // Pisteet: 60 % absoluuttinen taso (12 -> 0, 40 -> 100), 40 % vuoden persentiili
        val levelScore = ((current - 12) / (40 - 12)).coerceIn(0.0, 1.0)
        val score = when {
            current >= 50 -> 100                                   // huutava osta
            current >= 30 -> maxOf(80, ((0.6 * levelScore + 0.4 * below) * 100).toInt()) // osta
            else -> ((0.6 * levelScore + 0.4 * below) * 100).toInt()
        }.coerceIn(0, 100)
        return VixInfo(current, previousClose, hist, below, avg, zone, score)
    }

    // ---------------- muotoilu
    fun pct(v: Double): String = (if (v > 0) "+" else "") + String.format(java.util.Locale("fi", "FI"), "%.1f %%", v * 100)
    fun pct0(v: Double): String = String.format(java.util.Locale("fi", "FI"), "%.0f %%", v * 100)
    fun fmt1(v: Double): String = String.format(java.util.Locale("fi", "FI"), "%.1f", v)
    fun fmt2(v: Double): String = String.format(java.util.Locale("fi", "FI"), "%.2f", v)
}
