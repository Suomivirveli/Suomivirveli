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
            )
        }
    }

}

/** Oletussalkku kuvakaappauksen perusteella. Keskihinnat = sovelluksen "Keskihinta". */
object DefaultPortfolio {
    val holdings = listOf(
        Holding("nordea", "Nordea", "NDA-FI.HE", avgPrice = 9.73),
        Holding("keskob", "Kesko B", "KESKOB.HE", avgPrice = 17.85),
        Holding("upm", "UPM-Kymmene", "UPM.HE", avgPrice = 26.99),
        Holding("valmet", "Valmet", "VALMT.HE", avgPrice = 26.77),
        Holding("sampo", "Sampo A", "SAMPO.HE", avgPrice = 7.76),
        Holding("fortum", "Fortum", "FORTUM.HE", avgPrice = 14.97),
        Holding("auroora", "Auroora Group", "AUROORA.HE", avgPrice = 6.54),
        Holding("mandatum", "Mandatum", "MANTA.HE", avgPrice = 4.83),
        Holding("nokian", "Nokian Renkaat", "TYRES.HE", avgPrice = 10.48),
        Holding("tokmanni", "Tokmanni Group", "TOKMAN.HE", avgPrice = 10.43),
        // Keskihinta ei näkynyt kuvassa; johdettu: 35,24 / (1 + 2,4393) ≈ 10,25
        Holding("kalmar", "Kalmar", "KALMAR.HE", avgPrice = 10.25),
        Holding("olvi", "Olvi A", "OLVAS.HE", avgPrice = 29.30),
        // Merkintäoikeusannin väliaikainen laji (KESKOBN0126), yhdistyy Kesko B:hen n. 4.12.2026
        Holding("kesko-uudet", "Kesko Uudet 2026", "KESKOB.HE", avgPrice = 17.80,
            note = "Väliaikainen osakelaji – analyysi Kesko B:n luvuilla"),
        Holding("ssab", "SSAB B", "SSABBH.HE"),
    )
}
