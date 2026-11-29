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
)

/** Yahoo Financesta haetut, pääosin eteenpäin katsovat tunnusluvut. Kaikki voivat puuttua. */
data class Fundamentals(
    val symbol: String,
    val price: Double? = null,
    val currency: String? = null,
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
)

enum class Severity { HIGH, MEDIUM }

data class RiskFlag(val severity: Severity, val reason: String)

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
)

data class Analysis(
    val holding: Holding,
    val fundamentals: Fundamentals?,
    val expected: ExpectedReturn,
    val risks: List<RiskFlag>,
    val ownReturn: Double?,
    val error: String? = null,
) {
    val hasHighRisk: Boolean get() = risks.any { it.severity == Severity.HIGH }
}

enum class VixZone(val label: String, val advice: String) {
    CALM("Matala pelko", "Markkina tyyni ja usein kalliimpi. Osta maltillisesti / säännöllisesti."),
    NORMAL("Normaali", "Tavallinen markkinatilanne. Jatka suunnitelman mukaan."),
    ELEVATED("Kohonnut pelko", "Hyvä hetki lisätä osissa – hinnat usein alennuksessa."),
    PANIC("Paniikki", "Historiallisesti erinomainen tankkaushetki. Osta porrastetusti, pidä kassaa varalla."),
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
