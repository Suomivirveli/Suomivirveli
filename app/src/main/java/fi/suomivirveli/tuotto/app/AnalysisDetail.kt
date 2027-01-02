// Copyright (c) 2026 Rauno Asp. All rights reserved.
package fi.suomivirveli.tuotto.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.ui.text.input.KeyboardType
import fi.suomivirveli.tuotto.ScreenSettings
import fi.suomivirveli.tuotto.WorldScreener
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fi.suomivirveli.tuotto.Analysis
import fi.suomivirveli.tuotto.AnalysisWriter
import fi.suomivirveli.tuotto.ReturnModel

/** Kirjallinen analyysi yhtiöstä. [onEdit] omille osakkeille, [onAdd] seulonnan tuloksille. */
@Composable
fun AnalysisDetailDialog(a: Analysis, onDismiss: () -> Unit, onEdit: (() -> Unit)? = null, onAdd: (() -> Unit)? = null, adding: Boolean = false) {
    val uri = LocalUriHandler.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(a.holding.name, fontWeight = FontWeight.Bold)
                val f = a.fundamentals
                val px = (a.quotePrice ?: f?.price)?.let { " · ${ReturnModel.fmt2(it)} ${a.quoteCurrency ?: f?.currency ?: ""}" } ?: ""
                Text("${a.holding.symbol}$px", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                fi.suomivirveli.tuotto.Industry.of(a)?.let { Text("🏭 $it", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                a.dividendSchedule?.let { Text("💶 ${it.text()}", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                Text(a.expected.total?.let { ReturnModel.pct(it) + " / vuosi" } ?: "Tuotto-odotus n/a",
                    color = returnColor(a.expected.total), fontWeight = FontWeight.Bold, fontSize = 22.sp)
            }
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (a.risks.isNotEmpty()) RiskBanner(a)
                KeyFiguresRow(fi.suomivirveli.tuotto.KeyFigures.of(a))
                AnalysisWriter.write(a).forEach { (title, body) ->
                    if (title == "Riskit" && a.risks.isNotEmpty()) return@forEach
                    Column {
                        Text(title, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        Text(body, fontSize = 13.sp)
                    }
                }
                Text(Disclaimer.SHORT, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    a.estimates.firstOrNull { it.url != null }?.let { est ->
                        TextButton(onClick = { uri.openUri(est.url!!) }) { Text("Inderes") }
                    }
                    TextButton(onClick = { uri.openUri("https://finance.yahoo.com/quote/${a.holding.symbol}") }) { Text("Yahoo Finance") }
                }
            }
        },
        confirmButton = {
            when {
                onAdd != null -> Button(onClick = onAdd, enabled = !adding) {
                    if (adding) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp) else Text("Lisää salkkuun")
                }
                onEdit != null -> TextButton(onClick = onEdit) { Text("Muokkaa") }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Sulje") } },
    )
}

private data class SizePreset(val label: String, val min: Double, val max: Double?)

private val SIZE_PRESETS = listOf(
    SizePreset("Mikro 50–300 M$", 5e7, 3e8),
    SizePreset("Pieni 300 M–2 mrd$", 3e8, 2e9),
    SizePreset("Keski 2–10 mrd$", 2e9, 1e10),
    SizePreset("Suuri yli 10 mrd$", 1e10, null),
    SizePreset("Pienet+keski 50 M–10 mrd$", 5e7, 1e10),
    SizePreset("Yli 2 mrd$", 2e9, null),
    SizePreset("Kaikki yli 50 M$", 5e7, null),
)

private fun capText(v: Double): String = when {
    v >= 1e9 -> ReturnModel.fmt1(v / 1e9).removeSuffix(",0") + " mrd$"
    else -> (v / 1e6).toLong().toString() + " M$"
}

private fun fmtInt(n: Int) = String.format(java.util.Locale("fi", "FI"), "%,d", n).replace('\u00a0', ' ')

/** Lukukenttä rajalle: tyhjä = ei rajaa. Prosenttikentässä 4 = 4 % (tallennetaan 0.04). Pilkku käy desimaalina. */
@Composable
private fun LimitField(label: String, value: Double?, percent: Boolean, modifier: Modifier, onValue: (Double?) -> Unit) {
    fun show(v: Double?) = v?.let { x -> (if (percent) x * 100 else x).let { if (it == Math.rint(it)) it.toLong().toString() else ReturnModel.fmt1(it) } } ?: ""
    var text by remember(value) { mutableStateOf(show(value)) }
    OutlinedTextField(
        text, { t ->
            text = t
            if (t.isBlank()) onValue(null)
            else t.trim().replace(',', '.').toDoubleOrNull()?.let { onValue(if (percent) it / 100 else it) }
        },
        label = { Text(label, fontSize = 12.sp) }, singleLine = true, modifier = modifier,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ScreenSettingsPanel(st: ScreenSettings, onChange: (ScreenSettings) -> Unit) {
    var minText by remember(st.minCapUsd) { mutableStateOf((st.minCapUsd / 1e6).toLong().toString()) }
    var maxText by remember(st.maxCapUsd) { mutableStateOf(st.maxCapUsd?.let { (it / 1e6).toLong().toString() } ?: "") }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Markkina-arvo (USD)", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SIZE_PRESETS.forEach { p ->
                FilterChip(
                    selected = st.minCapUsd == p.min && st.maxCapUsd == p.max,
                    onClick = { onChange(st.copy(minCapUsd = p.min, maxCapUsd = p.max)) },
                    label = { Text(p.label, fontSize = 12.sp) },
                )
            }
        }
        Text("Tarkka markkina-arvoraja: Tunnuslukurajat alla.", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)

        Text("Analyytikkoseuranta", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(1, 2, 3, 5).forEach { n ->
                FilterChip(selected = st.minAnalysts == n, onClick = { onChange(st.copy(minAnalysts = n)) },
                    label = { Text("vähintään $n", fontSize = 12.sp) })
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Switch(checked = st.includeInderes, onCheckedChange = { onChange(st.copy(includeInderes = it)) })
            Spacer(Modifier.width(8.dp))
            Text("Myös Inderesin seuraamat pohjoismaiset (ilman Yahoo-analyytikoita)", fontSize = 12.sp)
        }

        Text("Osinkokuukausi", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(selected = !st.divByPayment, onClick = { onChange(st.copy(divByPayment = false)) },
                label = { Text("Irtoaminen", fontSize = 12.sp) })
            FilterChip(selected = st.divByPayment, onClick = { onChange(st.copy(divByPayment = true)) },
                label = { Text("Maksu", fontSize = 12.sp) })
        }
        if (st.divByPayment) Text("Maksupäivät Inderesin osinkokalenterista: tiedossa pohjoismaisille yhtiöille. " +
            "Muiden maiden yhtiöt eivät läpäise maksukuukausiehtoa.", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(selected = st.divMonths.isEmpty(), onClick = { onChange(st.copy(divMonths = emptySet())) },
                label = { Text("Mikä tahansa", fontSize = 12.sp) })
            fi.suomivirveli.tuotto.DividendSchedule.MONTHS.forEachIndexed { i, m ->
                val mo = i + 1
                FilterChip(selected = mo in st.divMonths,
                    onClick = { onChange(st.copy(divMonths = if (mo in st.divMonths) st.divMonths - mo else st.divMonths + mo)) },
                    label = { Text(m, fontSize = 12.sp) })
            }
        }
        Text("Osinkoja vuodessa", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(null to "Kaikki", 1 to "1×", 2 to "2×", 4 to "4×", 12 to "12× (kuukausittain)").forEach { (n, label) ->
                FilterChip(selected = st.divPerYear == n, onClick = { onChange(st.copy(divPerYear = n)) }, label = { Text(label, fontSize = 12.sp) })
            }
        }

        Text("Tunnuslukurajat (tyhjä = ei rajaa, normaali haku)", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LimitField("Osinko ≥ %", st.minDividendYield, percent = true, Modifier.weight(1f)) { onChange(st.copy(minDividendYield = it)) }
            LimitField("ROE ≥ %", st.minRoe, percent = true, Modifier.weight(1f)) { onChange(st.copy(minRoe = it)) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LimitField("P/E ≤", st.maxPe, percent = false, Modifier.weight(1f)) { onChange(st.copy(maxPe = it)) }
            LimitField("P/B ≤", st.maxPb, percent = false, Modifier.weight(1f)) { onChange(st.copy(maxPb = it)) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LimitField("Tuotto-odotus ≥ %", st.minExpected, percent = true, Modifier.weight(1f)) { onChange(st.copy(minExpected = it)) }
            LimitField("Velkaantumisaste ≤ %", st.maxNetGearing, percent = true, Modifier.weight(1f)) { onChange(st.copy(maxNetGearing = it)) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LimitField("EPS-kasvu ≥ %/v", st.minEpsGrowth, percent = true, Modifier.weight(1f)) { onChange(st.copy(minEpsGrowth = it)) }
            Spacer(Modifier.weight(1f))
        }
        Text("EPS-ennusteen suunta vähintään", fontSize = 12.sp)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(null to "Mikä tahansa", fi.suomivirveli.tuotto.EpsTrend.Level.NEUTRAL to "Neutraali →",
                fi.suomivirveli.tuotto.EpsTrend.Level.UP to "Nouseva ↑", fi.suomivirveli.tuotto.EpsTrend.Level.STRONG_UP to "Vahvasti nouseva ⇈").forEach { (lv, label) ->
                FilterChip(selected = st.minEpsTrend == lv, onClick = { onChange(st.copy(minEpsTrend = lv)) }, label = { Text(label, fontSize = 12.sp) })
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                minText, { t -> minText = t; if (t.isBlank()) onChange(st.copy(minCapUsd = ScreenSettings().minCapUsd))
                    else t.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it >= 0 }?.let { onChange(st.copy(minCapUsd = it * 1e6)) } },
                label = { Text("Markkina-arvo ≥ milj. $", fontSize = 12.sp) }, singleLine = true, modifier = Modifier.weight(1f),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            )
            OutlinedTextField(
                maxText, { t -> maxText = t; if (t.isBlank()) onChange(st.copy(maxCapUsd = null)) else t.trim().toDoubleOrNull()?.takeIf { it > 0 }?.let { onChange(st.copy(maxCapUsd = it * 1e6)) } },
                label = { Text("Markkina-arvo ≤ milj. $", fontSize = 12.sp) }, singleLine = true, modifier = Modifier.weight(1f),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            )
        }

        Text("Kaikki rajat ennusteista: osinko ja P/E = 12 kk ennuste; ROE ja P/B = ennustevuoden oma pääoma (Inderes, muuten " +
            "nykyinen oma pääoma + ennuste-EPS − ennusteosinko); EPS-kasvu = analyytikoiden kasvuennuste; EPS-suunta = ennusteiden " +
            "muutos 90 pv. Velkaantumisaste = nettovelka / oma pääoma: Inderesin ennuste, muille viimeisin tase (velan ennustetta ei ole). " +
            "Markkina-arvo Yhdysvaltain dollareina, tyhjä alaraja = normaali 2 000 milj. $, tyhjä yläraja = ei ylärajaa. " +
            "Jos yhtiöltä puuttuu rajattu luku, se ei tule listalle.",
            fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)

        Text("Ennusteiden luotettavuus", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(null to "Kaikki", fi.suomivirveli.tuotto.Reliability.Level.MEDIUM to "Vähintään kohtalainen",
                fi.suomivirveli.tuotto.Reliability.Level.HIGH to "Vain korkea").forEach { (lvl, label) ->
                FilterChip(selected = st.minReliability == lvl, onClick = { onChange(st.copy(minReliability = lvl)) }, label = { Text(label, fontSize = 12.sp) })
            }
        }

        Text("Järjestys (valitsee myös, mitkä yhtiöt näytetään)", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            fi.suomivirveli.tuotto.SortMode.entries.forEach { m ->
                FilterChip(selected = st.sortMode == m, onClick = { onChange(st.copy(sortMode = m)) }, label = { Text(m.label, fontSize = 12.sp) })
            }
        }

        Text("Näytettävien määrä", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(4, 10, 20).forEach { n ->
                FilterChip(selected = st.count == n, onClick = { onChange(st.copy(count = n)) }, label = { Text("$n parasta", fontSize = 12.sp) })
            }
        }

        Text("Maat (${st.regions.size}/${WorldScreener.REGIONS.size})", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            val all = WorldScreener.REGIONS.map { it.code }.toSet()
            val nordic = WorldScreener.REGIONS.filter { it.nordic }.map { it.code }.toSet()
            val europe = nordic + setOf("gb", "de", "fr", "nl", "ch", "it", "es", "be", "at", "ie", "pt")
            AssistChip(onClick = { onChange(st.copy(regions = all)) }, label = { Text("Kaikki", fontSize = 12.sp) })
            AssistChip(onClick = { onChange(st.copy(regions = nordic)) }, label = { Text("Pohjoismaat", fontSize = 12.sp) })
            AssistChip(onClick = { onChange(st.copy(regions = europe)) }, label = { Text("Eurooppa", fontSize = 12.sp) })
            AssistChip(onClick = { onChange(st.copy(regions = emptySet())) }, label = { Text("Tyhjennä", fontSize = 12.sp) })
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            WorldScreener.REGIONS.forEach { r ->
                FilterChip(
                    selected = r.code in st.regions,
                    onClick = { onChange(st.copy(regions = if (r.code in st.regions) st.regions - r.code else st.regions + r.code)) },
                    label = { Text(r.name, fontSize = 12.sp) },
                )
            }
        }
        Text("Laaja haku (pienet yhtiöt, monta maata) käy läpi tuhansia yhtiöitä ja voi kestää useita minuutteja. " +
            "Toistuvat haut ovat nopeampia välimuistin ansiosta.",
            fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun WorldScreenCard(
    s: ScreenState,
    onRun: () -> Unit,
    onCancel: () -> Unit,
    onOpen: (Analysis) -> Unit,
    onSettings: (ScreenSettings) -> Unit = {},
    /** Salkun tunnukset (isoilla kirjaimilla): löydöt näytetään aina, salkussa olevat merkitään. */
    owned: Set<String> = emptySet(),
) {
    var showSettings by remember { mutableStateOf(false) }
    val st = s.settings
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp)) {
            Text("🌍 Maailman parhaat tuotto-odotukset", fontWeight = FontWeight.Bold)
            Row(verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().clickable(enabled = !s.running) { onSettings(st.copy(bestMode = !st.bestMode, beatMe = false, cashMode = false, magic = false, pegy = false, buffett = false)) }) {
                androidx.compose.material3.Checkbox(checked = st.bestMode, onCheckedChange = { onSettings(st.copy(bestMode = it, beatMe = false, cashMode = false, magic = false, pegy = false, buffett = false)) }, enabled = !s.running)
                Text("⭐ Parhaat 5 tutkituilla tekijöillä (ohittaa kaikki muut asetukset)", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
            }
            Row(verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().clickable(enabled = !s.running) { onSettings(st.copy(beatMe = !st.beatMe, bestMode = false, cashMode = false, magic = false, pegy = false, buffett = false)) }) {
                androidx.compose.material3.Checkbox(checked = st.beatMe, onCheckedChange = { onSettings(st.copy(beatMe = it, bestMode = false, cashMode = false, magic = false, pegy = false, buffett = false)) }, enabled = !s.running)
                Text("🏆 Etsi parempia kuin minä (ohittaa muut asetukset)", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
            }
            Row(verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().clickable(enabled = !s.running) { onSettings(st.copy(cashMode = !st.cashMode, bestMode = false, beatMe = false, magic = false, pegy = false, buffett = false)) }) {
                androidx.compose.material3.Checkbox(checked = st.cashMode, onCheckedChange = { onSettings(st.copy(cashMode = it, bestMode = false, beatMe = false, magic = false, pegy = false, buffett = false)) }, enabled = !s.running)
                Text("💶 5 parasta kassavirtaa sijoitukselle (ohittaa muut asetukset)", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
            }
            // Kaavahaut: toinen tai molemmat (molemmat = yhtiön on oltava kummankin kärjessä)
            Row(verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().clickable(enabled = !s.running) { onSettings(st.copy(magic = !st.magic, bestMode = false, beatMe = false, cashMode = false)) }) {
                androidx.compose.material3.Checkbox(checked = st.magic, onCheckedChange = { onSettings(st.copy(magic = it, bestMode = false, beatMe = false, cashMode = false)) }, enabled = !s.running)
                Text("🧮 Greenblattin taikakaava", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
            }
            Row(verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().clickable(enabled = !s.running) { onSettings(st.copy(pegy = !st.pegy, bestMode = false, beatMe = false, cashMode = false)) }) {
                androidx.compose.material3.Checkbox(checked = st.pegy, onCheckedChange = { onSettings(st.copy(pegy = it, bestMode = false, beatMe = false, cashMode = false)) }, enabled = !s.running)
                Text("📐 Lynchin PEGY", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
            }
            Row(verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().clickable(enabled = !s.running) { onSettings(st.copy(buffett = !st.buffett, bestMode = false, beatMe = false, cashMode = false)) }) {
                androidx.compose.material3.Checkbox(checked = st.buffett, onCheckedChange = { onSettings(st.copy(buffett = it, bestMode = false, beatMe = false, cashMode = false)) }, enabled = !s.running)
                Text("🏛️ Buffett-henkinen laatu kohtuuhintaan", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
            }
            // Valinnaiset kriteerit: koskevat kaikkia hakuja
            Row(verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().clickable(enabled = !s.running) { onSettings(st.copy(noPolitical = !st.noPolitical)) }) {
                androidx.compose.material3.Checkbox(checked = st.noPolitical, onCheckedChange = { onSettings(st.copy(noPolitical = it)) }, enabled = !s.running)
                Text("Poliittiset riskit pois (vain MSCI:n kehittyneiden markkinoiden yhtiöt, ei Hongkongia eikä Israelia; kotimaan mukaan)", fontSize = 12.sp)
            }
            Row(verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().clickable(enabled = !s.running) { onSettings(st.copy(noAdr = !st.noAdr)) }) {
                androidx.compose.material3.Checkbox(checked = st.noAdr, onCheckedChange = { onSettings(st.copy(noAdr = it)) }, enabled = !s.running)
                Text("ADR-osakkeet pois (yhtiö näytetään kotipörssin listauksella)", fontSize = 12.sp)
            }
            if (st.cashMode || st.beatMe || st.bestMode || st.formulaMode) {
                val defCap = st.copy(modeMinCapUsd = null).effective().minCapUsd
                LimitField("Markkina-arvo ≥ milj. $ (tyhjä = ${(defCap / 1e6).toLong()})", st.modeMinCapUsd?.let { it / 1e6 }, percent = false,
                    Modifier.fillMaxWidth()) { onSettings(st.copy(modeMinCapUsd = it?.let { v -> v * 1e6 })) }
            }
            if (st.cashMode) {
                Text("Rajat (kaikki ennusteista, tyhjä = ei rajaa):", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LimitField("Jako-osuus ≤ %", st.cashMaxPayout, percent = true, Modifier.weight(1f)) { onSettings(st.copy(cashMaxPayout = it)) }
                    LimitField("Osinkotuotto ≤ %", st.cashMaxYield, percent = true, Modifier.weight(1f)) { onSettings(st.copy(cashMaxYield = it)) }
                    LimitField("Velkaant. ≤ %", st.cashMaxGearing, percent = true, Modifier.weight(1f)) { onSettings(st.copy(cashMaxGearing = it)) }
                }
                Row(verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().clickable(enabled = !s.running) { onSettings(st.copy(cashEpsNotFalling = !st.cashEpsNotFalling)) }) {
                    androidx.compose.material3.Checkbox(checked = st.cashEpsNotFalling, onCheckedChange = { onSettings(st.copy(cashEpsNotFalling = it)) }, enabled = !s.running)
                    Text("EPS-ennusteen suunta ei laskeva", fontSize = 12.sp)
                }
            }
            if (st.pegy) LimitField("PEGY: kasvu enintään % (tyhjä = ei rajaa)", st.pegyMaxGrowth, percent = true, Modifier.fillMaxWidth()) {
                onSettings(st.copy(pegyMaxGrowth = it)) }
            if (st.buffett) {
                Text("Buffett-rajat (ennusteista, tyhjä = ei rajaa):", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LimitField("ROE ≥ %", st.buffettMinRoe, percent = true, Modifier.weight(1f)) { onSettings(st.copy(buffettMinRoe = it)) }
                    LimitField("Velkaant. ≤ %", st.buffettMaxGearing, percent = true, Modifier.weight(1f)) { onSettings(st.copy(buffettMaxGearing = it)) }
                    LimitField("Hajonta ≤ %", st.buffettMaxDispersion, percent = true, Modifier.weight(1f)) { onSettings(st.copy(buffettMaxDispersion = it)) }
                }
            }
            if (st.formulaMode) {
                Text(listOfNotNull(
                    if (st.magic) "Taikakaava: sija tulostuoton EBIT/EV ja pääoman tuoton EBIT/(nettokäyttöpääoma + käyttöomaisuus) mukaan, " +
                        "sijojen summa, pienin paras. Rahoitusyhtiöt sekä sähkö- ja vesilaitokset eivät kuulu kaavaan. " +
                        "EBIT ennusteesta: ennustetulos × yhtiön EBIT/nettotulos-suhde viimeisimmästä tilinpäätöksestä; " +
                        "nettovelka ennusteesta tai viimeisimmästä taseesta; sijoitettu pääoma viimeisimmästä taseesta (tase-ennusteita ei ole)." else null,
                    if (st.pegy) "PEGY = P/E ÷ (EPS-kasvu % + osinkotuotto %), pienin paras, alle 1 Lynchin houkutteleva. " +
                        "P/E ja osinko 12 kk ennuste; kasvu Inderesin 3 vuoden EPS-ennusteista, muille analyytikoiden ensi vuoden kasvu, rajattuna ylärajaan " +
                        "(Lynch tarkoitti kestävää kasvua; pohjalta palautuva tulos voi muuten antaa satojen prosenttien kasvun)." else null,
                    if (st.buffett) "Buffett: Berkshiren yritysostokriteerit (hyvä oman pääoman tuotto vähällä velalla, tasainen tuloskyky, järkevä hinta) " +
                        "ja Buffett's Alpha -tutkimus (laatu + halpuus) ennusteista – Buffett itse ei käyttänyt ennusteita, joten tämä on tulkinta. " +
                        "ROE ennustevuoden omasta pääomasta; velkaantumisaste ennuste, varalla viimeisin tase (ei rahoitusyhtiöille); " +
                        "tuloskyvyn tasaisuus = analyytikoiden ensi vuoden EPS-ennusteiden hajonta (ylin − alin) / keskiarvo; tulosennuste ei saa laskea. " +
                        "Järjestys: ennuste-ROE:n ja tulostuoton (1 / ennuste-P/E) sijojen summa. Kilpailuetua ja johtoa ei voi laskea – ne jäävät sinun analyysiisi." else null,
                    if (listOf(st.magic, st.pegy, st.buffett).count { it } > 1) "Useampi kaava: yhtiön on läpäistävä jokainen valittu kaava, järjestys sijojen keskiarvon mukaan." else null,
                    "Haku: koko maailma, ≥ 3 analyytikkoa tai Inderes, ei ennusteisiin perustuvia riskivaroituksia, 10 parasta.",
                ).joinToString(" "), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else if (st.cashMode) {
                Text("Kassavirta sinulle = 12 kk ennustettu osinko. " +
                    "Haku: koko maailma, ≥ 3 analyytikkoa tai Inderes, ei ennusteisiin perustuvia riskivaroituksia. " +
                    "Jako-osuus = ennusteosinko / ennuste-EPS; velkaantumisaste = Inderesin ennuste, varalla viimeisin tase (ei rahoitusyhtiöille); " +
                    "osinkotuoton yläraja karsii kertaerät ja ansat. Toteutunutta tulosta, kassavirtaa tai kurssikehitystä ei käytetä.",
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else if (st.beatMe) {
                Text("Omat lukuni (\"sinä yhtiönä\"; tallentuvat vain tähän puhelimeen, tyhjä = ei vertailla)", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                val m = st.my
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LimitField("ROE %", m.roe, percent = true, Modifier.weight(1f)) { onSettings(st.copy(my = m.copy(roe = it))) }
                    LimitField("P/E", m.pe, percent = false, Modifier.weight(1f)) { onSettings(st.copy(my = m.copy(pe = it))) }
                    LimitField("P/B", m.pb, percent = false, Modifier.weight(1f)) { onSettings(st.copy(my = m.copy(pb = it))) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LimitField("Osinkotuotto %", m.dividendYield, percent = true, Modifier.weight(1f)) { onSettings(st.copy(my = m.copy(dividendYield = it))) }
                    LimitField("Nettovelkaant. %", m.netGearing, percent = true, Modifier.weight(1f)) { onSettings(st.copy(my = m.copy(netGearing = it))) }
                }
                Text("Haku: koko maailma, ≥ 2 analyytikkoa tai Inderes, ei ennusteisiin perustuvia riskivaroituksia. " +
                    "Yhtiön luvut ovat ennusteita (ROE ja P/B ennustevuoden omasta pääomasta, P/E ja osinko 12 kk ennuste). " +
                    "Ensin 🏆 yhtiöt, jotka ovat parempia JOKAISELLA luvullasi, tuotto-odotuksen mukaan; jos niitä on alle 10, " +
                    "lista täydennetään lähimmillä (eniten lukujasi voittavat), ja kortissa näkyy, missä ne jäävät jälkeen.",
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else if (st.bestMode) {
                Text("Koko maailma, ≥ 3 analyytikkoa tai Inderes, " +
                    "vähintään kohtalainen luotettavuus, ei ennusteisiin perustuvia riskivaroituksia. Järjestys viiden tutkitun tuottotekijän keskisijalla, kaikki ennusteista: " +
                    "arvo (ennusteen tulostuotto E/P – Greenblattin Magic Formula), laatu (ennuste-ROE – Magic Formula, Quality Minus Junk), " +
                    "ennustemuutokset (EPS-ennusteen muutos 90 pv), tase (matala nettovelkaantumisaste) ja tuotto-odotus. " +
                    "Omat hakuasetuksesi säilyvät ja palaavat käyttöön, kun poistat rastin.",
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
            val size = capText(st.minCapUsd) + (st.maxCapUsd?.let { " – " + capText(it) } ?: "+")
            Text("Haku: $size · ${st.regions.size} maata · ≥${st.minAnalysts} analyytikkoa" +
                (if (st.includeInderes) " tai Inderes" else "") + " · ${st.count} parasta" +
                (if (st.sortMode != fi.suomivirveli.tuotto.SortMode.EXPECTED) " (${st.sortMode.label.lowercase()})" else "") +
                (if (st.divPerYear != null) " · osinko ${st.divPerYear}×/v" else "") +
                limitsText(st) +
                (if (st.divMonths.isNotEmpty()) (if (st.divByPayment) " · maksu " else " · irtoaminen ") + st.divMonths.sorted().joinToString(", ") { fi.suomivirveli.tuotto.DividendSchedule.MONTHS[it - 1] } else "") + ". " +
                "Kaikki rajat täyttävät seurannassa olevat analysoidaan täydellä mallilla; listalle vain yhtiöt ilman riskivaroituksia.",
                fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            TextButton(onClick = { showSettings = !showSettings }, enabled = !s.running) {
                Text(if (showSettings) "Hakuasetukset ▴" else "Hakuasetukset ▾")
            }
            if (showSettings && !s.running) {
                ScreenSettingsPanel(st, onSettings)
                Spacer(Modifier.height(8.dp))
            }
            }
            when {
                s.running -> {
                    Text("${s.step} (${s.done}/${s.total})", fontSize = 13.sp)
                    Spacer(Modifier.height(4.dp))
                    LinearProgressIndicator(
                        progress = { if (s.total > 0) s.done.toFloat() / s.total else 0f },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    TextButton(onClick = onCancel) { Text("Keskeytä") }
                }
                else -> {
                    s.error?.let { Text(it, color = Negative, fontSize = 13.sp) }
                    val rankedList = s.result?.ranked?.takeIf { it.isNotEmpty() } ?: s.results.mapIndexed { i, a -> fi.suomivirveli.tuotto.Ranked(i + 1, a) }
                    rankedList.forEachIndexed { idx, r ->
                        if (r.group != null && r.group != rankedList.getOrNull(idx - 1)?.group)
                            Text(r.group!!, fontWeight = FontWeight.Bold, fontSize = 14.sp, modifier = Modifier.padding(top = 10.dp),
                                color = MaterialTheme.colorScheme.primary)
                        val i = r.rank - 1
                        val a = r.analysis
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("${i + 1}.", fontWeight = FontWeight.Bold, modifier = Modifier.width(28.dp))
                            Column(Modifier.weight(1f)) {
                                Text(a.holding.name, fontWeight = FontWeight.SemiBold)
                                if (a.holding.symbol.uppercase() in owned || a.holding.dataSymbol?.uppercase() in owned)
                                    Text("📁 Salkussa", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                                val n = a.fundamentals?.analystCount
                                Text("${a.holding.symbol} · ${a.holding.note ?: ""}" +
                                    (if (a.estimates.isNotEmpty()) " · Inderes" else n?.let { " · $it anal." } ?: ""),
                                    fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                fi.suomivirveli.tuotto.Industry.of(a)?.let { Text("🏭 $it", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                                a.dividendSchedule?.let { Text("💶 ${it.text()}", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                                val k = fi.suomivirveli.tuotto.KeyFigures.of(a)
                                Text(listOfNotNull(
                                    k.dividendYield?.let { "osinko ${ReturnModel.fmt1(it * 100)} %" + (k.dps?.let { d -> " / ${ReturnModel.fmt2(d)}" } ?: "") },
                                    k.eps?.let { "EPS ${ReturnModel.fmt2(it)}" },
                                    k.priceToBook?.let { "P/B ${ReturnModel.fmt2(it)}" },
                                    k.roe?.let { "ROE ${ReturnModel.pct0(it)}" },
                                    k.netGearing?.let { "velkaant. ${ReturnModel.pct0(it)}" },
                                    k.forwardPe?.let { "P/E ${ReturnModel.fmt1(it)}" },
                                    k.peg?.let { "PEG ${ReturnModel.fmt2(it)}" },
                                    k.ebitMargin?.let { "EBIT ${ReturnModel.fmt1(it * 100)} %" },
                                ).joinToString(" · "), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                val rel = fi.suomivirveli.tuotto.Reliability.of(a)
                                val tr = fi.suomivirveli.tuotto.EpsTrend.of(a)
                                Text(listOfNotNull("Luotettavuus: ${rel.level.label}",
                                    tr.level.takeIf { it != fi.suomivirveli.tuotto.EpsTrend.Level.UNKNOWN }?.let { "EPS-ennuste: ${it.label}" }).joinToString(" · "),
                                    fontSize = 11.sp, color = reliabilityColor(rel.level))
                            }
                            Text(a.expected.total?.let { ReturnModel.pct(it) } ?: "–", color = returnColor(a.expected.total), fontWeight = FontWeight.Bold)
                            Spacer(Modifier.width(6.dp))
                            OutlinedButton(onClick = { onOpen(a) }) { Text("Analyysi", fontSize = 12.sp) }
                        }
                        // Perustelu koko kortin levyisenä rivin alle (kapeassa palstassa luvut katkesivat)
                        fi.suomivirveli.tuotto.Ranking.note(r, st.effective().sortMode)?.let {
                            Text(if (it.startsWith("🏆")) it else "▲ $it", fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary, modifier = Modifier.fillMaxWidth().padding(start = 28.dp, bottom = 4.dp))
                        }
                    }
                    s.result?.let { r ->
                        r.beatAll?.let { n -> Text((if (n > 0) "🏆 $n yhtiötä on parempia kuin sinä kaikilla luvuillasi."
                            else "Yksikään yhtiö ei ole parempi kuin sinä kaikilla luvuillasi.") +
                            " 🥈 ${r.beatNear ?: 0} yhtiötä jää jälkeen vain yhdessä luvussa (kaikki näytetään)." +
                            " Kortissa näkyy, millä luvuilla yhtiö voittaa ja millä ei.",
                            fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }
                        if (rankedList.isEmpty()) Text(
                            when {
                                r.eligible == 0 -> "Ei löytynyt yhtään yhtiötä: analysoiduista ${fmtInt(r.analyzed)} yhtiöstä yksikään ei täyttänyt " +
                                    "kaikkia ehtoja (ei riskivaroituksia, luotettavuus, tunnuslukurajat). Väljennä rajoja tai lisää maita."
                                r.dividendStopped -> "${fmtInt(r.eligible)} yhtiötä täytti muut ehdot, mutta osinkoaikataulun tarkistus jäi kesken " +
                                    "Yahoon pyyntörajoituksen takia. Yritä muutaman minuutin päästä uudelleen."
                                r.dividendChecked != null -> "${fmtInt(r.eligible)} yhtiötä täytti muut ehdot, mutta yhdenkään osinkoaikataulu " +
                                    "ei osunut valittuihin kuukausiin / osinkomäärään."
                                else -> "Ei näytettäviä yhtiöitä."
                            }, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = WarnColor)
                        else if (r.dividendStopped) Text("⚠ Osinkoaikataulun tarkistus jäi kesken (Yahoon pyyntörajoitus): listalla voi olla vähemmän kuin ${st.effective().count}.",
                            fontSize = 12.sp, color = WarnColor)
                        Text("Seulottu ${fmtInt(r.scanned)} yhtiötä · seurannassa ${fmtInt(r.covered)} · analysoitu ${fmtInt(r.analyzed)}/${fmtInt(r.toAnalyze)} · ehdot täyttää ${fmtInt(r.eligible)}",
                            fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (r.rateLimited) Text("⚠ Yahoo rajoitti hakuja: analysoitu ${fmtInt(r.analyzed)}/${fmtInt(r.toAnalyze)}, tulos voi olla puutteellinen. Yritä muutaman minuutin päästä uudelleen – jo analysoidut tulevat välimuistista.",
                            fontSize = 12.sp, color = WarnColor)
                        if (r.failedRegions.isNotEmpty()) Text("Seulonta epäonnistui: ${r.failedRegions.joinToString()}", fontSize = 12.sp, color = WarnColor)
                    }
                    s.finishedAt?.let { if (s.results.isNotEmpty()) Text("Haettu $it · ${Disclaimer.SHORT}", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    Button(onClick = onRun, enabled = st.regions.isNotEmpty()) {
                        Text(if (s.results.isEmpty()) (if (listOf(st.magic, st.pegy, st.buffett).count { it } > 1) "Etsi valituilla kaavoilla" else if (st.magic) "Etsi taikakaavalla" else if (st.pegy) "Etsi PEGY-kaavalla" else if (st.buffett) "Etsi Buffett-kaavalla" else if (st.cashMode) "Etsi 5 parasta kassavirtaa" else if (st.beatMe) "Etsi parempia kuin minä" else if (st.bestMode) "Etsi parhaat 5" else "Etsi ${st.count} parasta") else "Hae uudelleen")
                    }
                }
            }
        }
    }
}

/** Asetettujen tunnuslukurajojen lyhyt kuvaus hakuriville. */
private fun limitsText(st: ScreenSettings): String = listOfNotNull(
    st.minDividendYield?.let { "osinko ≥ " + ReturnModel.fmt1(it * 100) + " %" },
    st.minRoe?.let { "ROE ≥ " + ReturnModel.fmt1(it * 100) + " %" },
    st.maxPe?.let { "P/E ≤ " + ReturnModel.fmt1(it) },
    st.maxPb?.let { "P/B ≤ " + ReturnModel.fmt2(it) },
    st.minExpected?.let { "tuotto-odotus ≥ " + ReturnModel.fmt1(it * 100) + " %" },
    st.maxNetGearing?.let { "velkaantumisaste ≤ " + ReturnModel.fmt1(it * 100).removeSuffix(",0") + " %" },
    st.minEpsGrowth?.let { "EPS-kasvu ≥ " + ReturnModel.fmt1(it * 100).removeSuffix(",0") + " %/v" },
    st.minEpsTrend?.let { "EPS-suunta ≥ " + it.label.lowercase() },
).joinToString("") { " · $it" }

/** Indeksien vertailu: Buffett-indikaattori ja tuotto-odotus samalla ennustemallilla kuin osakkeilla. */
@Composable
fun IndexCompareCard(s: IndexState, portfolio: List<Analysis>, onRun: () -> Unit, onCancel: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp)) {
            Text("📊 Indeksien vertailu", fontWeight = FontWeight.Bold)
            Text("Buffett-indikaattori = maan osakemarkkinan markkina-arvo / BKT. BKT on IMF:n ennuste kuluvalle vuodelle; " +
                "markkina-arvo = maan pörsseissä pääpörssinään listatut yhtiöt ≥ 50 milj. $ (rinnakkaislistaukset, kuten Apple Frankfurtissa, eivät kuulu maalle). " +
                "Buffettin mukaan yli 100 % on kallis ja yli 140 % leikkiä tulella; pienissä maissa kansainväliset suuryhtiöt nostavat lukua (Sveitsi, Alankomaat, Tanska). " +
                "Tuotto-odotus: indeksin suurimmat kotimaiset yhtiöt samalla ennustemallilla kuin osakkeesi, markkina-arvolla painotettuna " +
                "(Yahoo ei anna indekseille ennusteita). Jäsenyys on likiarvo: suurimmat yhtiöt, ei virallinen lista.",
                fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            when {
                s.running -> {
                    Text("${s.step} (${s.done}/${s.total})", fontSize = 13.sp)
                    LinearProgressIndicator(progress = { if (s.total > 0) s.done.toFloat() / s.total else 0f }, modifier = Modifier.fillMaxWidth())
                    TextButton(onClick = onCancel) { Text("Keskeytä") }
                }
                else -> {
                    s.error?.let { Text(it, color = Negative, fontSize = 13.sp) }
                    s.result?.let { r ->
                        val own = fi.suomivirveli.tuotto.IndexComparison.portfolio(portfolio)
                        (r.rows + r.world + listOfNotNull(own)).forEach { x ->
                            Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(x.name, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                                    Text(x.expected?.let { ReturnModel.pct(it) } ?: "–", color = returnColor(x.expected), fontWeight = FontWeight.Bold)
                                }
                                x.buffett?.let { b ->
                                    Text("Buffett-indikaattori ${ReturnModel.pct0(b.ratio)} · markkina-arvo ${fmtInt((b.marketCapUsd / 1e9).toLong().toInt())} mrd $ / " +
                                        "BKT ${b.gdpYear} (IMF-ennuste) ${fmtInt((b.gdpUsd / 1e9).toLong().toInt())} mrd $",
                                        fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                                        color = if (b.ratio > 1.4) Negative else if (b.ratio > 1.0) WarnColor else MaterialTheme.colorScheme.onSurface)
                                }
                                Text(listOfNotNull(
                                    x.dividend?.let { "osinko ${ReturnModel.fmt1(it * 100)} %" },
                                    x.growth?.let { "kasvu ${ReturnModel.fmt1(it * 100)} %" },
                                    x.valuation?.let { "arvostus ${ReturnModel.fmt1(it * 100)} %" },
                                    x.pe?.let { "P/E ${ReturnModel.fmt1(it)}" },
                                    "${x.withExpected}/${x.companies} yhtiötä (${x.note})",
                                ).joinToString(" · "), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                if (x.top.isNotEmpty() && x !== own) Text("Painavimmat: " + x.top.joinToString { "${it.first} ${ReturnModel.pct0(it.second)}" },
                                    fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        if (r.rateLimited) Text("⚠ Yahoo rajoitti hakuja: osa yhtiöistä jäi analysoimatta. Yritä muutaman minuutin päästä uudelleen – jo analysoidut tulevat välimuistista.",
                            fontSize = 12.sp, color = WarnColor)
                        if (r.failed.isNotEmpty()) Text("Ei saatu: ${r.failed.joinToString()}", fontSize = 12.sp, color = WarnColor)
                    }
                    s.finishedAt?.let { Text("Haettu $it · ${Disclaimer.SHORT}", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    Button(onClick = onRun) { Text(if (s.result == null) "Vertaa indeksejä" else "Hae uudelleen") }
                }
            }
        }
    }
}
