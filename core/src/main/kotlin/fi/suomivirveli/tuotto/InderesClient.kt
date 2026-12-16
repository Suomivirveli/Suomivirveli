// Copyright (c) 2026 Rauno Asp. All rights reserved.
package fi.suomivirveli.tuotto

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * Lukee Inderesin julkiset (kirjautumattomat) yhtiösivut. Sivut ovat Next.js-sivuja, joiden
 * <script id="__NEXT_DATA__"> sisältää datan JSONina:
 *  - /companies/<slug>:                        tavoitehinta, suositus, riskiluvut, kurssi
 *  - /companies/<slug>/financials-and-estimates: vuosiennusteet (EPS, osinko) usealle vuodelle
 */
class InderesClient(client: OkHttpClient? = null) {
    private val http = (client?.newBuilder() ?: OkHttpClient.Builder())
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .callTimeout(30, TimeUnit.SECONDS)
        .build()
    private val json = Json { ignoreUnknownKeys = true }

    private fun get(url: String): String? {
        val req = Request.Builder().url(url).header("User-Agent", YahooClient.UA).build()
        http.newCall(req).execute().use { r -> return if (r.isSuccessful) r.body?.string() else null }
    }

    /**
     * Inderesin osinkokalenteri (julkinen GraphQL, sama kuin inderes.fi/kalenteri): pohjoismaisten
     * yhtiöiden osingot irtoamis- JA maksupäivineen. Avain = Yahoo-tunnus (esim. KESKOB.HE).
     * Välimuisti 6 h. Tyhjä kartta, jos haku epäonnistuu.
     */
    fun dividendCalendar(today: java.time.LocalDate = java.time.LocalDate.now()): Map<String, List<DividendEvent>> {
        divCal?.let { (t, m) -> if (System.currentTimeMillis() - t < 6 * 3600_000L) return m }
        val all = HashMap<String, MutableList<DividendEvent>>()
        var after: String? = null
        var pages = 0
        while (pages++ < 20) {
            val a = after?.let { ",after:\\\"$it\\\"" } ?: ""
            val q = "{calendarEvents(first:500$a, filter:{date_gte:\\\"${today.minusDays(400)}\\\", date_lte:\\\"$today\\\", " +
                "type:[${DIV_TYPES.joinToString(",")}]}){edges{node{date type dividend paymentDate " +
                "instrument{symbol marketplace{region}}}} pageInfo{hasNextPage endCursor}}}"
            val body = post("https://www.inderes.fi/api/graphql", "{\"query\":\"$q\"}") ?: break
            val page = parseDividendCalendar(body) ?: break
            page.events.forEach { (sym, e) -> all.getOrPut(sym) { mutableListOf() }.add(e) }
            if (!page.hasNext || page.cursor == null) break
            after = page.cursor
        }
        if (all.isEmpty()) return emptyMap()
        val m = all.mapValues { it.value.sortedBy { e -> e.exDate } }
        divCal = System.currentTimeMillis() to m
        return m
    }

    @Volatile private var divCal: Pair<Long, Map<String, List<DividendEvent>>>? = null

    private fun post(url: String, body: String): String? {
        val req = Request.Builder().url(url).header("User-Agent", YahooClient.UA)
            .post(body.toRequestBody("application/json".toMediaType())).build()
        return runCatching { http.newCall(req).execute().use { r -> if (r.isSuccessful) r.body?.string() else null } }.getOrNull()
    }

    data class CalendarPage(val events: List<Pair<String, DividendEvent>>, val hasNext: Boolean, val cursor: String?)

    fun parseDividendCalendar(body: String): CalendarPage? = runCatching {
        val c = json.parseToJsonElement(body).obj?.get("data").obj?.get("calendarEvents").obj ?: return null
        val ev = (c["edges"] as? kotlinx.serialization.json.JsonArray).orEmpty().mapNotNull { edge ->
            val n = edge.obj?.get("node").obj ?: return@mapNotNull null
            val ins = n["instrument"].obj ?: return@mapNotNull null
            val sym = yahooSymbol(ins["symbol"].str, ins["marketplace"].obj?.get("region").str) ?: return@mapNotNull null
            val ex = n["date"].str?.let { runCatching { java.time.LocalDate.parse(it) }.getOrNull() } ?: return@mapNotNull null
            val pay = n["paymentDate"].str?.let { runCatching { java.time.LocalDate.parse(it) }.getOrNull() }
            sym to DividendEvent(ex, pay, n["dividend"].num, n["type"].str)
        }
        val pi = c["pageInfo"].obj
        CalendarPage(ev, (pi?.get("hasNextPage") as? kotlinx.serialization.json.JsonPrimitive)?.content == "true", pi?.get("endCursor").str)
    }.getOrNull()

    /** null = yhtiötä ei löydy tai Inderes ei seuraa sitä. */
    fun estimate(slug: String): AnalystEstimate? {
        val base = "https://www.inderes.fi/companies/$slug"
        val overview = get(base) ?: return null
        val financials = runCatching { get("$base/financials-and-estimates") }.getOrNull()
        return parse(overview, financials, base)
    }

    fun parse(overviewHtml: String, financialsHtml: String?, url: String? = null): AnalystEstimate? {
        val company = company(overviewHtml) ?: return null
        val inst = company["defaultInstrument"].obj ?: return null
        val est = inst["estimateData"].obj?.get("estimates").obj
        val target = est?.get("targetPrice").num
        val rec = est?.get("recommendation").num?.toInt()
        val risk = inst["riskData"].arr?.firstOrNull().obj
        val price = inst["priceData"].obj?.get("lastPrice").num
        // Tavoitehinta ja kurssi ovat yhtiön pääpörssin valuutassa (esim. Telia: SEK)
        val currency = inst["priceData"].obj?.get("tradeCurrency").str
            ?: inst["estimateData"].obj?.get("researchCurrency").str

        val eps = mutableMapOf<Int, Double>()
        val dps = mutableMapOf<Int, Double>()
        val revenue = mutableMapOf<Int, Double>()
        val ebit = mutableMapOf<Int, Double>()
        financialsHtml?.let { company(it) }?.get("defaultInstrument").obj
            ?.get("estimateTransactions").arr?.firstOrNull().obj
            ?.get("estimates").arr?.forEach { e ->
                val o = e.obj ?: return@forEach
                if (o["quarter"].num?.toInt() != 0) return@forEach
                val y = o["year"].num?.toInt() ?: return@forEach
                (o["epsAdjusted"].num ?: o["epsReported"].num)?.let { eps[y] = it }
                o["dividend"].num?.let { dps[y] = it }
                o["revenue"].num?.let { revenue[y] = it }
                (o["ebitAdjusted"].num ?: o["ebitReported"].num)?.let { ebit[y] = it }
            }
        // Varalla etusivun ensimmäinen ennustevuosi
        est?.get("firstEstimateYear").obj?.let { fy ->
            val y = fy["year"].num?.toInt()
            if (y != null) {
                if (y !in eps) fy["epsAdjusted"].num?.let { eps[y] = it }
                if (y !in dps) fy["dividendA"].num?.let { dps[y] = it }
            }
        }
        val fy = est?.get("firstEstimateYear").obj
        val bvps = fy?.let { o ->
            val bv = o["bookValue"].num; val n = o["noOfShares"].num
            if (bv != null && n != null && n > 0) bv / n else null
        }
        if (target == null && eps.isEmpty()) return null
        return AnalystEstimate(
            source = "Inderes",
            targetPrice = target,
            recommendation = rec?.let { recommendationLabel(it) },
            eps = eps.toSortedMap(),
            dps = dps.toSortedMap(),
            date = est?.get("date").str?.take(10),
            businessRisk = risk?.get("businessRisk").num?.toInt(),
            valuationRisk = risk?.get("valuationRisk").num?.toInt(),
            lastPrice = price,
            url = url,
            currency = currency,
            bookValuePerShare = bvps,
            roe = fy?.get("roePercent").num,
            netGearing = fy?.let { o -> val nd = o["netDebt"].num; val bv = o["bookValue"].num
                if (nd != null && bv != null && bv > 0) nd / bv else null },
            revenue = revenue.toSortedMap(),
            ebit = ebit.toSortedMap(),
            reportCurrency = inst["estimateData"].obj?.get("reportingCurrency").str
                ?: inst["estimateData"].obj?.get("researchCurrency").str ?: currency,
            sectorName = company["sector"].obj?.get("sectorname").str,
            industryName = company["sector"].obj?.get("industry").str,
        )
    }

    /** Rivi Inderesin yhtiöhakemistosta (inderes.fi/companies?page=N, aakkosjärjestyksessä). */
    data class DirectoryEntry(val name: String, val slug: String, val symbol: String?, val region: String?)
    data class DirectoryPage(val totalCount: Int, val entries: List<DirectoryEntry>)

    private val pageCache = java.util.concurrent.ConcurrentHashMap<Int, DirectoryPage>()

    fun directoryPage(page: Int): DirectoryPage? {
        pageCache[page]?.let { return it }
        val html = get("https://www.inderes.fi/companies?page=$page") ?: return null
        val parsed = parseDirectory(html) ?: return null
        pageCache[page] = parsed
        return parsed
    }

    fun parseDirectory(html: String): DirectoryPage? {
        val companies = nextData(html)?.get("props").obj?.get("pageProps").obj?.get("payload").obj
            ?.get("data").obj?.get("companies").obj ?: return null
        val total = companies["totalCount"].num?.toInt() ?: 0
        val entries = companies["edges"].arr?.mapNotNull { e ->
            val n = e.obj?.get("node").obj ?: return@mapNotNull null
            val name = n["name"].str ?: return@mapNotNull null
            val slug = n["pageUrl"].str?.substringAfter("/companies/", "")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val inst = n["defaultInstrument"].obj
            DirectoryEntry(name, slug, inst?.get("symbol").str, inst?.get("marketplace").obj?.get("region").str)
        } ?: emptyList()
        return DirectoryPage(total, entries)
    }

    /**
     * Hakee hakemistosta yhtiöt, joiden nimi alkaa hakusanalla. Hakemisto on aakkosjärjestyksessä,
     * joten käytetään binäärihakua (~7 sivua 1900+ yhtiöstä).
     */
    fun searchDirectory(query: String, max: Int = 8): List<DirectoryEntry> {
        // Inderes lajittelee merkkikoodien mukaan (isot ennen pieniä), joten verrataan raakamerkkijonoja
        // ja kirjoitetaan hakusanan alkukirjain isolla.
        val q = query.trim().replaceFirstChar { it.uppercaseChar() }
        val nq = matchKey(query)
        if (nq.isEmpty()) return emptyList()
        val first = directoryPage(1) ?: return emptyList()
        val perPage = first.entries.size.takeIf { it > 0 } ?: return emptyList()
        val pages = (first.totalCount + perPage - 1) / perPage
        var lo = 1
        var hi = pages.coerceAtLeast(1)
        while (lo < hi) {
            val mid = (lo + hi + 1) / 2
            val p = directoryPage(mid)?.entries?.firstOrNull() ?: break
            if (p.name <= q) lo = mid else hi = mid - 1
        }
        val scan = listOf(lo - 1, lo, lo + 1).filter { it in 1..pages }
            .flatMap { directoryPage(it)?.entries ?: emptyList() }
        return scan.filter { matchKey(it.name).startsWith(nq) }.distinctBy { it.slug }.take(max)
    }

    private fun nextData(html: String): JsonObject? {
        val start = html.indexOf("id=\"__NEXT_DATA__\"").takeIf { it >= 0 } ?: return null
        val open = html.indexOf('>', start) + 1
        val close = html.indexOf("</script>", open).takeIf { it > open } ?: return null
        return runCatching { json.parseToJsonElement(html.substring(open, close)) }.getOrNull().obj
    }

    private fun company(html: String): JsonObject? {
        val start = html.indexOf("id=\"__NEXT_DATA__\"").takeIf { it >= 0 } ?: return null
        val open = html.indexOf('>', start) + 1
        val close = html.indexOf("</script>", open).takeIf { it > open } ?: return null
        val root = runCatching { json.parseToJsonElement(html.substring(open, close)) }.getOrNull().obj ?: return null
        return root["props"].obj?.get("pageProps").obj?.get("payload").obj
            ?.get("data").obj?.get("company").obj
    }

    companion object {
        /** Inderesin suositusnumero -> teksti. 2 = Vähennä, 4 = Lisää, 5 = Osta (tarkistettu sivuilta). */
        fun recommendationLabel(n: Int): String = when (n) {
            5 -> "Osta"
            4 -> "Lisää"
            3 -> "Pidä"
            2 -> "Vähennä"
            1 -> "Myy"
            else -> "?"
        }

        /** Vertailuavain: lisäksi yhtiömuodot ja välimerkit pois ("Neste Oyj" -> "neste"). */
        fun matchKey(s: String): String {
            var x = fold(s.lowercase())
            x = x.replace(Regex("\\b(oyj|abp|plc|oy|ab|asa|a/s|publ|corporation|corp|inc|ltd|sa|se|nv)\\b"), " ")
            return x.replace(Regex("[^a-z0-9]"), "")
        }

        private fun fold(s: String): String = s
            .replace('ä', 'a').replace('ö', 'o').replace('å', 'a')
            .replace('é', 'e').replace('ü', 'u').replace('ø', 'o').replace('æ', 'a')

        /** Inderesin tunnus + pörssin maa -> Yahoo-tunnus, esim. ("NDA FI", FINLAND) -> NDA-FI.HE */
        fun yahooSymbol(symbol: String?, region: String?): String? {
            if (symbol.isNullOrBlank()) return null
            val suffix = when (region?.uppercase()) {
                "FINLAND" -> ".HE"
                "SWEDEN" -> ".ST"
                "NORWAY" -> ".OL"
                "DENMARK" -> ".CO"
                else -> return null
            }
            return symbol.trim().replace(' ', '-') + suffix
        }

        /** Johdetaan Inderes-tunniste yhtiön nimestä, esim. "Tokmanni Group" -> "Tokmanni-Group". */
        val DIV_TYPES = listOf("ANNUAL_DIVIDEND", "HALF_YEAR_DIVIDEND", "QUARTERLY_DIVIDEND", "MONTHLY_DIVIDEND",
            "BI_MONTHLY_DIVIDEND", "TRIANNUAL_DIVIDEND", "BONUS_DIVIDEND")

        fun slugFromName(name: String): String = name.trim().replace(Regex("\\s+"), "-")
    }
}
