// Copyright (c) 2026 Rauno Asp. All rights reserved.
package fi.suomivirveli.tuotto

import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/**
 * Osinkoaikataulu Yahoon osinkohistoriasta (viimeiset 12 kk). Päivät ovat IRTOAMISPÄIVIÄ (ex-dividend);
 * maksu tulee yleensä 1–4 viikkoa myöhemmin.
 */
data class DividendSchedule(
    /** Irtoamiskuukaudet (1–12) viimeisen 12 kk ajalta. */
    val months: Set<Int>,
    /** Osinkojen määrä viimeisen 12 kk aikana. */
    val countLast12m: Int,
    val lastDate: LocalDate?,
    val lastAmount: Double?,
) {
    /** Tiheysluokka: 1, 2, 4 tai 12 kertaa vuodessa (3–5 = 4, 6 tai enemmän = 12). 0 = ei osinkoja. */
    val perYear: Int get() = when {
        countLast12m <= 0 -> 0
        countLast12m == 1 -> 1
        countLast12m == 2 -> 2
        countLast12m <= 5 -> 4
        else -> 12
    }

    fun text(): String = if (perYear == 0) "Ei osinkoja viimeisen 12 kk aikana" else
        "Osinko ${perYear}×/v · " + (if (perYear == 12) "kuukausittain" else months.sorted().joinToString(", ") { MONTHS[it - 1] }) +
            " (irtoaminen)"

    companion object {
        val MONTHS = listOf("tammi", "helmi", "maalis", "huhti", "touko", "kesä", "heinä", "elo", "syys", "loka", "marras", "joulu")

        fun fromDates(divs: List<Pair<LocalDate, Double>>, today: LocalDate = LocalDate.now()): DividendSchedule {
            val from = today.minusDays(365)
            val recent = divs.filter { it.first.isAfter(from) && !it.first.isAfter(today) }.sortedBy { it.first }
            return DividendSchedule(recent.map { it.first.monthValue }.toSet(), recent.size,
                recent.lastOrNull()?.first, recent.lastOrNull()?.second)
        }

        /** Yahoo chart ...&events=div -> (päivä, määrä). */
        fun parseYahoo(body: String): List<Pair<LocalDate, Double>> {
            val ev = runCatching {
                Json.parseToJsonElement(body).obj?.get("chart").obj?.get("result").arr?.firstOrNull().obj
                    ?.get("events").obj?.get("dividends").obj
            }.getOrNull() ?: return emptyList()
            return ev.values.mapNotNull { e ->
                val o = e.obj ?: return@mapNotNull null
                val t = o["date"].num?.toLong() ?: return@mapNotNull null
                val amt = o["amount"].num ?: return@mapNotNull null
                LocalDate.ofInstant(Instant.ofEpochSecond(t), ZoneOffset.UTC) to amt
            }
        }

        /** Hakuehto: kuukaudet (tyhjä = mikä tahansa) ja tiheys (null = mikä tahansa). */
        fun matches(s: DividendSchedule?, months: Set<Int>, perYear: Int?): Boolean {
            if (months.isEmpty() && perYear == null) return true
            if (s == null || s.perYear == 0) return false
            if (perYear != null && s.perYear != perYear) return false
            if (months.isNotEmpty() && s.perYear != 12 && s.months.intersect(months).isEmpty()) return false
            return true
        }
    }
}
