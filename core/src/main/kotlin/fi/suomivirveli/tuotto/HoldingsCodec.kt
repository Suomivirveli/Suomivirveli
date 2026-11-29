// Copyright (c) 2026 Rauno Asp. All rights reserved.
package fi.suomivirveli.tuotto

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Tallentaa/lukee yhtiölistan JSON-muodossa. */
object HoldingsCodec {
    fun encode(list: List<Holding>): String = JsonArray(list.map { h ->
        buildJsonObject {
            put("id", h.id); put("name", h.name); put("symbol", h.symbol)
            h.avgPrice?.let { put("avgPrice", it) }
            h.fairPe?.let { put("fairPe", it) }
            h.manualGrowth?.let { put("manualGrowth", it) }
            h.manualForwardPe?.let { put("manualForwardPe", it) }
            h.manualDividendYield?.let { put("manualDividendYield", it) }
            h.note?.let { put("note", it) }
            h.inderesSlug?.let { put("inderesSlug", it) }
            h.dataSymbol?.let { put("dataSymbol", it) }
            h.op?.let { op ->
                put("op", buildJsonObject {
                    put("year", op.year)
                    op.targetPrice?.let { put("targetPrice", it) }
                    op.eps1?.let { put("eps1", it) }
                    op.eps2?.let { put("eps2", it) }
                    op.dps1?.let { put("dps1", it) }
                    op.recommendation?.let { put("recommendation", it) }
                    op.date?.let { put("date", it) }
                })
            }
        }
    }).toString()

    fun decode(text: String): List<Holding> {
        val arr = Json.parseToJsonElement(text) as? JsonArray ?: return emptyList()
        return arr.mapNotNull { e ->
            val o = e as? JsonObject ?: return@mapNotNull null
            Holding(
                id = o["id"].str ?: return@mapNotNull null,
                name = o["name"].str ?: "",
                symbol = o["symbol"].str ?: return@mapNotNull null,
                avgPrice = o["avgPrice"].num,
                fairPe = o["fairPe"].num,
                manualGrowth = o["manualGrowth"].num,
                manualForwardPe = o["manualForwardPe"].num,
                manualDividendYield = o["manualDividendYield"].num,
                note = o["note"].str,
                inderesSlug = o["inderesSlug"].str,
                dataSymbol = o["dataSymbol"].str,
                op = (o["op"] as? JsonObject)?.let { p ->
                    OpInput(
                        year = p["year"].num?.toInt() ?: return@let null,
                        targetPrice = p["targetPrice"].num,
                        eps1 = p["eps1"].num,
                        eps2 = p["eps2"].num,
                        dps1 = p["dps1"].num,
                        recommendation = p["recommendation"].str,
                        date = p["date"].str,
                    )
                },
            )
        }
    }

}

/** Oletussalkku kuvakaappauksen perusteella. Keskihinnat = sovelluksen "Keskihinta". */
object DefaultPortfolio {
    val holdings = listOf(
        Holding("nordea", "Nordea", "NDA-FI.HE", avgPrice = 9.73, inderesSlug = "Nordea"),
        Holding("keskob", "Kesko B", "KESKOB.HE", avgPrice = 17.85, inderesSlug = "Kesko"),
        Holding("upm", "UPM-Kymmene", "UPM.HE", avgPrice = 26.99, inderesSlug = "UPM-Kymmene"),
        Holding("valmet", "Valmet", "VALMT.HE", avgPrice = 26.77, inderesSlug = "Valmet"),
        Holding("sampo", "Sampo A", "SAMPO.HE", avgPrice = 7.76, inderesSlug = "Sampo"),
        Holding("fortum", "Fortum", "FORTUM.HE", avgPrice = 14.97, inderesSlug = "Fortum"),
        Holding("auroora", "Auroora Group", "AUROORA.HE", avgPrice = 6.54, inderesSlug = "Auroora-Group"),
        Holding("mandatum", "Mandatum", "MANTA.HE", avgPrice = 4.83, inderesSlug = "Mandatum"),
        Holding("nokian", "Nokian Renkaat", "TYRES.HE", avgPrice = 10.48, inderesSlug = "Nokian-Tyres"),
        Holding("tokmanni", "Tokmanni Group", "TOKMAN.HE", avgPrice = 10.43, inderesSlug = "Tokmanni-Group"),
        // Keskihinta ei näkynyt kuvassa; johdettu: 35,24 / (1 + 2,4393) ≈ 10,25
        Holding("kalmar", "Kalmar", "KALMAR.HE", avgPrice = 10.25, inderesSlug = "Kalmar"),
        Holding("olvi", "Olvi A", "OLVAS.HE", avgPrice = 29.30, inderesSlug = "Olvi"),
        // Merkintäoikeusannin väliaikainen laji (KESKOBN0126), yhdistyy Kesko B:hen n. 4.12.2026
        Holding("kesko-uudet", "Kesko Uudet 2026", "KESKOB.HE", avgPrice = 17.80,
            note = "Väliaikainen osakelaji – analyysi Kesko B:n luvuilla", inderesSlug = "Kesko"),
        Holding("ssab", "SSAB B", "SSABBH.HE", inderesSlug = "SSAB", dataSymbol = "SSAB-B.ST",
            note = "Ennusteet Tukholman listaukselta (SSAB-B.ST)"),
    )
}
