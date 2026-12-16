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
    /**
     * Tutkituista tuottotekijöistä koottu monitekijämalli, kaikki ennusteista (tasapainoinen keskisija):
     *  - arvo: ennusteen tulostuotto E/P (Greenblattin Magic Formula, Fama–French-arvotekijä)
     *  - laatu: ennuste-ROE (Magic Formula, Novy-Marx / Asness Quality Minus Junk)
     *  - ennustemuutokset: EPS-ennusteen muutos 90 pv (analyytikkojen ennustemomentum)
     *  - tase: matala nettovelkaantumisaste (QMJ:n turvallisuustekijä)
     *  - tuotto-odotus: sovelluksen malli (osinko + kasvu + arvostus + tavoitehinta)
     */
    SMART("Tutkitut tekijät"),
}

/** Järjestetty rivi: sija, analyysi ja yhdistelmässä keskimääräinen sija. */
data class Ranked(val rank: Int, val analysis: Analysis, val avgRank: Double? = null, val note: String? = null,
    /** Ryhmän otsikko listalla (esim. parempia kaikessa / lähellä); null = ei ryhmiä. */
    val group: String? = null)

object Ranking {
    /** Monitekijämallin tekijät: (nimi, arvo, isompi parempi). */
    private fun factors(a: Analysis, k: KeyFigures): List<Triple<String, Double?, Boolean>> = listOf(
        Triple("E/P", k.forwardPe?.takeIf { it > 0 }?.let { 1 / it }, true),
        Triple("ROE", k.roe, true),
        Triple("EPS-muutos", a.fundamentals?.epsRevision90d ?: EpsTrend.of(a).change, true),
        Triple("Nettovelka", k.netGearing, false),
        Triple("Tuotto-odotus", a.expected.total, true),
    )

    private fun rankValues(vals: List<Double?>, higher: Boolean): List<Double> {
        val n = vals.size
        val present = vals.filterNotNull().let { v -> if (higher) v.sortedDescending() else v.sorted() }
        return vals.map { v -> if (v == null) n.toDouble() else (present.indexOf(v) + 1).toDouble() }
    }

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
        if (mode == SortMode.SMART) {
            val f = list.indices.map { factors(list[it], keys[it]) }
            val parts = f[0].indices.map { j -> rankValues(f.map { it[j].second }, f[0][j].third) }.toMutableList()
            // Rahoitusyhtiöiden velkatekijä neutraali (keskisija), ei paras eikä huonoin
            val gi = f[0].indexOfFirst { it.first == "Nettovelka" }
            val mid = (list.size + 1) / 2.0
            parts[gi] = parts[gi].mapIndexed { i, r ->
                if (list[i].fundamentals?.finKind?.let { it != Fundamentals.FinKind.NONE } == true) mid else r }
            val avg = list.indices.map { i -> parts.sumOf { it[i] } / parts.size }
            return list.indices
                .sortedWith(compareBy<Int> { avg[it] }.thenComparator { a, b -> byExpected.compare(list[a], list[b]) })
                .mapIndexed { pos, i -> Ranked(pos + 1, list[i], avg[i]) }
        }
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
        r.note?.let { return it }
        val k = KeyFigures.of(r.analysis, today)
        return when (mode) {
            SortMode.EXPECTED -> null
            SortMode.DIVIDEND -> "Osinkotuotto " + (k.dividendYield?.let { ReturnModel.fmt1(it * 100) + " %" } ?: "–")
            SortMode.ROE -> "ROE " + (k.roe?.let { ReturnModel.pct0(it) } ?: "–")
            SortMode.PE -> "P/E " + (k.forwardPe?.let { ReturnModel.fmt1(it) } ?: "–")
            SortMode.PB -> "P/B " + (k.priceToBook?.let { ReturnModel.fmt2(it) } ?: "–")
            SortMode.COMBINED -> "Yhdistelmäsija Ø " + (r.avgRank?.let { ReturnModel.fmt1(it) } ?: "–")
            SortMode.SMART -> "Tekijäsija Ø " + (r.avgRank?.let { ReturnModel.fmt1(it) } ?: "–") + " (E/P, ROE, EPS-muutos, velka, tuotto-odotus)"
        }
    }
}
