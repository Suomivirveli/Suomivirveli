// Copyright (c) 2026 Rauno Asp. All rights reserved.
package fi.suomivirveli.tuotto

import fi.suomivirveli.tuotto.ReturnModel.fmt1
import fi.suomivirveli.tuotto.ReturnModel.fmt2
import fi.suomivirveli.tuotto.ReturnModel.pct

/** Kirjoittaa analyysista luettavan suomenkielisen yhteenvedon (otsikko -> kappale). */
object AnalysisWriter {
    fun write(a: Analysis): List<Pair<String, String>> {
        val e = a.expected
        val f = a.fundamentals
        val out = mutableListOf<Pair<String, String>>()

        out += "Tuotto-odotus" to (e.total?.let {
            buildString {
                Industry.of(a)?.let { ind -> append("Toimiala: $ind. ") }
                append("Arvioitu vuosituotto noin 5 vuoden aikavälillä on ${pct(it)}. ")
                append("Se muodostuu osinkotuotosta ${e.dividendPart?.let(::pct) ?: "–"}, tuloskasvusta ${e.growthPart?.let(::pct) ?: "–"} ")
                append("ja arvostuskertoimen muutoksesta ${e.valuationPart?.let(::pct) ?: "–"}")
                e.analystReturn?.let { r -> append("; analyytikoiden tavoitehintaan perustuva 12 kk odotus on ${pct(r)}") }
                append(". Ennusteiden lähde: ${e.source}.")
            }
        } ?: "Tuotto-odotusta ei voitu laskea: ${e.explanation.joinToString(" ")}")

        e.forwardPe?.let { pe ->
            val fair = e.fairPeUsed ?: ReturnModel.DEFAULT_FAIR_PE
            val verdict = when {
                pe < fair * 0.75 -> "selvästi normaalitasoa edullisempi – arvostuksen nousu tukee tuottoa"
                pe < fair * 0.95 -> "hieman normaalitasoa edullisempi"
                pe <= fair * 1.05 -> "lähellä normaalitasoa"
                pe <= fair * 1.4 -> "normaalitasoa kalliimpi – arvostuksen lasku painaa tuottoa"
                else -> "selvästi kallis – tuotto edellyttää vahvaa kasvua"
            }
            val k = KeyFigures.of(a)
            val extra = listOfNotNull(
                f?.trailingPe?.let { "toteutunut P/E ${fmt1(it)}" },
                k.priceToBook?.let { "P/B ${fmt2(it)}" },
                k.roe?.let { "ROE ${ReturnModel.pct0(it)}" + if (k.roeForward) " (ennuste)" else "" },
                f?.evToEbitda?.let { "EV/EBITDA ${fmt1(it)}" },
                k.dividendYield?.takeIf { it > 0 }?.let { "osinkotuotto ${ReturnModel.fmt1(it * 100)} %" },
            ).joinToString(", ")
            out += "Arvostus" to "12 kk ennuste-P/E on ${fmt1(pe)} (normaali ${fmt1(fair)}), eli osake on $verdict." +
                (if (extra.isNotEmpty()) " Muut kertoimet: $extra." else "")
        }

        val growthText = buildString {
            val ests = a.estimates.filter { it.eps.size >= 2 }
            if (ests.isNotEmpty()) {
                ests.forEach { est ->
                    append("${est.source}: EPS " + est.eps.entries.take(4).joinToString(" → ") { (y, v) -> "${y}e ${fmt2(v)}" } + ". ")
                }
            } else {
                f?.growthNextYear?.let { append("Analyytikot odottavat tuloksen muuttuvan ensi vuonna ${pct(it)}. ") }
                if (f?.forwardEps != null && f.trailingEps != null) append("Ennuste-EPS ${fmt2(f.forwardEps)} vs. toteutunut ${fmt2(f.trailingEps)}. ")
            }
            val k = KeyFigures.of(a)
            k.revenue?.let { r ->
                append("Liikevaihto ${KeyFigures.money(r, k.revenueCurrency)}" + (k.revenueYear?.let { " (${it}e)" } ?: " (12 kk)"))
                k.revenueGrowth?.let { append(", kasvu ${pct(it)}") }
                append(". ")
            } ?: f?.revenueGrowth?.let { append("Liikevaihdon kasvu viime vuonna ${pct(it)}. ") }
            k.ebitMargin?.let { m ->
                append("EBIT-% ${ReturnModel.fmt1(m * 100)} %" + (k.ebit?.let { " (EBIT ${KeyFigures.money(it, k.revenueCurrency)})" } ?: "") + ". ")
            }
            k.eps?.let { append("EPS 12 kk ${fmt2(it)} ${k.epsCurrency ?: ""}".trimEnd() + ". ") }
            k.dps?.let { d ->
                append("Osinko 12 kk ${fmt2(d)} ${k.epsCurrency ?: ""}".trimEnd() + "/osake" +
                    (k.dividendYield?.let { " (${ReturnModel.fmt1(it * 100)} %)" } ?: "") +
                    (k.payout?.let { ", jako-osuus ${ReturnModel.pct0(it)} EPS:stä" + if (it > 1) " – osinko ylittää tuloksen" else "" } ?: "") + ". ")
            }
            k.peg?.let { append("PEG ${fmt2(it)}" + when { it < 1 -> " (kasvuun nähden edullinen)"; it > 2 -> " (kasvuun nähden kallis)"; else -> "" } + ". ") }
            f?.profitMargins?.let { append("Nettomarginaali ${pct(it)}.") }
        }.trim()
        if (growthText.isNotEmpty()) out += "Kasvu ja kannattavuus" to growthText

        val analystText = buildString {
            a.estimates.forEach { est ->
                append("${est.source}: ${est.recommendation ?: "ei suositusta"}")
                est.targetPrice?.let { tp -> append(", tavoitehinta ${fmt2(tp)}") ; f?.price?.let { p -> append(" (${pct(tp / p - 1)})") } }
                est.date?.let { append(", päivitetty $it") }
                est.convertedFrom?.let { append(" (luvut muunnettu ${it} → ${est.currency})") }
                append(". ")
            }
            if (f?.targetMeanPrice != null && (f.analystCount ?: 0) > 0) {
                append("Yahoo-konsensus: ${f.analystCount} analyytikon keskimääräinen tavoitehinta ${fmt2(f.targetMeanPrice)} ${f.currency ?: ""}".trimEnd())
                f.price?.let { p -> append(" (${pct(f.targetMeanPrice / p - 1)})") }
                f.recommendationMean?.let { m -> append(", suosituskeskiarvo ${fmt1(m)}/5 (${recText(m)})") }
                append(".")
            }
        }.trim()
        if (analystText.isNotEmpty()) out += "Analyytikot" to analystText

        val balance = buildList {
            val fin = f?.sector?.contains("Financial", ignoreCase = true) == true
            if (f != null && fin) {
                f.equityRatio?.let { add("omavaraisuus ${ReturnModel.fmt1(it * 100)} % (vipu ${fmt1(1 / it)}x)") }
                if (f.finKind == Fundamentals.FinKind.OTHER_FINANCIAL) f.leveragePct?.let { add("velka/oma pääoma ${it.toInt()} %") }
            }
            if (f != null && !fin) {
                if (f.totalDebt != null && f.ebitda != null && f.ebitda > 0) add("nettovelka/EBITDA ${fmt1((f.totalDebt - (f.totalCash ?: 0.0)) / f.ebitda)}x")
                f.debtToEquity?.let { add("velka/oma pääoma ${it.toInt()} %") }
                f.currentRatio?.let { add("current ratio ${fmt2(it)}") }
            }
            f?.payoutRatio?.let { add("osingonjakosuhde ${ReturnModel.pct0(it)}") }
            f?.freeCashflow?.let { add(if (it >= 0) "vapaa kassavirta positiivinen" else "vapaa kassavirta negatiivinen") }
        }
        if (balance.isNotEmpty()) out += "Tase ja kassavirta" to balance.joinToString(", ").replaceFirstChar { it.uppercase() } + "."

        // Ennusteiden suunta
        val k2 = KeyFigures.of(a)
        val trendText = buildString {
            val tr = EpsTrend.of(a)
            if (tr.level != EpsTrend.Level.UNKNOWN) append("EPS-ennusteen suunta: ${tr.level.label}. ")
            k2.epsRevision90d?.let { rv ->
                append("Ensi vuoden EPS-konsensus ${if (rv >= 0) "noussut" else "laskenut"} ${pct(rv)} 90 päivässä")
                if (k2.revisionsUp30 != null || k2.revisionsDown30 != null) append(" (30 pv: ${k2.revisionsUp30 ?: 0} nostoa, ${k2.revisionsDown30 ?: 0} laskua)")
                append(". ")
            }
            k2.analysts?.let { append("Analyytikoita: $it. ") }
        }.trim()
        if (trendText.isNotEmpty()) out += "Ennusteiden suunta" to trendText
        val rel = Reliability.of(a)
        out += "Luotettavuus: ${rel.level.label}" to rel.reasons.joinToString(" ")

        out += "Riskit" to if (a.risks.isEmpty()) "Tunnusluvuissa ei havaittu hälyttäviä merkkejä." else a.risks.joinToString(" ") { "• ${it.reason}" }

        out += "Yhteenveto" to summary(a)
        return out
    }

    private fun recText(m: Double) = when {
        m < 1.8 -> "vahva osta"
        m < 2.5 -> "osta"
        m < 3.5 -> "pidä"
        m < 4.2 -> "myy"
        else -> "vahva myy"
    }

    fun summary(a: Analysis): String {
        val t = a.expected.total ?: return "Tietoja ei ole riittävästi johtopäätökseen."
        val level = when {
            t >= 0.15 -> "Erittäin houkutteleva tuotto-odotus"
            t >= 0.10 -> "Hyvä tuotto-odotus"
            t >= 0.06 -> "Kohtuullinen tuotto-odotus, noin markkinoiden pitkän aikavälin keskiarvo"
            t >= 0.0 -> "Heikko tuotto-odotus"
            else -> "Negatiivinen tuotto-odotus"
        }
        val drivers = listOfNotNull(
            a.expected.dividendPart?.takeIf { it >= 0.05 }?.let { "korkea osinko" },
            a.expected.growthPart?.takeIf { it >= 0.08 }?.let { "vahva kasvuennuste" },
            a.expected.valuationPart?.takeIf { it >= 0.04 }?.let { "edullinen arvostus" },
            a.expected.valuationPart?.takeIf { it <= -0.04 }?.let { "kallis arvostus (painaa)" },
        )
        val risk = when {
            a.hasHighRisk -> " Huom: vakava riskivaroitus – selvitä syy ennen ostoa."
            a.risks.isNotEmpty() -> " Huomioi riskivaroitukset."
            else -> ""
        }
        return level + (if (drivers.isNotEmpty()) " (" + drivers.joinToString(", ") + ")." else ".") + risk +
            " Tämä on laskennallinen tulos analyytikkojen ennusteista, ei sijoitusneuvo."
    }
}
