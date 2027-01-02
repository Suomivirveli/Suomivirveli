// Copyright (c) 2026 Rauno Asp. All rights reserved.
package fi.suomivirveli.tuotto

/**
 * Käyttäjän omistama (tai seurattava) yhtiö.
 *
 * @param symbol Yahoo Finance -tunnus, esim. "NDA-FI.HE". Helsingin pörssissä pääte ".HE".
 * @param avgPrice Oma keskihankintahinta (valinnainen), käytetään vain oman tuoton näyttämiseen.
 * @param fairPe Oma oletus "normaalista" P/E-luvusta. Jos null, käytetään yleistä oletusta.
 * @param manualGrowth Oma kasvuoletus (desimaalina, 0.05 = 5 %). Ohittaa automaattisen.
 */
data class Holding(
    val id: String,
    val name: String,
    val symbol: String,
    val avgPrice: Double? = null,
    val fairPe: Double? = null,
    val manualGrowth: Double? = null,
    /** Oma forward-P/E, jos automaattinen haku ei toimi. */
    val manualForwardPe: Double? = null,
    /** Oma osinkotuotto-oletus desimaalina. */
    val manualDividendYield: Double? = null,
    val note: String? = null,
    /** Inderesin yhtiösivun tunniste (inderes.fi/companies/<slug>). null = johdetaan nimestä, "" = ei haeta. */
    val inderesSlug: String? = null,
    /** OP:n analyysin luvut käsin syötettynä (OP-verkkopalvelu vaatii kirjautumisen). */
    val op: OpInput? = null,
    /** Valinnainen Yahoo-tunnus, josta tunnusluvut/ennusteet haetaan (esim. SSAB-B.ST), jos pääsymbolilla ei ole niitä. */
    val dataSymbol: String? = null,
)

/** OP Analyysin ennusteet. [year] = vuosi, jota [eps1]/[dps1] koskevat; [eps2] = seuraava vuosi. */
data class OpInput(
    val year: Int,
    val targetPrice: Double? = null,
    val eps1: Double? = null,
    val eps2: Double? = null,
    val dps1: Double? = null,
    val recommendation: String? = null,
    /** Analyysin päivämäärä, vapaa teksti (esim. 15.11.2026). */
    val date: String? = null,
) {
    fun toEstimate(): AnalystEstimate? {
        if (targetPrice == null && eps1 == null) return null
        return AnalystEstimate(
            source = "OP",
            targetPrice = targetPrice,
            recommendation = recommendation?.takeIf { it.isNotBlank() },
            eps = buildMap { eps1?.let { put(year, it) }; eps2?.let { put(year + 1, it) } },
            dps = buildMap { dps1?.let { put(year, it) } },
            date = date,
        )
    }
}

/** Yhden analyysitalon ennusteet (Inderes tai OP). Vuosiluvut -> arvo. */
data class AnalystEstimate(
    val source: String,
    val targetPrice: Double?,
    val recommendation: String?,
    val eps: Map<Int, Double>,
    val dps: Map<Int, Double>,
    val date: String?,
    /** Inderesin riskiluvut, nelportainen asteikko 1 (matala) – 4 (korkea). */
    val businessRisk: Int? = null,
    val valuationRisk: Int? = null,
    val lastPrice: Double? = null,
    val url: String? = null,
    /** Valuutta, jossa tavoitehinta, EPS ja osinko on ilmoitettu (esim. SEK). null = sama kuin kurssi. */
    val currency: String? = null,
    /** Jos luvut on muunnettu toisesta valuutasta, alkuperäinen valuutta (esim. "SEK"). */
    val convertedFrom: String? = null,
    /** Ennustevuoden oma pääoma / osake ([currency]). */
    val bookValuePerShare: Double? = null,
    /** Ennustevuoden oman pääoman tuotto (desimaali). */
    val roe: Double? = null,
    /** Liikevaihtoennusteet vuosittain (absoluuttinen, [reportCurrency]). */
    val revenue: Map<Int, Double> = emptyMap(),
    /** Oikaistu liikevoitto (EBIT) vuosittain (absoluuttinen, [reportCurrency]). */
    val ebit: Map<Int, Double> = emptyMap(),
    /** Raportointivaluutta liikevaihdolle ja EBIT:lle (ei muunneta). */
    val reportCurrency: String? = null,
    /** Inderesin toimialaluokitus (ICB, englanniksi). */
    val sectorName: String? = null,
    val industryName: String? = null,
    /** Ennustevuoden nettovelkaantumisaste = nettovelka / oma pääoma (desimaali; Inderes). */
    val netGearing: Double? = null,
)

/** Yahoo Financesta haetut, pääosin eteenpäin katsovat tunnusluvut. Kaikki voivat puuttua. */
data class Fundamentals(
    val symbol: String,
    val price: Double? = null,
    val currency: String? = null,
    /** Valuutta, jossa tilinpäätösluvut (EPS, kassavirta jne.) on ilmoitettu, esim. SEK Telian Helsingin listauksella. */
    val financialCurrency: String? = null,
    val sector: String? = null,
    val forwardPe: Double? = null,
    val trailingPe: Double? = null,
    val forwardEps: Double? = null,
    val trailingEps: Double? = null,
    /** Osinkotuotto desimaalina (0.05 = 5 %). Ensisijaisesti ennustettu (forward). */
    val dividendYield: Double? = null,
    val payoutRatio: Double? = null,
    /** Yahoo ilmoittaa prosentteina, esim. 85.3 = 85,3 %. */
    val debtToEquity: Double? = null,
    val currentRatio: Double? = null,
    val freeCashflow: Double? = null,
    val totalDebt: Double? = null,
    val totalCash: Double? = null,
    val ebitda: Double? = null,
    val revenueGrowth: Double? = null,
    val earningsGrowth: Double? = null,
    val profitMargins: Double? = null,
    val evToEbitda: Double? = null,
    val targetMeanPrice: Double? = null,
    val analystCount: Int? = null,
    /** 1 = vahva osta ... 5 = myy */
    val recommendationMean: Double? = null,
    /** Analyytikoiden kasvuennuste seuraavalle tilikaudelle (earningsTrend "+1y"). */
    val growthNextYear: Double? = null,
    val fiftyTwoWeekHigh: Double? = null,
    val fiftyTwoWeekLow: Double? = null,
    /** Oma pääoma / osake TILINPÄÄTÖSVALUUTASSA (Yahoo defaultKeyStatistics.bookValue). */
    val bookValuePerShare: Double? = null,
    /** P/B kurssin valuutassa (lasketaan itse; Yahoon valmis luku on väärä kahden valuutan yhtiöillä). */
    val priceToBook: Double? = null,
    /** Oman pääoman tuotto (desimaali), toteutunut 12 kk. */
    val returnOnEquity: Double? = null,
    /** Liikevaihto 12 kk, tilinpäätösvaluutassa. */
    val totalRevenue: Double? = null,
    /** Liikevoittomarginaali (EBIT-%), desimaali. */
    val operatingMargins: Double? = null,
    /** Toimiala (Yahoo assetProfile.industry), esim. "Banks - Regional", "Credit Services". */
    val industry: String? = null,
    /** Taseen loppusumma ja oma pääoma (viimeisin neljännes, tilinpäätösvaluutassa) – haetaan rahoitusyhtiöille. */
    val totalAssets: Double? = null,
    val totalEquity: Double? = null,
    /** Ensi vuoden (+1y) EPS-konsensus nyt, 30 ja 90 päivää sitten (Yahoo epsTrend, [estimateCurrency]). */
    val epsNextYearNow: Double? = null,
    val epsNextYear30d: Double? = null,
    val epsNextYear90d: Double? = null,
    /** EPS-ennusteiden nostot / laskut 30 päivässä (+1y). */
    val revisionsUp30: Int? = null,
    val revisionsDown30: Int? = null,
    /** EPS-ennusteen (+1y) laatineiden analyytikoiden määrä. */
    val epsAnalysts: Int? = null,
    /** Ensi vuoden (+1y) EPS-ennusteiden alin, ylin ja keskiarvo (Yahoo earningsEstimate) – ennusteiden hajonta. */
    val epsNextYearLow: Double? = null,
    val epsNextYearHigh: Double? = null,
    val epsNextYearAvg: Double? = null,
    /** Liikevaihtoennusteet: kuluva (0y) ja ensi (+1y) tilikausi, keskiarvo ([estimateCurrency]). */
    val revenueEstimateThisYear: Double? = null,
    val revenueEstimateNextYear: Double? = null,
    val revenueAnalysts: Int? = null,
    /** Yahoon EPS-ennusteiden valuutta (epsTrendCurrency). */
    val estimateCurrency: String? = null,
    /** Yahoon liikevaihtoennusteiden valuutta (revenueEstimate.revenueCurrency) – voi poiketa EPS:n valuutasta (Petrobras: EPS USD, liikevaihto BRL). */
    val revenueCurrency: String? = null,
    /** Miksi Yahoon tunnusluvut puuttuvat (null = haku onnistui). Silloin käytössä vain kurssi. */
    val fetchProblem: String? = null,
    /** Yhtiön kotimaa (Yahoo assetProfile.country, englanniksi, esim. "China", "Hong Kong"). */
    val country: String? = null,
) {
    /** EPS-ennusteen (+1y) muutos 90 päivässä, desimaali. */
    val epsRevision90d: Double? get() =
        if (epsNextYearNow != null && epsNextYear90d != null && epsNextYear90d > 0) epsNextYearNow / epsNextYear90d - 1 else null

    /** Analyytikoiden ensi vuoden EPS-ennusteiden hajonta: (ylin − alin) / |keskiarvo|. null = ei laskettavissa. */
    val epsDispersion: Double? get() {
        val lo = epsNextYearLow ?: return null; val hi = epsNextYearHigh ?: return null
        val avg = (epsNextYearAvg ?: epsNextYearNow)?.takeIf { kotlin.math.abs(it) > 1e-9 } ?: return null
        if (hi < lo || (epsAnalysts ?: 0) < 2) return null
        return (hi - lo) / kotlin.math.abs(avg)
    }

    /** Rahoitusalan ryhmä velkavipuarvioon. */
    enum class FinKind { NONE, BANK, INSURER, OTHER_FINANCIAL }

    val finKind: FinKind get() {
        val fin = sector?.contains("Financial", ignoreCase = true) == true
        if (!fin) return FinKind.NONE
        val ind = industry ?: ""
        return when {
            ind.contains("Bank", ignoreCase = true) -> FinKind.BANK
            ind.contains("Insurance", ignoreCase = true) -> FinKind.INSURER
            else -> FinKind.OTHER_FINANCIAL
        }
    }

    /** Omavaraisuusaste = oma pääoma / taseen loppusumma. */
    val equityRatio: Double? get() =
        if (totalAssets != null && totalEquity != null && totalAssets > 0 && totalEquity > 0) totalEquity / totalAssets else null

    /** Velka / oma pääoma, % (Yahoo tai laskettuna taseesta). */
    val leveragePct: Double? get() = debtToEquity
        ?: if (totalDebt != null && totalEquity != null && totalEquity > 0) totalDebt / totalEquity * 100 else null
}

enum class Severity { HIGH, MEDIUM }

/** [historical] = perustuu toteutuneeseen (taustapeili), ei ennusteeseen – maailmanhaku ei karsi näillä. */
data class RiskFlag(val severity: Severity, val reason: String, val historical: Boolean = false)

/** Tuotto-odotuksen erittely, kaikki vuosituottoina desimaaleina. */
data class ExpectedReturn(
    /** Lopullinen yhdistetty vuotuinen tuotto-odotus. null = ei laskettavissa. */
    val total: Double?,
    val dividendPart: Double?,
    val growthPart: Double?,
    val valuationPart: Double?,
    /** Mallin (osinko + kasvu + arvostus) tulos. */
    val modelReturn: Double?,
    /** Analyytikoiden tavoitehinnan nousuvara + osinko (12 kk). */
    val analystReturn: Double?,
    val fairPeUsed: Double?,
    val explanation: List<String>,
    /** Mistä ennusteet tulivat, esim. "Inderes + OP (keskiarvo)" tai "Yahoo-konsensus". */
    val source: String = "Yahoo-konsensus",
    /** Käytetty 12 kk eteenpäin katsova P/E. */
    val forwardPe: Double? = null,
)

data class Analysis(
    val holding: Holding,
    val fundamentals: Fundamentals?,
    val expected: ExpectedReturn,
    val risks: List<RiskFlag>,
    val ownReturn: Double?,
    val error: String? = null,
    val estimates: List<AnalystEstimate> = emptyList(),
    /** Pääsymbolin kurssi, jos tunnusluvut haettiin eri listaukselta. */
    val quotePrice: Double? = null,
    val quoteCurrency: String? = null,
    /** Osinkoaikataulu (irtoamiskuukaudet ja tiheys), jos haettu. */
    val dividendSchedule: DividendSchedule? = null,
) {
    val hasHighRisk: Boolean get() = risks.any { it.severity == Severity.HIGH }
}

enum class VixZone(val label: String, val advice: String) {
    CALM("Matala pelko", "Markkina tyyni ja usein kalliimpi. Osta maltillisesti / säännöllisesti."),
    NORMAL("Normaali", "Tavallinen markkinatilanne. Jatka suunnitelman mukaan."),
    ELEVATED("Kohonnut pelko", "Hyvä hetki lisätä osissa – hinnat usein alennuksessa."),
    PANIC("Paniikki – OSTA", "VIX yli 30: OSTA. Historiallisesti erinomainen tankkaushetki – osta porrastetusti."),
    EXTREME("Äärimmäinen paniikki – HUUTAVA OSTA", "VIX yli 50: HUUTAVA OSTA. Näin korkeita lukemia on nähty vain suurimmissa kriiseissä – tankkaa reilusti."),
}

data class VixInfo(
    val current: Double,
    val previousClose: Double?,
    val history: List<Double>,
    /** Osuus viimeisen vuoden päivistä, jolloin VIX oli nykyistä matalampi (0..1). */
    val percentile1y: Double,
    val average1y: Double,
    val zone: VixZone,
    /** 0..100, korkeampi = parempi tankkaushetki. */
    val buyScore: Int,
)
