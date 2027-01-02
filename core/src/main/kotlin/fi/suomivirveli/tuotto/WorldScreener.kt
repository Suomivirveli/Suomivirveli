// Copyright (c) 2026 Rauno Asp. All rights reserved.
package fi.suomivirveli.tuotto

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.isActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.pow

/**
 * Pörssimaa: Yahoo-alue, pääpörssien koodit ja valuutta (seulonnan markkina-arvo on paikallisessa valuutassa).
 * [minorUnits]: kurssit alayksikössä (Lontoo: pennit) – Yahoon markkina-arvon yksikkö vaihtelee silloin
 * yhtiöittäin, joten seulonnassa käytetään väljiä rajoja ja tarkka rajaus tehdään itse laskettuna.
 */
data class Region(val code: String, val name: String, val exchanges: List<String>, val currency: String,
                  val nordic: Boolean = false, val minorUnits: Boolean = false)

/** Maailmanhaun säädettävät asetukset. */
/** Käyttäjän oma "sinä yhtiönä" -tunnuslukusarja vertailuun (desimaaleina; null = ei vertailla). */
data class MyFigures(
    val roe: Double? = null,
    val pe: Double? = null,
    val pb: Double? = null,
    val dividendYield: Double? = null,
    val netGearing: Double? = null,
) {
    val isEmpty: Boolean get() = listOf(roe, pe, pb, dividendYield, netGearing).all { it == null }
}

data class ScreenSettings(
    /** Markkina-arvon alaraja, USD. */
    val minCapUsd: Double = 2e9,
    /** Markkina-arvon yläraja, USD (null = ei ylärajaa). */
    val maxCapUsd: Double? = null,
    /** Haettavat maat (Region.code). */
    val regions: Set<String> = WorldScreener.REGIONS.map { it.code }.toSet(),
    /** Vähintään näin monta analyytikkoa (Yahoo) – tai Inderes-ennusteet. */
    val minAnalysts: Int = 3,
    /** Otetaanko mukaan Inderesin seuraamat pohjoismaiset yhtiöt, vaikka Yahoossa ei olisi analyytikoita. */
    val includeInderes: Boolean = true,
    /** Montako parasta näytetään. */
    val count: Int = 4,
    /** Millä perusteella parhaat valitaan ja järjestetään (tuotto-odotus näkyy aina). */
    val sortMode: SortMode = SortMode.EXPECTED,
    /** Vähimmäisluotettavuus (null = kaikki). Oletus: vähintään kohtalainen. */
    val minReliability: Reliability.Level? = Reliability.Level.MEDIUM,
    /** Osinkokuukaudet (1–12); tyhjä = mikä tahansa. Irtoamis- tai maksukuukausi, ks. [divByPayment]. */
    val divMonths: Set<Int> = emptySet(),
    /** true = [divMonths] tarkoittaa maksukuukautta (tiedossa vain Inderesin kalenterin pohjoismaisille yhtiöille). */
    val divByPayment: Boolean = false,
    /** Osinkoja vuodessa: 1, 2, 4 tai 12; null = mikä tahansa. */
    val divPerYear: Int? = null,
    /** Säädettävät tunnuslukurajat (desimaaleina, esim. 0.04 = 4 %); null = ei rajaa (normaali haku). */
    val minDividendYield: Double? = null,
    val minRoe: Double? = null,
    val maxPe: Double? = null,
    val maxPb: Double? = null,
    val minExpected: Double? = null,
    /** Nettovelkaantumisaste enintään (nettovelka / oma pääoma, desimaali: 0.5 = 50 %). Ennuste, varalla viimeisin tase. */
    val maxNetGearing: Double? = null,
    /** EPS-kasvu vähintään (analyytikoiden ennuste, %/v desimaalina). */
    val minEpsGrowth: Double? = null,
    /** EPS-ennusteen suunta vähintään (null = mikä tahansa). */
    val minEpsTrend: EpsTrend.Level? = null,
    /** "Parhaat 5": ohittaa kaikki muut asetukset ja käyttää [bestFive]-asetuksia. */
    val bestMode: Boolean = false,
    /** "Parempia kuin minä": ohittaa muut asetukset; yhtiön on oltava parempi kuin [my] jokaisella annetulla luvulla. */
    val beatMe: Boolean = false,
    /** Käyttäjän omat tunnusluvut (vain puhelimessa, ei koodissa). */
    val my: MyFigures = MyFigures(),
    /** "Paras kassavirta": 5 suurinta ennustettua osinkokassavirtaa, tyhmät riskit karsittuina. Ohittaa muut. */
    val cashMode: Boolean = false,
    /** Valinnaiset, kaikissa hauissa: poliittiset riskit pois, ADR:t pois. */
    val noPolitical: Boolean = true,
    val noAdr: Boolean = true,
    /** Erikoishakujen (parhaat 5 / parempia kuin minä / kassavirta) markkina-arvon alaraja USD; null = haun oletus. */
    val modeMinCapUsd: Double? = null,
    /** Kassavirtahaun valinnaiset rajat (null / false = ei rajaa). Kaikki ennusteista. */
    val cashMaxPayout: Double? = 0.8,
    val cashMaxYield: Double? = 0.15,
    val cashMaxGearing: Double? = 1.0,
    val cashEpsNotFalling: Boolean = true,
    /** Kaavahaut: Greenblattin taikakaava ja/tai Lynchin PEGY (molemmat = yhtiön on oltava kummankin kärjessä). Ohittavat muut. */
    val magic: Boolean = false,
    val pegy: Boolean = false,
    /** PEGY:n kasvun yläraja (null = ei rajaa). */
    val pegyMaxGrowth: Double? = Formulas.DEFAULT_PEGY_MAX_GROWTH,
    /** Buffett-henkinen laatu kohtuuhintaan (ennusteista); yhdistettävissä taikakaavaan ja PEGYyn. */
    val buffett: Boolean = false,
    /** Buffett-rajat (null = ei rajaa). */
    val buffettMinRoe: Double? = 0.15,
    val buffettMaxGearing: Double? = 0.5,
    val buffettMaxDispersion: Double? = 0.3,
) {
    val formulaMode: Boolean get() = magic || pegy || buffett
    val buffettLimits: Formulas.BuffettLimits get() = Formulas.BuffettLimits(buffettMinRoe, buffettMaxGearing, buffettMaxDispersion)

    /** Asetukset, joilla haku oikeasti ajetaan: parhaat 5 / parempia kuin minä -tilassa kiinteät, muuten nämä. */
    fun effective(): ScreenSettings {
        val base = when {
            magic || pegy || buffett -> formulaSettings(magic, pegy, buffett)
            cashMode -> cashFive()
            beatMe -> beatMeSettings(my)
            bestMode -> bestFive()
            else -> return this
        }
        // Käyttäjän valinnaiset kriteerit säilyvät erikoishaussakin
        return base.copy(minCapUsd = modeMinCapUsd ?: base.minCapUsd, noPolitical = noPolitical, noAdr = noAdr,
            modeMinCapUsd = modeMinCapUsd, cashMaxPayout = cashMaxPayout, cashMaxYield = cashMaxYield,
            cashMaxGearing = cashMaxGearing, cashEpsNotFalling = cashEpsNotFalling, magic = magic, pegy = pegy, pegyMaxGrowth = pegyMaxGrowth,
            buffett = buffett, buffettMinRoe = buffettMinRoe, buffettMaxGearing = buffettMaxGearing, buffettMaxDispersion = buffettMaxDispersion)
    }

    /** Montako annetuista omista luvuista yhtiö ylittää, ja mitkä. */
    fun beats(a: Analysis): Pair<List<String>, List<String>> {
        val k = KeyFigures.of(a)
        val yes = mutableListOf<String>(); val no = mutableListOf<String>()
        fun chk(name: String, mine: Double?, v: Double?, higher: Boolean) {
            if (mine == null) return
            if (v != null && (if (higher) v > mine else v < mine)) yes += name else no += name
        }
        chk("ROE", my.roe, k.roe, true)
        chk("P/E", my.pe, k.forwardPe?.takeIf { it > 0 }, false)
        chk("P/B", my.pb, k.priceToBook?.takeIf { it > 0 }, false)
        chk("osinko", my.dividendYield, k.dividendYield, true)
        chk("nettovelka", my.netGearing, k.netGearing, false)
        return yes to no
    }

    companion object {
        /**
         * Parhaat 5: kaikki maat, markkina-arvo ≥ 1 mrd $ (riittävä likviditeetti ja analyytikkoseuranta),
         * ≥ 3 analyytikkoa tai Inderes, vähintään kohtalainen luotettavuus, ei riskivaroituksia,
         * järjestys tutkituilla tekijöillä (SortMode.SMART). Käyttäjän muut rajat eivät vaikuta.
         */
        fun bestFive() = ScreenSettings(minCapUsd = 1e9, maxCapUsd = null, regions = WorldScreener.REGIONS.map { it.code }.toSet(),
            minAnalysts = 3, includeInderes = true, count = 5, sortMode = SortMode.SMART,
            minReliability = Reliability.Level.MEDIUM, bestMode = true)

        /**
         * Parempia kuin minä: kaikki maat, markkina-arvo ≥ 300 milj. $, ≥ 2 analyytikkoa tai Inderes, vähintään kohtalainen
         * luotettavuus, ei riskivaroituksia, 10 parasta tuotto-odotuksen mukaan. Ensin ne, jotka voittavat KAIKKI omat luvut;
         * jos niitä on vähemmän kuin 10, loput lähimmät (eniten voitettuja lukuja) merkittyinä.
         */
        fun beatMeSettings(my: MyFigures) = ScreenSettings(minCapUsd = 3e8, maxCapUsd = null,
            regions = WorldScreener.REGIONS.map { it.code }.toSet(), minAnalysts = 2, includeInderes = true, count = 10,
            sortMode = SortMode.EXPECTED, minReliability = Reliability.Level.MEDIUM, beatMe = true, my = my)

        /**
         * Paras kassavirta: kaikki maat, markkina-arvo ≥ 1 mrd $, ≥ 3 analyytikkoa tai Inderes, kohtalainen luotettavuus,
         * ei riskivaroituksia, ja lisäksi [cashSafe]. Järjestys: 12 kk ennustettu osinkotuotto (= kassavirta sijoitukselle).
         */
        /**
         * Kiinan / Hongkongin poliittinen riski: kotimaa Kiina, Hongkong tai Macao (Yahoo assetProfile) TAI listaus
         * Hongkongissa / Kiinan pörsseissä. Kotimaa kattaa myös USA:ssa, Singaporessa ym. listatut kiinalaisyhtiöt.
         * Jos kotimaa puuttuu, yhtiötä ei voi varmistaa, joten sekin karsitaan.
         */
        /** Sallitut kotimaat: MSCI:n kehittyneet markkinat ilman Hongkongia ja Israelia (sotatila) + vakaat kotipaikat. */
        val SAFE_COUNTRIES = setOf("united states", "canada", "finland", "sweden", "norway", "denmark", "united kingdom",
            "germany", "france", "netherlands", "switzerland", "italy", "spain", "belgium", "austria", "ireland", "portugal",
            "japan", "australia", "new zealand", "singapore",
            "luxembourg", "bermuda", "jersey", "guernsey", "isle of man", "monaco", "liechtenstein", "iceland")
        /** Pörssitunnukset, joiden yhtiöt hyväksytään, jos Yahoo ei kerro kotimaata. */
        private val SAFE_SUFFIXES = setOf("", "HE", "ST", "OL", "CO", "L", "DE", "F", "PA", "AS", "SW", "MI", "MC", "BR", "VI", "IR", "LS",
            "T", "AX", "SI", "TO", "V", "NZ")

        /**
         * Poliittinen riski: yhtiön kotimaa (Yahoo assetProfile) ei ole [SAFE_COUNTRIES]-joukossa, tai se on listattu
         * Hongkongissa / Kiinassa. Kotimaa kattaa myös muualla (USA, Singapore …) listatut kiinalais-, intialais- ym. yhtiöt.
         * Palauttaa syyn tai null.
         */
        fun politicalRisk(a: Analysis): String? {
            if (chinaRisk(a)) return "Kiina / Hongkong"
            val c = a.fundamentals?.country?.lowercase()
            if (c == null) return if (a.holding.symbol.substringAfterLast('.', "").uppercase() in SAFE_SUFFIXES) null else "kotimaa ei tiedossa"
            return if (c in SAFE_COUNTRIES) null else a.fundamentals.country
        }

        /** Kotimaat, joiden yhtiöiden USA-listaus on tavallinen osake eikä ADR (USA, Kanada, USA-yhtiöiden kotipaikat). */
        private val US_ORDINARY_COUNTRIES = setOf("united states", "canada", "ireland", "bermuda", "jersey", "guernsey",
            "isle of man", "luxembourg", "puerto rico")

        /**
         * ADR (depositaariotodistus): USA:n pörssissä (tunnus ilman pörssipäätettä) listattu ulkomainen yhtiö, tai nimessä ADR/ADS.
         * ADR-maksut syövät tuottoa, joten yhtiö otetaan mukaan vain kotipörssin listauksella (se on haussa erikseen).
         */
        fun isAdr(a: Analysis): Boolean {
            val name = a.holding.name.uppercase()
            if (Regex("\\bAD[RS]\\b").containsMatchIn(name)) return true
            if (a.holding.symbol.uppercase() in KNOWN_ADS) return true
            if (a.holding.symbol.contains('.')) return false
            val c = a.fundamentals?.country?.lowercase() ?: return false
            return c !in US_ORDINARY_COUNTRIES
        }

        /**
         * Kiinassa toimivat yhtiöt, joiden kotipaikka on muualla: Yahoon maa ei paljasta riskiä.
         * PDD Holdings (Pinduoduo/Temu) on siirtänyt kotipaikkansa Irlantiin ja on Nasdaqissa ADS-todistuksena;
         * Yum China on USA-yhtiö, jonka liiketoiminta on kokonaan Kiinassa.
         */
        private val CHINA_OPERATED = setOf("PDD", "YUMC")
        private val KNOWN_ADS = setOf("PDD")

        fun chinaRisk(a: Analysis): Boolean {
            if (a.holding.symbol.uppercase() in CHINA_OPERATED) return true
            val sfx = a.holding.symbol.substringAfterLast('.', "").uppercase()
            if (sfx in setOf("HK", "SS", "SZ")) return true
            val c = a.fundamentals?.country?.lowercase() ?: return false
            return c == "china" || c == "hong kong" || c == "macau" || c == "macao"
        }

        /** Kaavahaku: kaikki maat, markkina-arvo ≥ 1 mrd $ (muutettavissa), ≥ 3 analyytikkoa tai Inderes, kohtalainen luotettavuus, 10 parasta. */
        fun formulaSettings(magic: Boolean, pegy: Boolean, buffett: Boolean = false) = ScreenSettings(minCapUsd = 1e9, maxCapUsd = null,
            regions = WorldScreener.REGIONS.map { it.code }.toSet(), minAnalysts = 3, includeInderes = true, count = 10,
            sortMode = SortMode.EXPECTED, minReliability = Reliability.Level.MEDIUM, magic = magic, pegy = pegy, buffett = buffett)

        fun cashFive() = ScreenSettings(minCapUsd = 1e9, maxCapUsd = null, regions = WorldScreener.REGIONS.map { it.code }.toSet(),
            minAnalysts = 3, includeInderes = true, count = 5, sortMode = SortMode.DIVIDEND,
            minReliability = Reliability.Level.MEDIUM, cashMode = true)

        /**
         * Kassavirtahaun valinnaiset rajat, kaikki ennusteista (12 kk ennusteosinko ja -EPS; velkaantumisaste Inderesin
         * ennuste, varalla viimeisin tase). Palauttaa syyn, miksi EI kelpaa (null = kelpaa).
         */
        fun cashRisk(a: Analysis, s: ScreenSettings = ScreenSettings(cashMode = true)): String? {
            val k = KeyFigures.of(a)
            val y = k.dividendYield ?: return "ei osinkoennustetta"
            if (y <= 0) return "ei osinkoa"
            s.cashMaxYield?.let { if (y > it) return "osinkotuotto yli ${ReturnModel.pct0(it)}" }
            s.cashMaxPayout?.let { m -> val p = k.payout ?: return "jako-osuus ei laskettavissa"; if (p > m) return "jako-osuus yli ${ReturnModel.pct0(m)}" }
            if (a.fundamentals?.finKind == Fundamentals.FinKind.NONE)
                s.cashMaxGearing?.let { m -> if ((k.netGearing ?: return "velkaantumisaste puuttuu") > m) return "velkaantumisaste yli ${ReturnModel.pct0(m)}" }
            if (s.cashEpsNotFalling) {
                val t = EpsTrend.of(a).level
                if (t == EpsTrend.Level.DOWN || t == EpsTrend.Level.STRONG_DOWN) return "EPS-ennuste laskeva"
            }
            return null
        }
    }
    /** Onko yksikin tunnuslukuraja asetettu. */
    val hasFigureLimits: Boolean get() = listOf(minDividendYield, minRoe, maxPe, maxPb, minExpected, maxNetGearing, minEpsGrowth, minEpsTrend).any { it != null }

    /**
     * Täyttääkö yhtiö asetetut tunnuslukurajat. Jos raja on asetettu mutta luku puuttuu, yhtiö ei läpäise
     * (ei arvata). Samat luvut kuin korteissa (KeyFigures), kaikki ennusteista: osinko ja P/E 12 kk ennuste,
     * ROE ja P/B ennustevuoden omasta pääomasta, EPS-kasvu ja -suunta analyytikoilta.
     */
    fun passesFigures(a: Analysis): Boolean {
        if (!hasFigureLimits) return true
        val k = KeyFigures.of(a)
        minDividendYield?.let { lim -> if ((k.dividendYield ?: return false) < lim - 1e-9) return false }
        minRoe?.let { lim -> if ((k.roe ?: return false) < lim - 1e-9) return false }
        maxPe?.let { lim -> val pe = k.forwardPe ?: return false; if (pe <= 0 || pe > lim + 1e-9) return false }
        maxPb?.let { lim -> val pb = k.priceToBook ?: return false; if (pb <= 0 || pb > lim + 1e-9) return false }
        minExpected?.let { lim -> if ((a.expected.total ?: return false) < lim - 1e-9) return false }
        // Nettovelkaantumisaste: Inderesin ennuste, muuten viimeisin tase (ennustetta ei ole saatavilla)
        maxNetGearing?.let { lim -> if ((k.netGearing ?: return false) > lim + 1e-9) return false }
        minEpsGrowth?.let { lim -> if ((k.pegGrowth ?: return false) < lim - 1e-9) return false }
        minEpsTrend?.let { lim -> val t = EpsTrend.of(a).level
            if (t == EpsTrend.Level.UNKNOWN || t.ordinal > lim.ordinal) return false }
        return true
    }
}

/** Haun tulos ja kattavuus. */
data class ScreenResult(
    val best: List<Analysis>,
    /** Parhaat järjestettynä valitulla perusteella (sija, yhdistelmän keskisija). */
    val ranked: List<Ranked> = emptyList(),
    /** Seulonnan läpi käydyt yhtiöt (kaikki valituilla rajoilla). */
    val scanned: Int,
    /** Analyytikko- tai Inderes-seurannassa olevat. */
    val covered: Int,
    /** Esikarsinnan läpäisseet, eli täyteen analyysiin menevät. */
    val toAnalyze: Int,
    /** Täydellä mallilla analysoidut. */
    val analyzed: Int,
    /** Kelpoisuusehdot täyttäneet (ei varoituksia jne.). */
    val eligible: Int,
    /** Yahoo rajoitti pyyntöjä ja haku jäi kesken. */
    val rateLimited: Boolean,
    /** Maat, joiden seulonta epäonnistui. */
    val failedRegions: List<String>,
    /** Osinkoehdolla: montako ehdot täyttänyttä tarkistettiin osinkoaikataulun osalta (null = ei osinkoehtoa). */
    val dividendChecked: Int? = null,
    /** Osinkoehdon tarkistus jäi kesken Yahoon pyyntörajoituksen takia. */
    val dividendStopped: Boolean = false,
    /** Parempia kuin minä: montako voitti kaikki omat luvut (null = ei tässä tilassa). */
    val beatAll: Int? = null,
    /** Parempia kuin minä: montako voitti kaikki paitsi yhden luvun. */
    val beatNear: Int? = null,
)

/**
 * Etsii valituista pörsseistä yhtiöt, joilla on paras tuotto-odotus samalla mallilla kuin omassa salkussa.
 *
 * 1. Kattava Yahoo-seulonta: jokaisen valitun maan pääpörssien KAIKKI yhtiöt valitulla
 *    markkina-arvovälillä (sivu kerrallaan, raja muunnetaan USD:stä maan valuuttaan).
 * 2. Seuranta: Yahoo-analyytikkoarvio olemassa TAI (pohjoismaat) Inderes seuraa yhtiötä.
 * 3. Esikarsinta vain ehdoilla, jotka joka tapauksessa sulkisivat yhtiön pois.
 * 4. Täysi analyysi kaikille (Yahoo-tunnusluvut + Inderes pohjoismaisille), välimuistilla.
 * 5. Listalle vain yhtiöt ilman yhtään riskivaroitusta ja riittävällä seurannalla.
 *
 * Instanssi kannattaa pitää elossa (esim. ViewModelissa): välimuisti nopeuttaa uusintahakuja.
 */
class WorldScreener(
    private val yahoo: YahooClient = YahooClient(),
    private val inderes: InderesClient = InderesClient(),
) {
    companion object {
        /** Seulonnan turvaraja sivuille maata kohden (250 yhtiötä/sivu). */
        const val MAX_PAGES_PER_REGION = 40
        /** Montako lupaavinta saa taikakaavan tilinpäätöshaun (rajoittaa Yahoo-pyyntöjä). */
        const val MAGIC_FETCH = 150
        /** Välimuistin voimassaolo. */
        const val CACHE_TTL_MS = 6 * 60 * 60 * 1000L

        val REGIONS = listOf(
            Region("fi", "Suomi", listOf("HEL"), "EUR", nordic = true),
            Region("se", "Ruotsi", listOf("STO"), "SEK", nordic = true),
            Region("no", "Norja", listOf("OSL"), "NOK", nordic = true),
            Region("dk", "Tanska", listOf("CPH"), "DKK", nordic = true),
            Region("us", "USA", listOf("NMS", "NYQ", "NGM", "NCM", "ASE"), "USD"),
            Region("ca", "Kanada", listOf("TOR", "VAN"), "CAD"),
            Region("gb", "Iso-Britannia", listOf("LSE"), "GBP", minorUnits = true), // kurssit penneinä (GBp)
            Region("de", "Saksa", listOf("GER"), "EUR"),
            Region("fr", "Ranska", listOf("PAR"), "EUR"),
            Region("nl", "Alankomaat", listOf("AMS"), "EUR"),
            Region("ch", "Sveitsi", listOf("EBS"), "CHF"),
            Region("it", "Italia", listOf("MIL"), "EUR"),
            Region("es", "Espanja", listOf("MCE"), "EUR"),
            Region("be", "Belgia", listOf("BRU"), "EUR"),
            Region("at", "Itävalta", listOf("VIE"), "EUR"),
            Region("ie", "Irlanti", listOf("ISE"), "EUR"),
            Region("pt", "Portugali", listOf("LIS"), "EUR"),
            Region("jp", "Japani", listOf("JPX"), "JPY"),
            Region("au", "Australia", listOf("ASX"), "AUD"),
            Region("sg", "Singapore", listOf("SES"), "SGD"),
        )

        /**
         * Esikarsinta seulonnan luvuilla – vain ehdot, jotka joka tapauksessa sulkisivat yhtiön pois
         * (kelpoisuusehdot / riskivaroitukset), joten yksikään listalle kelpaava ei karsiudu tässä.
         * [inderesCovered]: Inderes seuraa yhtiötä (Yahoon luvut voivat silloin puuttua).
         */
        fun preFilter(r: YahooClient.ScreenRow, inderesCovered: Boolean = false): Boolean {
            val price = r.price ?: return false
            if (inderesCovered && r.analystRating == null) {
                // Vain Inderes-seuranta: Yahoon ennusteita ei välttämättä ole – karsitaan vain selvät tapaukset
                if (r.epsForward != null && r.epsForward <= 0) return false
                return true
            }
            val eps = r.epsForward?.takeIf { it > 0 } ?: return false          // tappiollinen ennuste
            val pe = r.forwardPe?.takeIf { it > 0 } ?: (price / eps)
            if (pe < 4 || pe > 60) return false                                 // mahdoton tai valuuttavirhe
            r.trailingPe?.let { if (it > 0 && pe < it * 0.5) return false }     // ADR-valuuttavirhe
            if (r.analystRating == null) return false                           // ei analyytikkoseurantaa
            if (r.analystRating >= 3.5) return false                            // myy-konsensus = varoitus
            return true
        }

        /** Nopea arvio seulonnan luvuista (vain analyysijärjestykseen – EI karsintaan, koska tavoitehinta puuttuu). */
        fun quickScore(r: YahooClient.ScreenRow, fairPe: Double = ReturnModel.DEFAULT_FAIR_PE): Double? {
            val pe = r.forwardPe?.takeIf { it > 0 }
                ?: if (r.price != null && r.epsForward != null && r.epsForward > 0) r.price / r.epsForward else null
                ?: return null
            if (pe < 4 || pe > 60) return null
            val div = (r.dividendYield ?: 0.0).coerceIn(0.0, 0.15)
            val near = if (r.epsForward != null && r.epsTrailing != null && r.epsTrailing > 0 && r.epsForward > 0)
                (r.epsForward / r.epsTrailing - 1).coerceIn(-0.30, 0.40) else 0.0
            val g = ((near + ReturnModel.LONG_TERM_GROWTH) / 2).coerceIn(-0.10, 0.15)
            val v = ((fairPe / pe).pow(1 / ReturnModel.YEARS) - 1).coerceIn(-0.08, 0.08)
            return div + g + v
        }

        /**
         * Parhaiden listalle kelpaa vain luotettava ja riskitön tulos:
         *  - EI YHTÄÄN riskivaroitusta
         *  - riskiarvioon tarvittavat tiedot saatavilla (vapaa kassavirta; muilta kuin rahoitusyhtiöiltä
         *    myös velka), ettei puuttuva data näytä riskittömältä
         *  - vähintään [minAnalysts] analyytikkoa (Yahoo) tai Inderes-ennusteet
         *  - ennuste-P/E vähintään 4 eikä alle puolet toteutuneesta P/E:stä (ADR-valuuttavirheet)
         */
        fun eligible(a: Analysis, minAnalysts: Int = 3): Boolean {
            // Vain ennusteisiin perustuvat riskivaroitukset karsivat (ei taustapeiliä)
            if (a.expected.total == null || a.risks.any { !it.historical }) return false
            val f = a.fundamentals ?: return false
            // Riskiarvion tiedot pakollisia: muilta kassavirta + velka; rahoitusyhtiöiltä vipu/omavaraisuus
            when (f.finKind) {
                Fundamentals.FinKind.NONE -> if (f.debtToEquity == null && f.totalDebt == null) return false
                Fundamentals.FinKind.OTHER_FINANCIAL -> if (f.leveragePct == null && f.equityRatio == null) return false
                Fundamentals.FinKind.BANK, Fundamentals.FinKind.INSURER -> if (f.equityRatio == null) return false
            }
            val pe = a.expected.forwardPe ?: return false
            if (pe < 4 || pe > 60) return false
            f.trailingPe?.let { if (it > 0 && pe < it * 0.5) return false }
            return a.estimates.isNotEmpty() || (f.analystCount ?: 0) >= minAnalysts
        }

        private fun isNordic(symbol: String) = symbol.substringAfterLast('.', "").uppercase() in setOf("HE", "ST", "OL", "CO")
    }

    /** Taaksepäin yhteensopiva: vanha kutsu ilman asetuksia. */
    fun eligible(a: Analysis): Boolean = Companion.eligible(a)

    data class Progress(val step: String, val done: Int, val total: Int)
    private val NB = '\u00A0'


    private data class Cached<T>(val value: T, val at: Long)
    private val fundCache = ConcurrentHashMap<String, Cached<Fundamentals?>>()
    private val estCache = ConcurrentHashMap<String, Cached<AnalystEstimate?>>()
    private val divCache = ConcurrentHashMap<String, Cached<DividendSchedule?>>()
    @Volatile private var inderesDirectory: Cached<Map<String, String>>? = null

    private fun <T> ConcurrentHashMap<String, Cached<T>>.fresh(key: String): Cached<T>? =
        get(key)?.takeIf { System.currentTimeMillis() - it.at < CACHE_TTL_MS }

    /** Inderesin koko yhtiöhakemisto: Yahoo-tunnus -> Inderes-tunniste (pohjoismaiset). Välimuistissa. */
    private suspend fun inderesSymbols(onProgress: (Progress) -> Unit): Map<String, String> {
        inderesDirectory?.takeIf { System.currentTimeMillis() - it.at < CACHE_TTL_MS }?.let { return it.value }
        val first = inderes.directoryPage(1) ?: return emptyMap()
        val per = first.entries.size.takeIf { it > 0 } ?: return emptyMap()
        val pages = (first.totalCount + per - 1) / per
        val done = AtomicInteger(1)
        val gate = Semaphore(6)
        val all = coroutineScope {
            (2..pages).map { p ->
                async {
                    gate.withPermit {
                        val e = inderes.directoryPage(p)?.entries ?: emptyList()
                        onProgress(Progress("Haetaan Inderesin seurantalista", done.incrementAndGet(), pages))
                        e
                    }
                }
            }.awaitAll().flatten()
        } + first.entries
        val map = all.mapNotNull { e -> InderesClient.yahooSymbol(e.symbol, e.region)?.let { it.uppercase() to e.slug } }.toMap()
        inderesDirectory = Cached(map, System.currentTimeMillis())
        return map
    }

    /** Markkina-arvo USD:nä: kurssi × osakemäärä muunnettuna rivin valuutasta (GBp, JPY …). null jos ei laskettavissa. */
    fun capUsd(r: YahooClient.ScreenRow): Double? {
        val price = r.price ?: return null
        val shares = r.sharesOutstanding?.takeIf { it > 0 } ?: return null
        val cur = r.currency ?: return null
        val fx = yahoo.fxRate(cur, "USD") ?: return null
        return price * shares * fx
    }

    private val capCache = ConcurrentHashMap<String, Cached<YahooClient.CapitalData?>>()

    /**
     * Taikakaava / PEGY / molemmat. Taikakaavan tilinpäätöserät haetaan vain lupaavimmille (esijärjestys ennusteen
     * E/P:n ja ROE:n mukaan), jotta Yahoo ei rajoita hakuja.
     */
    private suspend fun formulaOrder(ok: List<Analysis>, st: ScreenSettings, onProgress: (Progress) -> Unit): List<Ranked> = coroutineScope {
        fun key(a: Analysis) = InderesClient.matchKey(a.holding.name)
        val uniq = ok.distinctBy { key(it) }
        val magicRank: Map<String, Pair<Int, Formulas.Magic>> = if (st.magic) {
            val pre = uniq.filter { !Formulas.excludedFromMagic(it) }.sortedByDescending { a ->
                val k = KeyFigures.of(a); (k.forwardPe?.takeIf { it > 0 }?.let { 1 / it } ?: 0.0) + (k.roe ?: 0.0)
            }.take(MAGIC_FETCH)
            val done = AtomicInteger(0)
            val gate = Semaphore(4)
            val m = pre.map { a ->
                async {
                    gate.withPermit {
                        val sym = a.holding.symbol
                        // Haetaan rajoituksesta huolimatta (pyyntö odottaa ja yrittää uudelleen); vain onnistunut tulos välimuistiin
                        val c = capCache.fresh(sym)?.value
                            ?: runCatching { yahoo.capitalData(sym) }.getOrNull()?.also { capCache[sym] = Cached(it, System.currentTimeMillis()) }
                        onProgress(Progress("Haetaan taikakaavan tilinpäätöserät", done.incrementAndGet(), pre.size))
                        Formulas.magic(a, c)?.let { a to it }
                    }
                }
            }.awaitAll().filterNotNull()
            val ey = m.sortedByDescending { it.second.earningsYield }.mapIndexed { i, p -> key(p.first) to i + 1 }.toMap()
            val roc = m.sortedByDescending { it.second.returnOnCapital }.mapIndexed { i, p -> key(p.first) to i + 1 }.toMap()
            m.sortedBy { ey[key(it.first)]!! + roc[key(it.first)]!! }
                .mapIndexed { i, p -> key(p.first) to ((i + 1) to p.second) }.toMap()
        } else emptyMap()
        val pegyRank: Map<String, Pair<Int, Formulas.Pegy>> = if (st.pegy) {
            uniq.mapNotNull { a -> Formulas.pegy(a, st.pegyMaxGrowth)?.let { a to it } }.sortedBy { it.second.value }
                .mapIndexed { i, p -> key(p.first) to ((i + 1) to p.second) }.toMap()
        } else emptyMap()
        val buffettRank: Map<String, Pair<Int, Formulas.Buffett>> = if (st.buffett) {
            val b = uniq.mapNotNull { a -> Formulas.buffett(a, st.buffettLimits).first?.let { a to it } }
            val r1 = b.sortedByDescending { it.second.roe }.mapIndexed { i, p -> key(p.first) to i + 1 }.toMap()
            val r2 = b.sortedByDescending { it.second.earningsYield }.mapIndexed { i, p -> key(p.first) to i + 1 }.toMap()
            b.sortedBy { r1[key(it.first)]!! + r2[key(it.first)]!! }
                .mapIndexed { i, p -> key(p.first) to ((i + 1) to p.second) }.toMap()
        } else emptyMap()
        fun magicText(m: Formulas.Magic, r: Int) = "Taikakaava sija $r: tulostuotto EBIT/EV ${ReturnModel.fmt1(m.earningsYield * 100)}${NB}%, " +
            "pääoman tuotto ${ReturnModel.pct0(m.returnOnCapital).replace(" ", NB.toString())}"
        fun pegyText(p: Formulas.Pegy, r: Int) = "PEGY sija $r: ${ReturnModel.fmt2(p.value)} = P/E ${ReturnModel.fmt1(p.pe)} ÷ " +
            "(kasvu ${ReturnModel.fmt1(p.growth * 100)}${NB}%" + (if (st.pegyMaxGrowth != null && p.growth >= st.pegyMaxGrowth) " (yläraja)" else "") + " + osinko ${ReturnModel.fmt1(p.dividend * 100)}${NB}%)" +
            if (p.value < 1) " · alle 1" else ""
        fun pct(x: Double) = ReturnModel.pct0(x).replace(" ", NB.toString())
        fun buffettText(b: Formulas.Buffett, r: Int) = "Buffett sija $r: ennuste-ROE ${pct(b.roe)}, tulostuotto ${ReturnModel.fmt1(b.earningsYield * 100)}${NB}%" +
            (b.gearing?.let { if (it < 0.005) ", nettokassa" else ", velkaant. ${pct(it)}" } ?: "") + (b.dispersion?.let { ", ennusteiden hajonta ${pct(it)}" } ?: "")
        uniq.mapNotNull { a ->
            val k = key(a)
            val parts = listOfNotNull(
                if (st.magic) (magicRank[k] ?: return@mapNotNull null).let { it.first to magicText(it.second, it.first) } else null,
                if (st.pegy) (pegyRank[k] ?: return@mapNotNull null).let { it.first to pegyText(it.second, it.first) } else null,
                if (st.buffett) (buffettRank[k] ?: return@mapNotNull null).let { it.first to buffettText(it.second, it.first) } else null,
            )
            Triple(a, parts.sumOf { it.first }.toDouble() / parts.size, parts.joinToString(" · ") { it.second })
        }.sortedBy { it.second }.map { (a, avg, note) -> Ranked(0, a, avgRank = avg, note = note) }
    }



    /** Maiden seulontarivit (maa, rivi), suurimmasta alkaen; epäonnistuneet maat [failed]-listaan. */
    private suspend fun scanRegions(regions: List<Region>, minCapUsd: Double, maxCapUsd: Double?, failed: MutableList<String>,
                                    onProgress: (Progress) -> Unit): List<Pair<Region, YahooClient.ScreenRow>> {
        val gate = Semaphore(4)
        val doneRegions = AtomicInteger(0)
        val scannedCount = AtomicInteger(0)
        onProgress(Progress("Seulotaan pörssejä", 0, regions.size))
        return coroutineScope {
            regions.map { region ->
                async {
                    gate.withPermit {
                        val fx = yahoo.fxRate("USD", region.currency)
                        if (fx == null) { synchronized(failed) { failed += region.name }; return@withPermit emptyList() }
                        // Alayksikkömaassa (Lontoo) Yahoon markkina-arvo voi olla puntina tai penneinä:
                        // alaraja puntina ja yläraja penneinä = väljä haku, tarkka rajaus kutsujassa (capUsd).
                        val minLocal = minCapUsd * fx
                        val maxLocal = maxCapUsd?.let { it * fx * (if (region.minorUnits) 100 else 1) }
                        val out = mutableListOf<Pair<Region, YahooClient.ScreenRow>>()
                        var offset = 0
                        var pages = 0
                        while (pages < MAX_PAGES_PER_REGION && isActive) {
                            val page = yahoo.screenPage(region.code, region.exchanges, minLocal, maxLocal, offset)
                                ?: run { kotlinx.coroutines.delay(2000); yahoo.screenPage(region.code, region.exchanges, minLocal, maxLocal, offset) }
                            if (page == null) { if (out.isEmpty()) synchronized(failed) { failed += region.name }; break }
                            out += page.second.map { region to it }
                            scannedCount.addAndGet(page.second.size)
                            pages++; offset += 250
                            if (page.second.size < 250 || offset >= page.first) break
                        }
                        onProgress(Progress("Seulotaan pörssejä · ${scannedCount.get()} yhtiötä", doneRegions.incrementAndGet(), regions.size))
                        out
                    }
                }
            }.awaitAll().flatten()
        }
    }

    /** Yksi seulontarivi täydellä mallilla (Yahoo + Inderes), välimuistin kautta. */
    private fun analyzeRow(row: YahooClient.ScreenRow, inderesMap: Map<String, String>, norm: CurrencyNormalizer, fairPe: Double): Analysis {
        val h = Holding(id = "scr-" + row.symbol, name = CompanyResolver.cleanName(row.name), symbol = row.symbol,
            note = row.exchange, inderesSlug = "")
        val f = fundCache.fresh(row.symbol)?.value
            ?: runCatching { yahoo.fundamentals(row.symbol) }.getOrNull()
                .also { if (!yahoo.rateLimited) fundCache[row.symbol] = Cached(it, System.currentTimeMillis()) }
        val slug = inderesMap[row.symbol.uppercase()]
        val est = slug?.let { s ->
            estCache.fresh(s)?.value ?: runCatching { inderes.estimate(s) }.getOrNull()
                .also { estCache[s] = Cached(it, System.currentTimeMillis()) }
        }
        val fn = f?.let { norm.fundamentals(it) }
        val estN = est?.let { e -> fn?.currency?.let { norm.estimate(e, it) } ?: e }?.takeIf { norm.sameCompany(it, fn) }
        return ReturnModel.analyze(h, fn, fairPe, null, listOfNotNull(estN))
    }

    /**
     * Indeksien tuotto-odotukset samalla mallilla kuin osakkeilla: indeksin suurimmat kotimaiset yhtiöt
     * analysoidaan ja painotetaan markkina-arvolla (indeksit ovat markkina-arvopainotettuja; Yahoo ei anna
     * indekseille ennusteita). Lopuksi kaikki yhtiöt yhdessä = kehittyneet markkinat.
     */
    suspend fun compareIndices(
        fairPe: Double = ReturnModel.DEFAULT_FAIR_PE,
        onProgress: (Progress) -> Unit = {},
    ): IndexComparison = withContext(Dispatchers.IO) {
        val defs = IndexComparison.INDICES
        // 0) Buffett-indikaattori: koko markkinan markkina-arvo (yhtiöt ≥ 50 milj. $, pääpörssin mukaan) / IMF:n BKT-ennuste
        val failed = mutableListOf<String>()
        val all = scanRegions(REGIONS, 5e7, null, failed, onProgress).distinctBy { it.second.symbol }
        val bySymbol = all.associate { it.second.symbol to it.second }
        val primary = IndexComparison.primaryListings(all.mapNotNull { (reg, r) ->
            val cap = capUsd(r) ?: return@mapNotNull null
            val fx = r.currency?.let { yahoo.fxRate(it, "USD") } ?: return@mapNotNull null
            IndexComparison.Listing(reg.code, r.symbol, InderesClient.matchKey(CompanyResolver.cleanName(r.name)), cap,
                (r.price ?: 0.0) * (r.avgVolume ?: 0.0) * fx, r.financialCurrency)
        }, REGIONS.map { it.currency }.toSet())
        val caps = IndexComparison.marketCaps(primary)
        onProgress(Progress("Haetaan IMF:n BKT-ennusteet", 0, 1))
        val gdp = runCatching { ImfClient().gdpUsdBillions() }.getOrNull()
        val year = java.time.LocalDate.now().year
        fun buffettOf(region: String): IndexComparison.BuffettIndicator? {
            val (cap, n) = caps[region] ?: return null
            val (g, y) = IndexComparison.gdp(gdp, region, year) ?: return null
            return IndexComparison.BuffettIndicator(cap, g, y, n)
        }
        val inderesMap = inderesSymbols(onProgress)
        val norm = CurrencyNormalizer(yahoo::fxRate)
        // 1) Kunkin indeksin ehdokkaat: maan pääpörssilistaukset suurimmasta alkaen (rinnakkaislistaukset pois jo tässä)
        val members: List<Pair<IndexComparison.Def, List<Pair<YahooClient.ScreenRow, Double>>>> = defs.map { d ->
            d to primary.filter { it.region == d.region }.mapNotNull { l -> bySymbol[l.symbol]?.let { it to l.capUsd } }
                .filter { (r, _) -> d.exchanges == null || r.exchangeCode in d.exchanges }
                .sortedByDescending { it.second }.take(d.top * 3)
        }
        // 2) Analyysi markkina-arvojärjestyksessä, kunnes indeksillä on N kotimaista yhtiötä (kotimaa tulee
        //    Yahoon yhtiötiedoista; ulkomaiset rinnakkaislistaukset ohitetaan). Jaetut yhtiöt analysoidaan kerran.
        val analyzed = ConcurrentHashMap<String, Analysis>()
        val agate = Semaphore(8)
        val total = defs.sumOf { it.top }
        val cnt = AtomicInteger(0)
        onProgress(Progress("Analysoidaan indeksien yhtiöt", 0, total))
        val chosen: List<Pair<IndexComparison.Def, List<Pair<Analysis, Double>>>> = coroutineScope {
            members.map { (d, list) ->
                async {
                    val home = mutableListOf<Pair<Analysis, Double>>()
                    val seen = HashSet<String>()
                    for (chunk in list.sortedByDescending { it.second }.chunked(8)) {
                        if (home.size >= d.top || yahoo.rateLimited || !isActive) break
                        val got = chunk.map { (r, cap) ->
                            async {
                                agate.withPermit {
                                    val an = analyzed[r.symbol] ?: analyzeRow(r, inderesMap, norm, fairPe).also { analyzed[r.symbol] = it }
                                    an to cap
                                }
                            }
                        }.awaitAll()
                        for ((an, cap) in got) {
                            if (home.size >= d.top) break
                            if (!IndexComparison.isHome(d, an)) continue
                            if (!seen.add(InderesClient.matchKey(an.holding.name))) continue   // A- ja B-osake kerran
                            home += an to cap
                            onProgress(Progress("Analysoidaan indeksien yhtiöt", cnt.incrementAndGet(), total))
                        }
                    }
                    d to home.toList()
                }
            }.awaitAll()
        }
        val rows = chosen.map { (d, home) -> IndexComparison.aggregate(d.name, d.note, home)
            .copy(buffett = if (d.exchanges == null) buffettOf(d.region) else null) }   // maakohtainen, ei Nasdaq-100:lle
        val world = IndexComparison.aggregate("Kehittyneet markkinat yhteensä", "kaikki yllä olevat yhtiöt markkina-arvolla painotettuna",
            chosen.flatMap { it.second }.distinctBy { it.first.holding.symbol }).let { w ->
                val bs = REGIONS.mapNotNull { buffettOf(it.code) }
                w.copy(buffett = if (bs.isEmpty()) null else IndexComparison.BuffettIndicator(bs.sumOf { it.marketCapUsd }, bs.sumOf { it.gdpUsd },
                    bs.maxOf { it.gdpYear }, bs.sumOf { it.companies }))
            }
        IndexComparison(rows.sortedByDescending { it.expected ?: -1.0 }, world, yahoo.rateLimited,
            (failed + members.filter { it.second.isEmpty() }.map { it.first.name } + (if (gdp == null) listOf("IMF:n BKT-ennusteet") else emptyList())).distinct())
    }

    /** Uusi rajapinta: kattava ja säädettävä haku. */
    suspend fun search(
        requested: ScreenSettings = ScreenSettings(),
        fairPe: Double = ReturnModel.DEFAULT_FAIR_PE,
        onProgress: (Progress) -> Unit = {},
    ): ScreenResult = withContext(Dispatchers.IO) {
        val settings = requested.effective()
        val regions = REGIONS.filter { it.code in settings.regions }
        if (regions.isEmpty()) throw IllegalArgumentException("Valitse vähintään yksi maa.")
        val gate = Semaphore(4)
        val failed = mutableListOf<String>()

        // 1) Kattava seulonta
        val rows = scanRegions(regions, settings.minCapUsd, settings.maxCapUsd, failed, onProgress).map { it.second }
            .distinctBy { it.symbol }
            // Tarkka markkina-arvorajaus itse laskettuna (kurssi × osakemäärä, muunnettuna USD:ksi)
            .filter { r -> capUsd(r)?.let { c -> c >= settings.minCapUsd && (settings.maxCapUsd == null || c <= settings.maxCapUsd) } ?: true }
        if (rows.isEmpty()) throw IllegalStateException("Seulonta ei palauttanut yhtiöitä (Yahoo ei vastannut).")

        // 2) Seuranta: Yahoo-analyytikot tai Inderes (pohjoismaat)
        val inderesMap = if (settings.includeInderes && regions.any { it.nordic }) inderesSymbols(onProgress) else emptyMap()
        val covered = rows.filter { it.analystRating != null || (isNordic(it.symbol) && it.symbol.uppercase() in inderesMap) }

        // 3) Esikarsinta (vain varmat poissulkuehdot) ja analyysijärjestys pikapisteen mukaan
        val toAnalyze = covered
            .filter { preFilter(it, inderesCovered = it.symbol.uppercase() in inderesMap) }
            .sortedByDescending { quickScore(it, fairPe) ?: -1.0 }

        // 4) Täysi analyysi kaikille – keskeytetään vain, jos Yahoo rajoittaa pyyntöjä
        val norm = CurrencyNormalizer(yahoo::fxRate)
        val analyzedCount = AtomicInteger(0)
        val agate = Semaphore(8)
        onProgress(Progress("Analysoidaan seurannassa olevat", 0, toAnalyze.size))
        val analyses = coroutineScope {
            toAnalyze.map { row ->
                async {
                    agate.withPermit {
                        if (yahoo.rateLimited || !isActive) return@withPermit null
                        val a = analyzeRow(row, inderesMap, norm, fairPe)
                        onProgress(Progress("Analysoidaan seurannassa olevat", analyzedCount.incrementAndGet(), toAnalyze.size))
                        a
                    }
                }
            }.awaitAll().filterNotNull()
        }

        // 5) Kelpoisuus ja järjestys; sama yhtiö useassa pörssissä näytetään kerran
        val ok = analyses.filter { a ->
            eligible(a, settings.minAnalysts) &&
                (settings.minReliability == null || Reliability.of(a).level.ordinal <= settings.minReliability.ordinal) &&
                settings.passesFigures(a) &&
                (!settings.noPolitical || ScreenSettings.politicalRisk(a) == null) &&  // poliittiset riskit pois (valinnainen)
                (!settings.noAdr || !ScreenSettings.isAdr(a))                            // ADR:t pois (valinnainen); kotipörssin listaus jää
        }
        // Järjestys valitulla perusteella kaikkien ehdot täyttävien kesken (yhdistelmän sijat koko joukosta)
        val ordered = if (settings.formulaMode) {
            formulaOrder(ok, settings, onProgress)
        } else if (settings.cashMode) {
            ok.filter { ScreenSettings.cashRisk(it, settings) == null }
                .sortedByDescending { it.expected.dividendPart ?: 0.0 }
                .map { a -> val k = KeyFigures.of(a)
                    val nb = '\u00A0'   // sitova väli: luku ja yksikkö samalla rivillä
                    Ranked(0, a, note = "Osinkotuotto ${ReturnModel.fmt1((k.dividendYield ?: 0.0) * 100)}${nb}% · " +
                        "jako-osuus ${ReturnModel.pct0(k.payout ?: 0.0).replace(' ', nb)}") }
                .distinctBy { InderesClient.matchKey(it.analysis.holding.name) }
        } else if (settings.beatMe) {
            // Ensin kaikki omat luvut voittavat, sitten eniten voittavat; tasoissa tuotto-odotus
            val scored = ok.map { a -> a to settings.beats(a) }
            val n = scored.firstOrNull()?.second?.let { it.first.size + it.second.size } ?: 0
            scored.sortedWith(compareByDescending<Pair<Analysis, Pair<List<String>, List<String>>>> { it.second.first.size }
                .thenByDescending { it.first.expected.total ?: -1.0 })
                .map { (a, b) ->
                    val note = if (b.second.isEmpty()) "🏆 Parempi kuin sinä kaikessa (${b.first.size}/$n)"
                        else "Parempi ${b.first.size}/$n: " + (b.first.joinToString().ifEmpty { "–" }) + " · ei: " + b.second.joinToString()
                    val group = when (b.second.size) {
                        0 -> "🏆 Parempia kuin sinä kaikessa ($n/$n)"
                        1 -> "🥈 Lähellä: parempia ${n - 1}/$n luvussa"
                        else -> "Muut lähimmät"
                    }
                    Ranked(0, a, note = note, group = group)
                }
                .distinctBy { InderesClient.matchKey(it.analysis.holding.name) }
        } else Ranking.sort(ok, settings.sortMode).distinctBy { InderesClient.matchKey(it.analysis.holding.name) }
        val beatAll = if (settings.beatMe) ordered.count { it.note?.startsWith("🏆") == true } else null
        // Parempia kuin minä: kaikki täydet JA lähellä olevat (yksi luku jäljessä) näytetään aina, loput täydennetään määrään
        val beatNear = if (settings.beatMe) ordered.count { it.group?.startsWith("🥈") == true } else null
        val limit = maxOf(settings.count, (beatAll ?: 0) + (beatNear ?: 0))
        // Osinkoehto: haetaan osinkohistoriaa järjestyksessä, kunnes haluttu määrä löytyy (ei turhia hakuja)
        val picked = mutableListOf<Ranked>()
        val divFilter = settings.divMonths.isNotEmpty() || settings.divPerYear != null
        var checked = 0
        val cal = runCatching { inderes.dividendCalendar() }.getOrDefault(emptyMap())
        var divStopped = false
        for (r in ordered) {
            if (picked.size >= limit) break
            // Ilman osinkoehtoa löydöt näytetään AINA: Yahoon pyyntörajoitus vain jättää osinkoaikataulun hakematta.
            // Osinkoehdon kanssa aikataulu on pakko tietää, joten rajoituksessa lopetetaan ja kerrotaan siitä.
            if (divFilter && yahoo.rateLimited) { divStopped = true; break }
            if (divFilter && (r.analysis.fundamentals?.dividendYield ?: 0.0) <= 0.0 && (r.analysis.expected.dividendPart ?: 0.0) <= 0.0) continue
            val sym = r.analysis.holding.symbol
            val sch = cal[sym.uppercase()]?.let { DividendSchedule.fromEvents(it) }
                ?: divCache.fresh(sym)?.value
                ?: if (yahoo.rateLimited) null else runCatching { yahoo.dividendSchedule(sym) }.getOrNull()
                    .also { divCache[sym] = Cached(it, System.currentTimeMillis()) }
            checked++
            if (divFilter) onProgress(Progress("Tarkistetaan osinkoaikataulut", checked, ordered.size))
            if (DividendSchedule.matches(sch, settings.divMonths, settings.divPerYear, settings.divByPayment)) {
                picked += r.copy(analysis = r.analysis.copy(dividendSchedule = sch))
            }
        }
        val ranked = picked.mapIndexed { i, r -> r.copy(rank = i + 1) }
        val best = ranked.map { it.analysis }
        // Seurannassa = Yahoo-analyytikkoarvio TAI Inderes-ennusteet löytyivät (hakemistossa on myös seuraamattomia)
        val coveredCount = rows.count { it.analystRating != null } +
            analyses.count { a -> a.estimates.isNotEmpty() && rows.firstOrNull { it.symbol == a.holding.symbol }?.analystRating == null }
        ScreenResult(best, ranked, rows.size, coveredCount, toAnalyze.size, analyses.size, ordered.size, yahoo.rateLimited, failed.toList(),
            dividendChecked = if (divFilter) checked else null, dividendStopped = divStopped, beatAll = beatAll, beatNear = beatNear)
    }

    /** Vanha rajapinta (oletusasetukset, palauttaa vain parhaat). */
    suspend fun findBest(
        count: Int = 4,
        fairPe: Double = ReturnModel.DEFAULT_FAIR_PE,
        onProgress: (Progress) -> Unit = {},
    ): List<Analysis> = search(ScreenSettings(count = count), fairPe, onProgress).best
}
