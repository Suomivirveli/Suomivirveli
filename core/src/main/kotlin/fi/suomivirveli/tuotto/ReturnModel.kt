package fi.suomivirveli.tuotto

import kotlin.math.pow

/**
 * Eteenpäin katsova tuotto-odotusmalli (vuotuinen, n. 5 vuoden horisontti):
 *
 *   tuotto-odotus = osinkotuotto + tuloskasvu + arvostuskertoimen muutos
 *
 *  - Osinkotuotto: ennustettu osinkotuotto.
 *  - Tuloskasvu: puolet analyytikoiden seuraavan vuoden kasvuennusteesta
 *    (tai forward-EPS vs. trailing-EPS) ja puolet pitkän aikavälin kasvusta (3 %).
 *    Rajattu välille -10 %...+15 %.
 *  - Arvostusmuutos: oletetaan forward-P/E:n palautuvan "normaaliin" P/E:hen
 *    5 vuodessa: (normaali P/E / forward P/E)^(1/5) - 1, rajattu ±8 %.
 *
 * Jos vähintään 3 analyytikkoa antaa tavoitehinnan, lopullinen luku on
 * 70 % malli + 30 % analyytikoiden 12 kk odotus (tavoitehinta + osinko).
 */
object ReturnModel {
    const val DEFAULT_FAIR_PE = 15.0
    const val LONG_TERM_GROWTH = 0.03
    const val YEARS = 5.0
    private const val MODEL_WEIGHT = 0.7

    fun analyze(holding: Holding, fetched: Fundamentals?, defaultFairPe: Double = DEFAULT_FAIR_PE, error: String? = null): Analysis {
        val f = applyOverrides(holding, fetched)
        if (f == null) {
            return Analysis(
                holding, null,
                ExpectedReturn(null, null, null, null, null, null, null, listOf("Tietoja ei saatu haettua.")),
                emptyList(), null, error ?: "Ei dataa",
            )
        }
        val expected = expectedReturn(holding, f, defaultFairPe)
        val own = if (holding.avgPrice != null && holding.avgPrice > 0 && f.price != null) f.price / holding.avgPrice - 1 else null
        return Analysis(holding, f, expected, risks(f), own, error)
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

    fun expectedReturn(holding: Holding, f: Fundamentals, defaultFairPe: Double = DEFAULT_FAIR_PE): ExpectedReturn {
        val notes = mutableListOf<String>()
        val div = (f.dividendYield ?: 0.0).coerceIn(0.0, 0.15)
        if (f.dividendYield == null) notes += "Osinkotuottoa ei saatu – oletettu 0 %."

        // --- Kasvu
        val nearGrowth: Double? = when {
            holding.manualGrowth != null -> null
            f.growthNextYear != null -> f.growthNextYear
            f.forwardEps != null && f.trailingEps != null && f.trailingEps > 0 && f.forwardEps > 0 ->
                f.forwardEps / f.trailingEps - 1
            else -> null
        }
        val growth: Double? = when {
            holding.manualGrowth != null -> {
                notes += "Kasvu: oma oletus."
                holding.manualGrowth
            }
            nearGrowth != null -> {
                val near = nearGrowth.coerceIn(-0.30, 0.40)
                ((near + LONG_TERM_GROWTH) / 2).coerceIn(-0.10, 0.15)
            }
            else -> {
                notes += "Kasvuennustetta ei saatu – käytetty pitkän aikavälin 3 %."
                LONG_TERM_GROWTH
            }
        }

        // --- Arvostus
        val fwdPe = f.forwardPe?.takeIf { it > 0 }
            ?: if (f.price != null && f.forwardEps != null && f.forwardEps > 0) f.price / f.forwardEps else null
        val fairPe = holding.fairPe ?: defaultFairPe
        val valuation: Double? = fwdPe?.let { ((fairPe / it).pow(1 / YEARS) - 1).coerceIn(-0.08, 0.08) }
        if (fwdPe == null) notes += "Forward-P/E puuttuu tai tulos ennustetaan tappiolliseksi – mallia ei voi laskea."

        val model = if (fwdPe != null && growth != null) div + growth + (valuation ?: 0.0) else null

        // --- Analyytikot
        val analyst = if (f.targetMeanPrice != null && f.price != null && f.price > 0 && (f.analystCount ?: 0) >= 3) {
            (f.targetMeanPrice / f.price - 1) + div
        } else null

        val total = when {
            model != null && analyst != null -> MODEL_WEIGHT * model + (1 - MODEL_WEIGHT) * analyst
            model != null -> model
            analyst != null -> { notes += "Vain analyytikoiden tavoitehintaan perustuva arvio."; analyst }
            else -> null
        }
        if (fwdPe != null) notes.add(0, "Forward P/E ${fmt1(fwdPe)} vs. normaali ${fmt1(fairPe)}.")
        return ExpectedReturn(total, div, growth, valuation, model, analyst, fairPe, notes)
    }

    private val financialSectors = setOf("Financial Services", "Financial", "Insurance", "Banks")

    fun risks(f: Fundamentals): List<RiskFlag> {
        val r = mutableListOf<RiskFlag>()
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
            r += RiskFlag(Severity.HIGH, "Liiketoiminta tappiollista (nettomarginaali ${pct(f.profitMargins)}).")
        }
        if (f.payoutRatio != null && f.payoutRatio > 1.0) {
            r += RiskFlag(Severity.MEDIUM, "Osinko ylittää tuloksen (jako-osuus ${pct0(f.payoutRatio)}) – leikkausriski.")
        }
        if (f.revenueGrowth != null && f.revenueGrowth <= -0.10) {
            r += RiskFlag(Severity.MEDIUM, "Liikevaihto laskee ${pct(f.revenueGrowth)} vuodessa.")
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
                r += RiskFlag(Severity.MEDIUM, "Heikko maksuvalmius (current ratio ${fmt2(f.currentRatio)}).")
            }
            if (f.freeCashflow != null && f.freeCashflow < 0) {
                r += RiskFlag(Severity.MEDIUM, "Vapaa kassavirta negatiivinen.")
            }
        }
        if (f.price != null && f.fiftyTwoWeekHigh != null && f.fiftyTwoWeekHigh > 0) {
            val dd = f.price / f.fiftyTwoWeekHigh - 1
            if (dd <= -0.40) r += RiskFlag(Severity.MEDIUM, "Kurssi ${pct(dd)} 52 viikon huipusta – markkina hinnoittelee ongelmia.")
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
            current >= 30 -> VixZone.PANIC
            current >= 20 -> VixZone.ELEVATED
            current >= 15 -> VixZone.NORMAL
            else -> VixZone.CALM
        }
        // Pisteet: 60 % absoluuttinen taso (12 -> 0, 40 -> 100), 40 % vuoden persentiili
        val levelScore = ((current - 12) / (40 - 12)).coerceIn(0.0, 1.0)
        val score = ((0.6 * levelScore + 0.4 * below) * 100).toInt().coerceIn(0, 100)
        return VixInfo(current, previousClose, hist, below, avg, zone, score)
    }

    // ---------------- muotoilu
    fun pct(v: Double): String = (if (v > 0) "+" else "") + String.format(java.util.Locale("fi", "FI"), "%.1f %%", v * 100)
    fun pct0(v: Double): String = String.format(java.util.Locale("fi", "FI"), "%.0f %%", v * 100)
    fun fmt1(v: Double): String = String.format(java.util.Locale("fi", "FI"), "%.1f", v)
    fun fmt2(v: Double): String = String.format(java.util.Locale("fi", "FI"), "%.2f", v)
}
