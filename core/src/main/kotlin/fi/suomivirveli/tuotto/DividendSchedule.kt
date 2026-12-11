// Copyright (c) 2026 Rauno Asp. All rights reserved.
package fi.suomivirveli.tuotto

import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/** Yksi osinko: irtoamispäivä, maksupäivä (null = ei tiedossa), määrä ja tyyppi (Inderes: ANNUAL_DIVIDEND tms.). */
data class DividendEvent(val exDate: LocalDate, val payDate: LocalDate?, val amount: Double?, val type: String? = null)

/**
 * Osinkoaikataulu viimeisen 12 kk toteutuneista osingoista.
 *  - Pohjoismaat: Inderesin osinkokalenteri, jossa on sekä irtoamis- että maksupäivä.
 *  - Muut: Yahoon osinkohistoria, jossa on vain irtoamispäivä (maksukuukausi = ei tiedossa).
 */
data class DividendSchedule(
    /** Irtoamiskuukaudet (1–12) viimeisen 12 kk ajalta. */
    val months: Set<Int>,
    /** Osinkojen määrä viimeisen 12 kk aikana. */
    val countLast12m: Int,
    val lastDate: LocalDate?,
    val lastAmount: Double?,
    /** Maksukuukaudet (1–12). null = maksupäiviä ei tiedossa (lähteenä vain Yahoo). */
    val payMonths: Set<Int>? = null,
    /** "Inderes" tai "Yahoo". */
    val source: String = "Yahoo",
) {
    /** Tiheysluokka: 1, 2, 4 tai 12 kertaa vuodessa (3–5 = 4, 6 tai enemmän = 12). 0 = ei osinkoja. */
    val perYear: Int get() = when {
        countLast12m <= 0 -> 0
        countLast12m == 1 -> 1
        countLast12m == 2 -> 2
        countLast12m <= 5 -> 4
        else -> 12
    }

    fun text(): String {
        if (perYear == 0) return "Ei osinkoja viimeisen 12 kk aikana"
        if (perYear == 12) return "Osinko 12×/v · kuukausittain"
        val ex = "irtoaa " + monthList(months)
        val pay = payMonths?.let { "maksetaan " + monthList(it) } ?: "maksukuukausi ei tiedossa"
        return "Osinko ${perYear}×/v · $ex · $pay"
    }

    companion object {
        val MONTHS = listOf("tammi", "helmi", "maalis", "huhti", "touko", "kesä", "heinä", "elo", "syys", "loka", "marras", "joulu")

        fun monthList(m: Set<Int>): String = m.sorted().joinToString(", ") { MONTHS[it - 1] }

        /** Inderesin kalenterista: lisäosingot (BONUS) mukana kuukausissa, mutta eivät kasvata vuosimäärää. */
        fun fromEvents(events: List<DividendEvent>, today: LocalDate = LocalDate.now()): DividendSchedule? {
            val from = today.minusDays(365)
            val recent = events.filter { it.exDate.isAfter(from) && !it.exDate.isAfter(today) }.sortedBy { it.exDate }
            if (recent.isEmpty()) return null
            val regular = recent.count { it.type != "BONUS_DIVIDEND" }.takeIf { it > 0 } ?: recent.size
            val pays = recent.mapNotNull { it.payDate?.monthValue }.toSet()
            return DividendSchedule(recent.map { it.exDate.monthValue }.toSet(), regular, recent.last().exDate, recent.last().amount,
                payMonths = if (recent.all { it.payDate != null }) pays else null, source = "Inderes")
        }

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

        /**
         * Hakuehto: kuukaudet (tyhjä = mikä tahansa) ja tiheys (null = mikä tahansa).
         * byPayment = true: kuukausi verrataan MAKSUkuukausiin; yhtiö, jonka maksupäiviä ei tiedetä, ei läpäise.
         */
        fun matches(s: DividendSchedule?, months: Set<Int>, perYear: Int?, byPayment: Boolean = false): Boolean {
            if (months.isEmpty() && perYear == null) return true
            if (s == null || s.perYear == 0) return false
            if (perYear != null && s.perYear != perYear) return false
            if (months.isNotEmpty() && s.perYear != 12) {
                val m = if (byPayment) s.payMonths ?: return false else s.months
                if (m.intersect(months).isEmpty()) return false
            }
            return true
        }
    }
}
