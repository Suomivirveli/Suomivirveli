package fi.suomivirveli.tuotto

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import okhttp3.OkHttpClient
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
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .build()
    private val json = Json { ignoreUnknownKeys = true }

    private fun get(url: String): String? {
        val req = Request.Builder().url(url).header("User-Agent", YahooClient.UA).build()
        http.newCall(req).execute().use { r -> return if (r.isSuccessful) r.body?.string() else null }
    }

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

        val eps = mutableMapOf<Int, Double>()
        val dps = mutableMapOf<Int, Double>()
        financialsHtml?.let { company(it) }?.get("defaultInstrument").obj
            ?.get("estimateTransactions").arr?.firstOrNull().obj
            ?.get("estimates").arr?.forEach { e ->
                val o = e.obj ?: return@forEach
                if (o["quarter"].num?.toInt() != 0) return@forEach
                val y = o["year"].num?.toInt() ?: return@forEach
                (o["epsAdjusted"].num ?: o["epsReported"].num)?.let { eps[y] = it }
                o["dividend"].num?.let { dps[y] = it }
            }
        // Varalla etusivun ensimmäinen ennustevuosi
        est?.get("firstEstimateYear").obj?.let { fy ->
            val y = fy["year"].num?.toInt()
            if (y != null) {
                if (y !in eps) fy["epsAdjusted"].num?.let { eps[y] = it }
                if (y !in dps) fy["dividendA"].num?.let { dps[y] = it }
            }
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
        )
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

        /** Johdetaan Inderes-tunniste yhtiön nimestä, esim. "Tokmanni Group" -> "Tokmanni-Group". */
        fun slugFromName(name: String): String = name.trim().replace(Regex("\\s+"), "-")
    }
}
