// Copyright (c) 2026 Rauno Asp. All rights reserved.
package fi.suomivirveli.tuotto

import java.time.LocalDate

/** Listan järjestys. Tuotto-odotus näytetään aina, järjestys vain vaihtaa paremmuuden perustetta. */
enum class SortMode(val label: String) {
    EXPECTED("Tuotto-odotus"),
    DIVIDEND("Korkein osinkotuotto"),
    ROE("Korkein ROE"),
    PE("Matalin P/E"),
    PB("Matalin P/B"),
    COMBINED("Yhdistelmä (kaikki 4)"),
}

/** Järjestetty rivi: sija, analyysi ja yhdistelmässä keskimääräinen sija. */
data class Ranked(val rank: Int, val analysis: Analysis, val avgRank: Double? = null)

object Ranking {
    private fun metric(k: KeyFigures, m: SortMode): Double? = when (m) {
        SortMode.DIVIDEND -> k.dividendYield
        SortMode.ROE -> k.roe
        SortMode.PE -> k.forwardPe?.takeIf { it > 0 }
        SortMode.PB -> k.priceToBook?.takeIf { it > 0 }
        else -> null
    }

    private fun higherIsBetter(m: SortMode) = m == SortMode.DIVIDEND || m == SortMode.ROE

    /**
     * Sijat yhdelle luvulle: 1 = paras. Tasaluvut saavat saman sijan. Puuttuva luku = huonoin sija (n),
     * jotta puuttuva data ei paranna sijoitusta.
     */
    private fun ranks(keys: List<KeyFigures>, m: SortMode): List<Double> {
        val n = keys.size
        val vals = keys.map { metric(it, m) }
        val present = vals.filterNotNull().let { v -> if (higherIsBetter(m)) v.sortedDescending() else v.sorted() }
        return vals.map { v -> if (v == null) n.toDouble() else (present.indexOf(v) + 1).toDouble() }
    }

    fun sort(list: List<Analysis>, mode: SortMode, today: LocalDate = LocalDate.now()): List<Ranked> {
        if (list.isEmpty()) return emptyList()
        val byExpected = compareBy<Analysis> { it.expected.total == null }.thenByDescending { it.expected.total ?: 0.0 }
        if (mode == SortMode.EXPECTED) {
            return list.sortedWith(byExpected).mapIndexed { i, a -> Ranked(i + 1, a) }
        }
        val keys = list.map { KeyFigures.of(it, today) }
        if (mode == SortMode.COMBINED) {
            val parts = listOf(SortMode.DIVIDEND, SortMode.ROE, SortMode.PE, SortMode.PB).map { ranks(keys, it) }
            val avg = list.indices.map { i -> parts.sumOf { it[i] } / parts.size }
            return list.indices
                .sortedWith(compareBy<Int> { avg[it] }.thenComparator { a, b -> byExpected.compare(list[a], list[b]) })
                .mapIndexed { pos, i -> Ranked(pos + 1, list[i], avg[i]) }
        }
        val vals = keys.map { metric(it, mode) }
        val cmp = compareBy<Int> { vals[it] == null }
            .thenComparator { a, b ->
                val va = vals[a]; val vb = vals[b]
                if (va == null || vb == null) 0 else if (higherIsBetter(mode)) vb.compareTo(va) else va.compareTo(vb)
            }
            .thenComparator { a, b -> byExpected.compare(list[a], list[b]) }
        return list.indices.sortedWith(cmp).mapIndexed { pos, i -> Ranked(pos + 1, list[i]) }
    }

    /** Lyhyt selite kortille: millä luvulla yhtiö on järjestetty. */
    fun note(r: Ranked, mode: SortMode, today: LocalDate = LocalDate.now()): String? {
        val k = KeyFigures.of(r.analysis, today)
        return when (mode) {
            SortMode.EXPECTED -> null
            SortMode.DIVIDEND -> "Osinkotuotto " + (k.dividendYield?.let { ReturnModel.fmt1(it * 100) + " %" } ?: "–")
            SortMode.ROE -> "ROE " + (k.roe?.let { ReturnModel.pct0(it) } ?: "–")
            SortMode.PE -> "P/E " + (k.forwardPe?.let { ReturnModel.fmt1(it) } ?: "–")
            SortMode.PB -> "P/B " + (k.priceToBook?.let { ReturnModel.fmt2(it) } ?: "–")
            SortMode.COMBINED -> "Yhdistelmäsija Ø " + (r.avgRank?.let { ReturnModel.fmt1(it) } ?: "–")
        }
    }
}
