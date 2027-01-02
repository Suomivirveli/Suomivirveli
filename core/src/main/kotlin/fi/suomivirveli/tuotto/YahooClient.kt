// Copyright (c) 2026 Rauno Asp. All rights reserved.
package fi.suomivirveli.tuotto

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * Hakee tiedot Yahoo Financen julkisista (epävirallisista) rajapinnoista.
 * quoteSummary vaatii evästeen + "crumb"-tunnisteen; jos se epäonnistuu, käytetään
 * pelkkää kurssidataa (chart), jolloin tuotto-odotus voidaan laskea omilla syötteillä.
 */
class YahooClient(client: OkHttpClient? = null) {
    private val cookieStore = mutableMapOf<String, Cookie>()
    private val jar = object : CookieJar {
        override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
            synchronized(cookieStore) { cookies.forEach { cookieStore[it.name + "@" + it.domain] = it } }
        }
        override fun loadForRequest(url: HttpUrl): List<Cookie> =
            synchronized(cookieStore) { cookieStore.values.filter { it.matches(url) } }
    }
    private val http: OkHttpClient = (client?.newBuilder() ?: OkHttpClient.Builder())
        .cookieJar(jar)
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .callTimeout(20, TimeUnit.SECONDS)
        .build()
    private val json = Json { ignoreUnknownKeys = true }
    @Volatile private var crumb: String? = null

    /** Peräkkäiset pyyntörajoitukset (HTTP 429), jotka eivät menneet läpi odottamallakaan. */
    private val consecutive429 = java.util.concurrent.atomic.AtomicInteger(0)

    /** true, jos Yahoo rajoittaa pyyntöjä eikä odottaminen auttanut – laajat haut kannattaa keskeyttää. */
    val rateLimited: Boolean get() = consecutive429.get() >= 3

    /** Suorittaa pyynnön; HTTP 429:ssä odottaa (8 s, 16 s) ja yrittää uudelleen. */
    private fun execute(req: Request): Pair<Int, String> {
        var wait = 8_000L
        repeat(3) { attempt ->
            val r = http.newCall(req).execute().use { it.code to (it.body?.string() ?: "") }
            if (r.first != 429) { consecutive429.set(0); return r }
            if (attempt < 2) { Thread.sleep(wait); wait *= 2 }
        }
        consecutive429.incrementAndGet()
        return 429 to ""
    }

    private fun get(url: String): Pair<Int, String> = execute(
        Request.Builder().url(url)
            .header("User-Agent", UA)
            .header("Accept", "application/json,text/plain,*/*")
            .build()
    )

    /** GET crumbilla (sisäiseen käyttöön ja testeihin). */
    fun debugGet(url: String): Pair<Int, String> {
        val c = ensureCrumb()
        return get(url + (if (c != null) (if (url.contains('?')) "&" else "?") + "crumb=" + URLEncoder.encode(c, "UTF-8") else ""))
    }

    /** POST crumbilla (sisäiseen käyttöön ja testeihin). */
    fun debugPost(url: String, body: String): Pair<Int, String> {
        val c = ensureCrumb() ?: return 0 to ""
        val req = Request.Builder().url(url + "&crumb=" + URLEncoder.encode(c, "UTF-8"))
            .header("User-Agent", UA).post(body.toRequestBody("application/json".toMediaType())).build()
        return http.newCall(req).execute().use { it.code to (it.body?.string() ?: "") }
    }

    private fun ensureCrumb(): String? {
        crumb?.let { return it }
        runCatching { get("https://fc.yahoo.com/") }
        val (code, body) = runCatching { get("https://query2.finance.yahoo.com/v1/test/getcrumb") }.getOrNull() ?: return null
        val c = body.trim()
        if (code == 200 && c.isNotEmpty() && !c.startsWith("{") && !c.contains("<") && c.length < 40) {
            crumb = c
            return c
        }
        return null
    }

    /** Hakee tunnusluvut. Heittää poikkeuksen, jos edes kurssia ei saada. */
    fun fundamentals(symbol: String): Fundamentals {
        val modules = "price,summaryDetail,financialData,defaultKeyStatistics,earningsTrend,assetProfile"
        val enc = URLEncoder.encode(symbol, "UTF-8")
        var problem = "Yahoo ei vastannut (yhteysvirhe)"
        for (attempt in 0..1) {
            val c = ensureCrumb()
            val url = "https://query2.finance.yahoo.com/v10/finance/quoteSummary/$enc?modules=$modules" +
                (c?.let { "&crumb=" + URLEncoder.encode(it, "UTF-8") } ?: "")
            val (code, body) = runCatching { get(url) }.getOrNull() ?: break
            problem = when (code) {
                429 -> "Yahoo rajoitti hakuja (liian monta pyyntöä)"
                401, 403 -> "Yahoo hylkäsi tunnistuksen (HTTP $code)"
                404 -> "Yahoo ei tunne tunnusta $symbol"
                200 -> "Yahoo ei antanut tunnuslukuja"
                else -> "Yahoo ei antanut tunnuslukuja (HTTP $code)"
            }
            if (code == 200) {
                parseQuoteSummary(symbol, body)?.let { f ->
                    // Rahoitusyhtiöille tase (oma pääoma, taseen loppusumma) velkavipuarvioon
                    if (f.finKind != Fundamentals.FinKind.NONE) {
                        val (assets, equity) = balance(symbol)
                        return f.copy(totalAssets = assets, totalEquity = equity)
                    }
                    return f
                }
                break
            }
            if (code == 401 || code == 403) { crumb = null; continue }
            break
        }
        // Varasuunnitelma: pelkkä kurssi chart-rajapinnasta
        val chart = chart(symbol, "1y")
        return Fundamentals(
            symbol = symbol,
            price = chart.last,
            currency = chart.currency,
            fiftyTwoWeekHigh = chart.closes.maxOrNull(),
            fiftyTwoWeekLow = chart.closes.minOrNull(),
            fetchProblem = problem,
        )
    }

    /** Viimeisin taseen loppusumma ja oma pääoma Yahoon aikasarjasta (neljännes, varalla vuosi). */
    fun balance(symbol: String): Pair<Double?, Double?> {
        val enc = URLEncoder.encode(symbol, "UTF-8")
        val now = System.currentTimeMillis() / 1000
        val url = "https://query2.finance.yahoo.com/ws/fundamentals-timeseries/v1/finance/timeseries/$enc" +
            "?type=quarterlyTotalAssets,quarterlyStockholdersEquity,annualTotalAssets,annualStockholdersEquity" +
            "&period1=${now - 3 * 365 * 86400L}&period2=$now"
        val (code, body) = runCatching { get(url) }.getOrNull() ?: return null to null
        if (code != 200) return null to null
        return parseBalance(body)
    }

    /**
     * Taikakaavan tilinpäätöserät viimeisimmästä vuositilinpäätöksestä (Yahoon aikasarja, tilinpäätösvaluutta):
     * EBIT, nettotulos, lyhytaikaiset varat ja velat, kassa, lyhytaikainen korollinen velka, aineelliset käyttöomaisuushyödykkeet.
     */
    fun capitalData(symbol: String): CapitalData? {
        val enc = URLEncoder.encode(symbol, "UTF-8")
        val now = System.currentTimeMillis() / 1000
        val url = "https://query2.finance.yahoo.com/ws/fundamentals-timeseries/v1/finance/timeseries/$enc" +
            "?type=annualEBIT,annualNetIncome,annualCurrentAssets,annualCurrentLiabilities,annualCashAndCashEquivalents," +
            "annualCurrentDebt,annualNetPPE&period1=${now - 4 * 365 * 86400L}&period2=$now"
        val (code, body) = runCatching { get(url) }.getOrNull() ?: return null
        if (code != 200) return null
        return parseCapitalData(body)
    }

    fun parseCapitalData(body: String): CapitalData? {
        val res = runCatching { json.parseToJsonElement(body).obj?.get("timeseries").obj?.get("result").arr }.getOrNull() ?: return null
        val m = res.mapNotNull { e ->
            val o = e.obj ?: return@mapNotNull null
            val type = o["meta"].obj?.get("type").arr?.firstOrNull().str ?: return@mapNotNull null
            val v = o[type].arr?.lastOrNull { it.obj?.get("reportedValue") != null }.obj?.get("reportedValue").obj?.get("raw").num
            v?.let { type.removePrefix("annual") to it }
        }.toMap()
        if (m.isEmpty()) return null
        return CapitalData(m["EBIT"], m["NetIncome"], m["CurrentAssets"], m["CurrentLiabilities"],
            m["CashAndCashEquivalents"], m["CurrentDebt"], m["NetPPE"])
    }

    data class CapitalData(
        val ebit: Double?, val netIncome: Double?, val currentAssets: Double?, val currentLiabilities: Double?,
        val cash: Double?, val currentDebt: Double?, val netPpe: Double?,
    ) {
        /** Greenblattin sijoitettu pääoma: nettokäyttöpääoma (ilman kassaa ja lyhytaikaista korollista velkaa, vähintään 0) + aineelliset käyttöomaisuushyödykkeet. */
        val capital: Double? get() {
            val ppe = netPpe ?: return null
            val ca = currentAssets ?: return null
            val cl = currentLiabilities ?: return null
            val nwc = (ca - (cash ?: 0.0)) - (cl - (currentDebt ?: 0.0))
            return (maxOf(nwc, 0.0) + ppe).takeIf { it > 0 }
        }
        /** EBIT / nettotulos (valuutaton suhde: korot ja verot). */
        val ebitToNet: Double? get() = if (ebit != null && netIncome != null && ebit > 0 && netIncome > 0) ebit / netIncome else null
    }

    fun parseBalance(body: String): Pair<Double?, Double?> {
        val res = runCatching { json.parseToJsonElement(body).obj?.get("timeseries").obj?.get("result").arr }.getOrNull() ?: return null to null
        val m = res.mapNotNull { e ->
            val o = e.obj ?: return@mapNotNull null
            val type = o["meta"].obj?.get("type").arr?.firstOrNull().str ?: return@mapNotNull null
            val v = o[type].arr?.lastOrNull { it.obj?.get("reportedValue") != null }.obj?.get("reportedValue").obj?.get("raw").num
            v?.let { type to it }
        }.toMap()
        return (m["quarterlyTotalAssets"] ?: m["annualTotalAssets"]) to (m["quarterlyStockholdersEquity"] ?: m["annualStockholdersEquity"])
    }

    data class Chart(
        val last: Double,
        val previousClose: Double?,
        val closes: List<Double>,
        val currency: String?,
        val name: String? = null,
        val instrumentType: String? = null,
        val shortName: String? = null,
    )

    fun chart(symbol: String, range: String = "1y"): Chart {
        val enc = URLEncoder.encode(symbol, "UTF-8")
        val (code, body) = get("https://query1.finance.yahoo.com/v8/finance/chart/$enc?range=$range&interval=1d")
        if (code != 200) error("Kurssihaku epäonnistui ($symbol, HTTP $code)")
        return parseChart(body) ?: error("Kurssidataa ei löytynyt ($symbol)")
    }

    /** Osinkoaikataulu viimeisen 12 kk osinkohistoriasta (irtoamispäivät). null jos haku epäonnistui. */
    fun dividendSchedule(symbol: String): DividendSchedule? {
        val enc = URLEncoder.encode(symbol, "UTF-8")
        val (code, body) = runCatching { get("https://query1.finance.yahoo.com/v8/finance/chart/$enc?range=2y&interval=1mo&events=div") }.getOrNull() ?: return null
        if (code != 200) return null
        return DividendSchedule.fromDates(DividendSchedule.parseYahoo(body))
    }

    /** Helsingin pörssin (OMXH25) 30 pv toteutunut volatiliteetti Yahoon päivädatasta. */
    fun helsinkiVolatility(): MarketVolatility? = runCatching { chart("^OMXH25", "2y") }.getOrNull()?.let { MarketVolatility.of(it.closes) }

    /** VIX: ensisijaisesti Yahoo, varalla Cboen virallinen päivädata (CSV). */
    private val fxCache = java.util.concurrent.ConcurrentHashMap<String, Double>()

    /**
     * Valuuttakurssi: 1 [from] = x [to]. Yahoo-tunnus esim. SEKEUR=X. null jos ei saatavilla.
     * Tunnistaa alayksiköt (kirjainkoko merkitsee): GBp/GBX = 1/100 GBP, ZAc = 1/100 ZAR, ILA = 1/100 ILS.
     */
    fun fxRate(from: String, to: String): Double? {
        if (from == to) return 1.0
        val (fMajor, fFactor) = majorUnit(from)
        val (tMajor, tFactor) = majorUnit(to)
        val major = fxRateMajor(fMajor, tMajor) ?: return null
        // 1 from = (1/fFactor) fMajor = major/fFactor tMajor = major*tFactor/fFactor to
        return major * tFactor / fFactor
    }

    private fun fxRateMajor(from: String, to: String): Double? {
        val f = from.uppercase(); val t = to.uppercase()
        if (f == t) return 1.0
        val key = "$f$t"
        fxCache[key]?.let { return it }
        val r = runCatching { chart("$key=X", "5d").last }.getOrNull()?.takeIf { it > 0 }
            ?: runCatching { chart("$t$f=X", "5d").last }.getOrNull()?.takeIf { it > 0 }?.let { 1 / it }
        r?.let { fxCache[key] = it }
        return r
    }

    fun vix(): VixInfo {
        val yahoo = runCatching { chart("^VIX", "1y") }
        yahoo.getOrNull()?.let { return ReturnModel.vixInfo(it.closes, it.last, it.previousClose) }
        val closes = runCatching {
            val (code, body) = get("https://cdn.cboe.com/api/global/us_indices/daily_prices/VIX_History.csv")
            if (code == 200) parseCboeCsv(body) else emptyList()
        }.getOrDefault(emptyList())
        if (closes.isEmpty()) throw yahoo.exceptionOrNull() ?: IllegalStateException("VIX-dataa ei saatu")
        val year = closes.takeLast(252)
        return ReturnModel.vixInfo(year, year.last(), year.dropLast(1).lastOrNull())
    }

    /** Cboe: DATE,OPEN,HIGH,LOW,CLOSE -> päätöskurssit aikajärjestyksessä. */
    fun parseCboeCsv(body: String): List<Double> = body.lineSequence()
        .drop(1)
        .mapNotNull { line -> line.split(',').getOrNull(4)?.trim()?.toDoubleOrNull() }
        .toList()

    /** Rivi Yahoon osakeseulonnasta (kevyet tiedot esikarsintaan). */
    data class ScreenRow(
        val symbol: String,
        val name: String,
        val exchange: String?,
        val price: Double?,
        val currency: String?,
        val forwardPe: Double?,
        val epsForward: Double?,
        val epsTrailing: Double?,
        val dividendYield: Double?,
        val marketCap: Double?,
        val trailingPe: Double? = null,
        val fiftyTwoWeekHigh: Double? = null,
        /** Yahoo "averageAnalystRating", esim. "2.2 - Buy" -> 2.2 (1 = vahva osta … 5 = myy). */
        val analystRating: Double? = null,
        val sharesOutstanding: Double? = null,
        /** 3 kk keskimääräinen päivävaihto, kpl (pääpörssin tunnistamiseen). */
        val avgVolume: Double? = null,
        /** Tilinpäätösvaluutta ja pörssin lyhyt koodi (NMS, GER …). */
        val financialCurrency: String? = null,
        val exchangeCode: String? = null,
    )

    /**
     * Yksi sivu Yahoo-osakeseulontaa: maan [exchanges]-pörssien yhtiöt, joiden markkina-arvo on
     * paikallisessa valuutassa välillä [minLocal]–[maxLocal] (null = ei ylärajaa), suurimmasta alkaen.
     * Palauttaa (kokonaismäärä, rivit) tai null, jos haku epäonnistui. Vaatii evästeen ja crumbin.
     */
    fun screenPage(region: String, exchanges: List<String>, minLocal: Double, maxLocal: Double?, offset: Int, size: Int = 250): Pair<Int, List<ScreenRow>>? {
        val body = buildJsonObject {
            put("offset", offset); put("size", size)
            put("sortField", "intradaymarketcap"); put("sortType", "DESC")
            put("quoteType", "EQUITY")
            putJsonObject("query") {
                put("operator", "AND")
                putJsonArray("operands") {
                    addJsonObject { put("operator", "EQ"); putJsonArray("operands") { add("region"); add(region) } }
                    if (exchanges.isNotEmpty()) addJsonObject {
                        put("operator", "or")
                        putJsonArray("operands") {
                            exchanges.forEach { ex -> addJsonObject { put("operator", "EQ"); putJsonArray("operands") { add("exchange"); add(ex) } } }
                        }
                    }
                    if (maxLocal != null) {
                        addJsonObject { put("operator", "BTWN"); putJsonArray("operands") { add("intradaymarketcap"); add(minLocal); add(maxLocal) } }
                    } else {
                        addJsonObject { put("operator", "GT"); putJsonArray("operands") { add("intradaymarketcap"); add(minLocal) } }
                    }
                }
            }
            put("userId", ""); put("userIdType", "guid")
        }.toString()
        for (attempt in 0..1) {
            val c = ensureCrumb() ?: return null
            val url = "https://query2.finance.yahoo.com/v1/finance/screener?crumb=${URLEncoder.encode(c, "UTF-8")}&lang=en-US&region=US&formatted=false"
            val req = Request.Builder().url(url)
                .header("User-Agent", UA)
                .header("Accept", "application/json")
                .post(body.toRequestBody("application/json".toMediaType()))
                .build()
            val (code, text) = runCatching { execute(req) }.getOrNull() ?: return null
            if (code == 401 || code == 403) { crumb = null; continue }
            if (code != 200) return null
            val total = runCatching {
                json.parseToJsonElement(text).obj?.get("finance").obj?.get("result").arr?.firstOrNull().obj?.get("total").num?.toInt()
            }.getOrNull() ?: 0
            return total to parseScreen(text)
        }
        return null
    }

    fun parseScreen(text: String): List<ScreenRow> {
        val quotes = runCatching {
            json.parseToJsonElement(text).obj?.get("finance").obj?.get("result").arr?.firstOrNull().obj?.get("quotes").arr
        }.getOrNull() ?: return emptyList()
        return quotes.mapNotNull { q ->
            val o = q.obj ?: return@mapNotNull null
            val sym = o["symbol"].str ?: return@mapNotNull null
            ScreenRow(
                symbol = sym,
                name = o["longName"].str ?: o["shortName"].str ?: sym,
                exchange = o["fullExchangeName"].str ?: o["exchange"].str,
                price = o["regularMarketPrice"].raw,
                currency = o["currency"].str,
                forwardPe = o["forwardPE"].raw,
                epsForward = o["epsForward"].raw,
                epsTrailing = o["epsTrailingTwelveMonths"].raw,
                // trailingAnnualDividendYield on desimaali; dividendYield prosentteina
                dividendYield = o["trailingAnnualDividendYield"].raw ?: o["dividendYield"].raw?.div(100),
                marketCap = o["marketCap"].raw,
                trailingPe = o["trailingPE"].raw,
                fiftyTwoWeekHigh = o["fiftyTwoWeekHigh"].raw,
                analystRating = o["averageAnalystRating"].str?.substringBefore(' ')?.replace(',', '.')?.toDoubleOrNull(),
                sharesOutstanding = o["sharesOutstanding"].raw,
                avgVolume = o["averageDailyVolume3Month"].raw,
                financialCurrency = o["financialCurrency"].str,
                exchangeCode = o["exchange"].str,
            )
        }
    }

    data class SearchHit(val symbol: String, val name: String, val exchange: String?, val shortName: String? = null)

    /** Yahoo-haku nimellä (osakkeet). Voi palauttaa tyhjän, jos Yahoo rajoittaa pyyntöjä. */
    fun search(query: String): List<SearchHit> {
        val enc = URLEncoder.encode(query, "UTF-8")
        val (code, body) = runCatching { get("https://query2.finance.yahoo.com/v1/finance/search?q=$enc&quotesCount=10&newsCount=0") }
            .getOrNull() ?: return emptyList()
        if (code != 200) return emptyList()
        val quotes = runCatching { json.parseToJsonElement(body).obj?.get("quotes").arr }.getOrNull() ?: return emptyList()
        return quotes.mapNotNull { q ->
            val o = q.obj ?: return@mapNotNull null
            if (o["quoteType"].str != "EQUITY") return@mapNotNull null
            val sym = o["symbol"].str ?: return@mapNotNull null
            SearchHit(sym, o["longname"].str ?: o["shortname"].str ?: sym, o["exchange"].str, o["shortname"].str)
        }
    }

    fun parseChart(body: String): Chart? {
        val root = json.parseToJsonElement(body).obj ?: return null
        val result = root["chart"].obj?.get("result").arr?.firstOrNull().obj ?: return null
        val meta = result["meta"].obj
        val closes = result["indicators"].obj?.get("quote").arr?.firstOrNull().obj?.get("close").arr
            ?.mapNotNull { it.num } ?: emptyList()
        val last = meta?.get("regularMarketPrice").num ?: closes.lastOrNull() ?: return null
        val prev = meta?.get("chartPreviousClose").num?.takeIf { closes.size <= 1 }
            ?: closes.dropLast(1).lastOrNull()
        return Chart(
            last, prev, closes, meta?.get("currency").str,
            name = meta?.get("longName").str ?: meta?.get("shortName").str,
            instrumentType = meta?.get("instrumentType").str,
            shortName = meta?.get("shortName").str,
        )
    }

    fun parseQuoteSummary(symbol: String, body: String): Fundamentals? {
        val root = json.parseToJsonElement(body).obj ?: return null
        val r = root["quoteSummary"].obj?.get("result").arr?.firstOrNull().obj ?: return null
        val price = r["price"].obj
        val sd = r["summaryDetail"].obj
        val fd = r["financialData"].obj
        val ks = r["defaultKeyStatistics"].obj
        val ap = r["assetProfile"].obj
        val trend = r["earningsTrend"].obj?.get("trend").arr
        val nextYear = trend?.mapNotNull { it.obj }?.firstOrNull { it["period"].str == "+1y" }
        val thisYear = trend?.mapNotNull { it.obj }?.firstOrNull { it["period"].str == "0y" }
        val epsTrend = nextYear?.get("epsTrend").obj
        val revs = nextYear?.get("epsRevisions").obj

        val px = price?.get("regularMarketPrice").raw ?: fd?.get("currentPrice").raw
        return Fundamentals(
            symbol = symbol,
            price = px,
            currency = price?.get("currency").str ?: sd?.get("currency").str,
            financialCurrency = fd?.get("financialCurrency").str,
            sector = ap?.get("sector").str,
            industry = ap?.get("industry").str,
            country = ap?.get("country").str,
            forwardPe = ks?.get("forwardPE").raw ?: sd?.get("forwardPE").raw,
            trailingPe = sd?.get("trailingPE").raw,
            forwardEps = ks?.get("forwardEps").raw,
            trailingEps = ks?.get("trailingEps").raw,
            dividendYield = sd?.get("dividendYield").raw ?: sd?.get("trailingAnnualDividendYield").raw,
            payoutRatio = sd?.get("payoutRatio").raw,
            debtToEquity = fd?.get("debtToEquity").raw,
            currentRatio = fd?.get("currentRatio").raw,
            freeCashflow = fd?.get("freeCashflow").raw,
            totalDebt = fd?.get("totalDebt").raw,
            totalCash = fd?.get("totalCash").raw,
            ebitda = fd?.get("ebitda").raw,
            revenueGrowth = fd?.get("revenueGrowth").raw,
            earningsGrowth = fd?.get("earningsGrowth").raw,
            profitMargins = fd?.get("profitMargins").raw,
            evToEbitda = ks?.get("enterpriseToEbitda").raw,
            targetMeanPrice = fd?.get("targetMeanPrice").raw,
            analystCount = fd?.get("numberOfAnalystOpinions").raw?.toInt(),
            recommendationMean = fd?.get("recommendationMean").raw,
            growthNextYear = nextYear?.get("growth").raw,
            fiftyTwoWeekHigh = sd?.get("fiftyTwoWeekHigh").raw,
            fiftyTwoWeekLow = sd?.get("fiftyTwoWeekLow").raw,
            bookValuePerShare = ks?.get("bookValue").raw,
            priceToBook = ks?.get("priceToBook").raw,
            returnOnEquity = fd?.get("returnOnEquity").raw,
            totalRevenue = fd?.get("totalRevenue").raw,
            epsNextYearNow = epsTrend?.get("current").raw,
            epsNextYear30d = epsTrend?.get("30daysAgo").raw,
            epsNextYear90d = epsTrend?.get("90daysAgo").raw,
            revisionsUp30 = revs?.get("upLast30days").raw?.toInt(),
            revisionsDown30 = revs?.get("downLast30days").raw?.toInt(),
            epsAnalysts = nextYear?.get("earningsEstimate").obj?.get("numberOfAnalysts").raw?.toInt(),
            epsNextYearLow = nextYear?.get("earningsEstimate").obj?.get("low").raw,
            epsNextYearHigh = nextYear?.get("earningsEstimate").obj?.get("high").raw,
            epsNextYearAvg = nextYear?.get("earningsEstimate").obj?.get("avg").raw,
            revenueEstimateThisYear = thisYear?.get("revenueEstimate").obj?.get("avg").raw?.takeIf { it > 0 },
            revenueEstimateNextYear = nextYear?.get("revenueEstimate").obj?.get("avg").raw?.takeIf { it > 0 },
            revenueAnalysts = nextYear?.get("revenueEstimate").obj?.get("numberOfAnalysts").raw?.toInt()?.takeIf { it > 0 },
            estimateCurrency = epsTrend?.get("epsTrendCurrency").str,
            revenueCurrency = (nextYear?.get("revenueEstimate").obj?.get("revenueCurrency")
                ?: thisYear?.get("revenueEstimate").obj?.get("revenueCurrency")).str,
            operatingMargins = fd?.get("operatingMargins").raw,
        )
    }

    companion object {
        /** Alayksikkö -> (pääyksikkö, montako alayksikköä pääyksikössä). Kirjainkoko merkitsee (GBp ≠ GBP). */
        fun majorUnit(code: String): Pair<String, Double> = when (code) {
            "GBp", "GBX" -> "GBP" to 100.0
            "ZAc", "ZAC" -> "ZAR" to 100.0
            "ILA" -> "ILS" to 100.0
            else -> code.uppercase() to 1.0
        }

        const val UA = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Mobile Safari/537.36"
    }
}

// ---- JSON-apurit
internal val JsonElement?.obj: JsonObject? get() = this as? JsonObject
internal val JsonElement?.arr: JsonArray? get() = this as? JsonArray
internal val JsonElement?.str: String? get() = (this as? JsonPrimitive)?.takeIf { it.isString }?.content
internal val JsonElement?.num: Double? get() = (this as? JsonPrimitive)?.takeIf { this !is JsonNull && !it.isString }?.doubleOrNull
/** Yahoo palauttaa luvut muodossa {"raw": 1.2, "fmt": "1.20"} tai suoraan lukuna. */
internal val JsonElement?.raw: Double? get() = when (this) {
    is JsonObject -> this["raw"].num
    is JsonPrimitive -> num
    else -> null
}?.takeIf { !it.isNaN() && !it.isInfinite() }

