// Copyright (c) 2026 Rauno Asp. All rights reserved.
package fi.suomivirveli.tuotto

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * IMF World Economic Outlook: maiden BKT käypin hinnoin, mrd USD (NGDPD), toteutuneet ja ennusteet.
 * Buffett-indikaattorin nimittäjä: kuluvan vuoden IMF-ennuste (ei toteutunut, joka on jo vanha).
 */
class ImfClient(client: OkHttpClient? = null) {
    private val http = (client?.newBuilder() ?: OkHttpClient.Builder())
        .connectTimeout(20, TimeUnit.SECONDS).readTimeout(40, TimeUnit.SECONDS).build()

    /** ISO3-maakoodi -> (vuosi -> BKT mrd USD). null = haku epäonnistui. */
    fun gdpUsdBillions(): Map<String, Map<Int, Double>>? {
        val req = Request.Builder().url("https://www.imf.org/external/datamapper/api/v1/NGDPD")
            .header("Accept", "application/json").build()
        val body = runCatching { http.newCall(req).execute().use { if (it.isSuccessful) it.body?.string() else null } }.getOrNull() ?: return null
        return parse(body)
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        fun parse(body: String): Map<String, Map<Int, Double>>? = runCatching {
            val v = (json.parseToJsonElement(body) as JsonObject)["values"] as JsonObject
            val g = v["NGDPD"] as JsonObject
            g.mapValues { (_, years) ->
                (years as JsonObject).mapNotNull { (y, x) -> y.toIntOrNull()?.let { yr -> x.jsonPrimitive.doubleOrNull?.let { yr to it } } }.toMap()
            }
        }.getOrNull()
    }
}
