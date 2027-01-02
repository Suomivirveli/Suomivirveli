// Copyright (c) 2026 Rauno Asp. All rights reserved.
package fi.suomivirveli.tuotto

/**
 * Indeksien tuotto-odotukset samalla ennustemallilla kuin yksittäisillä osakkeilla.
 * Indeksi ≈ sen N suurinta kotimaista yhtiötä markkina-arvolla painotettuna (indeksit ovat markkina-arvopainotettuja,
 * ja suurimmat yhtiöt muodostavat valtaosan painosta). Yahoo ei anna indekseille tai ETF:ille ennuste-P/E:tä,
 * joten indeksin ennuste kootaan yhtiöiden ennusteista. Jäsenyys on likiarvo (suurimmat, ei virallinen lista).
 */
data class IndexComparison(
    val rows: List<Row>,
    val world: Row,
    val rateLimited: Boolean,
    val failed: List<String>,
) {
    data class Def(val name: String, val note: String, val region: String, val top: Int, val country: String,
                   val exchanges: List<String>? = null)

    data class Row(
        val name: String,
        val note: String,
        /** Markkina-arvopainotettu tuotto-odotus ja sen osat (vuotuinen, desimaali). */
        val expected: Double?,
        val dividend: Double?,
        val growth: Double?,
        val valuation: Double?,
        /** Painotettu ennuste-P/E (harmoninen = indeksin kokonaismarkkina-arvo / kokonaistulos). */
        val pe: Double?,
        /** Analysoitu / yhtiöitä, ja tuotto-odotuksen kattama osuus markkina-arvosta. */
        val withExpected: Int,
        val companies: Int,
        val capCoverage: Double?,
        /** Painavimmat yhtiöt (nimi, paino). */
        val top: List<Pair<String, Double>>,
        /** Maan Buffett-indikaattori (null = ei maakohtainen rivi tai ei laskettavissa). */
        val buffett: BuffettIndicator? = null,
    )

    /** Buffett-indikaattori = osakemarkkinan markkina-arvo / BKT (IMF:n ennuste kuluvalle vuodelle). */
    data class BuffettIndicator(val marketCapUsd: Double, val gdpUsd: Double, val gdpYear: Int, val companies: Int) {
        val ratio: Double get() = marketCapUsd / gdpUsd
    }

    /**
     * Pörssilistaus Buffett-indikaattoriin: maa, tunnus, yhtiön nimiavain, markkina-arvo ja päivävaihto USD:nä,
     * tilinpäätösvaluutta.
     */
    data class Listing(val region: String, val symbol: String, val key: String, val capUsd: Double, val turnoverUsd: Double,
                       val financialCurrency: String?)

    companion object {
        val INDICES = listOf(
            Def("S&P 500", "100 suurinta USA-yhtiötä", "us", 100, "United States"),
            Def("Nasdaq-100", "50 suurinta Nasdaqin USA-yhtiötä", "us", 50, "United States", listOf("NMS", "NGM", "NCM")),
            Def("OMX Helsinki 25", "25 suurinta suomalaista", "fi", 25, "Finland"),
            Def("OMX Stockholm 30", "30 suurinta ruotsalaista", "se", 30, "Sweden"),
            Def("OBX (Oslo)", "25 suurinta norjalaista", "no", 25, "Norway"),
            Def("OMX Copenhagen 25", "25 suurinta tanskalaista", "dk", 25, "Denmark"),
            Def("DAX 40", "40 suurinta saksalaista", "de", 40, "Germany"),
            Def("CAC 40", "40 suurinta ranskalaista", "fr", 40, "France"),
            Def("FTSE 100", "50 suurinta brittiläistä", "gb", 50, "United Kingdom"),
            Def("AEX 25", "25 suurinta hollantilaista", "nl", 25, "Netherlands"),
            Def("SMI 20", "20 suurinta sveitsiläistä", "ch", 20, "Switzerland"),
            Def("FTSE MIB 40", "40 suurinta italialaista", "it", 40, "Italy"),
            Def("IBEX 35", "35 suurinta espanjalaista", "es", 35, "Spain"),
            Def("BEL 20", "20 suurinta belgialaista", "be", 20, "Belgium"),
            Def("ATX 20", "20 suurinta itävaltalaista", "at", 20, "Austria"),
            Def("ISEQ 20", "20 suurinta irlantilaista", "ie", 20, "Ireland"),
            Def("PSI 20", "20 suurinta portugalilaista", "pt", 20, "Portugal"),
            Def("Japani (TOPIX / Nikkei)", "50 suurinta japanilaista", "jp", 50, "Japan"),
            Def("S&P/ASX 50", "50 suurinta australialaista", "au", 50, "Australia"),
            Def("S&P/TSX 60", "60 suurinta kanadalaista", "ca", 60, "Canada"),
            Def("STI (Singapore)", "30 suurinta singaporelaista", "sg", 30, "Singapore"),
        )

        /** Maiden ISO3-koodit IMF:n BKT-aineistoon. */
        val ISO3 = mapOf("fi" to "FIN", "se" to "SWE", "no" to "NOR", "dk" to "DNK", "us" to "USA", "ca" to "CAN",
            "gb" to "GBR", "de" to "DEU", "fr" to "FRA", "nl" to "NLD", "ch" to "CHE", "it" to "ITA", "es" to "ESP",
            "be" to "BEL", "at" to "AUT", "ie" to "IRL", "pt" to "PRT", "jp" to "JPN", "au" to "AUS", "sg" to "SGP")

        const val ADR_HOME_SHARE = 0.2

        /** Lontoon 0-alkuiset tunnukset (esim. 0HKP.L): kansainvälisen kaupankäyntilistan rivit, markkina-arvo usein väärä. */
        private val INTERNATIONAL_ORDER_BOOK = Regex("^0[A-Z0-9]{3}\\.L$")

        /** Suurempi kuin maailman suurin yhtiö = Yahoon yksikkövirhe. */
        const val MAX_SANE_CAP_USD = 8e12

        /**
         * Pääpörssilistaukset: jokainen yhtiö kerran, siinä maassa, jonka pörssissä sillä on suurin vaihto. Esim. Apple
         * Frankfurtissa ja Nvidia Zürichissä ovat rinnakkaislistauksia. Jos yhtiön tilinpäätösvaluutta ei ole minkään
         * seulotun maan valuutta (TSMC: TWD, Samsung: KRW), sen pääpörssi on seulonnan ulkopuolella, eikä se kuulu
         * millekään maalle. Saman yhtiön osakesarjoista (A/B) otetaan suurin.
         */
        fun primaryListings(listings: List<Listing>, currencies: Set<String>): List<Listing> =
            listings.filter { it.capUsd > 0 && it.capUsd <= MAX_SANE_CAP_USD && !INTERNATIONAL_ORDER_BOOK.matches(it.symbol) }
                .filter { l -> l.financialCurrency?.let { c -> YahooClient.majorUnit(c).first.uppercase() in currencies } ?: true }
                .groupBy { it.key }
                .map { (_, ls) ->
                    val best = ls.maxByOrNull { it.turnoverUsd }!!
                    // USA-todistuksella (ASML, Novo Nordisk, Shell, Nokia) voi olla suurin vaihto; kotipörssi voittaa, jos sen
                    // vaihto on vähintään viidesosa. USA-yhtiön rinnakkaislistauksilla (Frankfurt, Wien) vaihto on murto-osa.
                    val nonUs = ls.filter { it.region != "us" }.maxByOrNull { it.turnoverUsd }
                    val home = if (best.region == "us" && nonUs != null && nonUs.turnoverUsd >= ADR_HOME_SHARE * best.turnoverUsd) nonUs.region else best.region
                    // Vaihdetuin sarja: kantaosake (ei etuoikeutettu osake), Volvo B, Mærsk B
                    ls.filter { it.region == home }.maxByOrNull { it.turnoverUsd }!!
                }

        /** Maan osakemarkkinan markkina-arvo (USD) ja yhtiömäärä pääpörssilistauksista. */
        fun marketCaps(primary: List<Listing>): Map<String, Pair<Double, Int>> =
            primary.groupBy { it.region }.mapValues { (_, ls) -> ls.sumOf { it.capUsd } to ls.size }

        /** Kuluvan vuoden BKT-ennuste (tai lähin aiempi vuosi), mrd USD -> USD. */
        fun gdp(gdp: Map<String, Map<Int, Double>>?, region: String, year: Int): Pair<Double, Int>? {
            val m = gdp?.get(ISO3[region] ?: return null) ?: return null
            val y = m.keys.filter { it <= year }.maxOrNull() ?: return null
            return m[y]!! * 1e9 to y
        }

        /** Kotimainen yhtiö (USA: ei ADR:ää eikä kanadalaista; muut: Yahoon kotimaa = indeksin maa). */
        fun isHome(d: Def, a: Analysis): Boolean {
            val c = a.fundamentals?.country ?: return false
            if (ScreenSettings.chinaRisk(a)) return false
            if (d.region == "us") return !ScreenSettings.isAdr(a) && c.equals("United States", ignoreCase = true)
            return c.equals(d.country, ignoreCase = true)
        }

        fun aggregate(name: String, note: String, members: List<Pair<Analysis, Double>>): Row {
            val capAll = members.sumOf { it.second }
            val ok = members.filter { it.first.expected.total != null && it.second > 0 }
            val w = ok.sumOf { it.second }
            fun avg(sel: (ExpectedReturn) -> Double?): Double? {
                val xs = ok.mapNotNull { (a, c) -> sel(a.expected)?.let { it to c } }
                val ws = xs.sumOf { it.second }
                return if (ws > 0) xs.sumOf { it.first * it.second } / ws else null
            }
            val peList = ok.mapNotNull { (a, c) -> a.expected.forwardPe?.takeIf { it > 0 }?.let { it to c } }
            val peW = peList.sumOf { it.second }
            val pe = if (peW > 0) peW / peList.sumOf { (p, c) -> c / p } else null
            return Row(name, note,
                expected = if (w > 0) avg { it.total } else null,
                dividend = avg { it.dividendPart }, growth = avg { it.growthPart }, valuation = avg { it.valuationPart },
                pe = pe, withExpected = ok.size, companies = members.size,
                capCoverage = if (capAll > 0) w / capAll else null,
                top = ok.sortedByDescending { it.second }.take(5).map { it.first.holding.name to it.second / w })
        }

        /** Oma salkku vertailuun: yhtiöiden tuotto-odotusten keskiarvo (sovellus ei tiedä omistusten määriä). */
        fun portfolio(analyses: List<Analysis>): Row? {
            if (analyses.none { it.expected.total != null }) return null
            return aggregate("Oma salkku", "yhtiöidesi keskiarvo, tasapainoin (omistusmääriä ei tallenneta)",
                analyses.map { it to 1.0 })
        }
    }
}
