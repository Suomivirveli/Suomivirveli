package fi.suomivirveli.tuotto.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fi.suomivirveli.tuotto.Holding
import fi.suomivirveli.tuotto.OpInput
import java.time.LocalDate
import java.util.UUID

private fun parseNum(s: String): Double? = s.trim().replace(',', '.').replace("%", "").toDoubleOrNull()
private fun fmtNum(d: Double?): String = d?.let { if (it == Math.floor(it)) it.toLong().toString() else it.toString() }?.replace('.', ',') ?: ""
private fun fmtPct(d: Double?): String = d?.let { fmtNum(Math.round(it * 10000) / 100.0) } ?: ""

@Composable
fun HoldingDialog(initial: Holding?, onDismiss: () -> Unit, onSave: (Holding) -> Unit, onDelete: (() -> Unit)?) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var symbol by remember { mutableStateOf(initial?.symbol ?: "") }
    var avg by remember { mutableStateOf(fmtNum(initial?.avgPrice)) }
    var fairPe by remember { mutableStateOf(fmtNum(initial?.fairPe)) }
    var growth by remember { mutableStateOf(fmtPct(initial?.manualGrowth)) }
    var fpe by remember { mutableStateOf(fmtNum(initial?.manualForwardPe)) }
    var div by remember { mutableStateOf(fmtPct(initial?.manualDividendYield)) }
    var dataSym by remember { mutableStateOf(initial?.dataSymbol ?: "") }
    var slug by remember { mutableStateOf(initial?.inderesSlug ?: "") }
    val defaultOpYear = LocalDate.now().year + 1
    var opYear by remember { mutableStateOf((initial?.op?.year ?: defaultOpYear).toString()) }
    var opTarget by remember { mutableStateOf(fmtNum(initial?.op?.targetPrice)) }
    var opEps1 by remember { mutableStateOf(fmtNum(initial?.op?.eps1)) }
    var opEps2 by remember { mutableStateOf(fmtNum(initial?.op?.eps2)) }
    var opDps by remember { mutableStateOf(fmtNum(initial?.op?.dps1)) }
    var opRec by remember { mutableStateOf(initial?.op?.recommendation ?: "") }
    var opDate by remember { mutableStateOf(initial?.op?.date ?: "") }
    var confirmDelete by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Lisää yhtiö" else "Muokkaa: ${initial.name}") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("Nimi") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(symbol, { symbol = it }, label = { Text("Yahoo-tunnus, esim. NESTE.HE") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Text("Helsingin pörssi: tunnus + .HE (Nordea: NDA-FI.HE). Tukholma: .ST", fontSize = 11.sp)
                NumField("Keskihankintahinta (valinn.)", avg) { avg = it }
                OutlinedTextField(dataSym, { dataSym = it }, label = { Text("Ennusteiden Yahoo-tunnus (valinn., esim. SSAB-B.ST)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(slug, { slug = it }, label = { Text("Inderes-tunniste, esim. Tokmanni-Group") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Text("Osoitteesta inderes.fi/companies/<tunniste>. Tyhjä = johdetaan nimestä.", fontSize = 11.sp)

                Text("OP Analyysi (OP-verkkopalvelusta, valinnainen):", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                NumField("Tavoitehinta €", opTarget) { opTarget = it }
                NumField("Ennustevuosi (esim. $defaultOpYear)", opYear) { opYear = it }
                NumField("EPS ennustevuonna", opEps1) { opEps1 = it }
                NumField("EPS seuraavana vuonna", opEps2) { opEps2 = it }
                NumField("Osinko/osake ennustevuonna", opDps) { opDps = it }
                OutlinedTextField(opRec, { opRec = it }, label = { Text("Suositus (Osta/Lisää/Pidä/Vähennä/Myy)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(opDate, { opDate = it }, label = { Text("Analyysin päivä") }, singleLine = true, modifier = Modifier.fillMaxWidth())

                Text("Omat oletukset – jätä tyhjäksi käyttääksesi automaattisia:", fontSize = 12.sp)
                NumField("Normaali P/E (oletus asetuksista)", fairPe) { fairPe = it }
                NumField("Kasvuoletus % / v", growth) { growth = it }
                NumField("Forward P/E (jos haku ei toimi)", fpe) { fpe = it }
                NumField("Osinkotuotto %", div) { div = it }
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank() && symbol.isNotBlank(),
                onClick = {
                    onSave(
                        Holding(
                            id = initial?.id ?: UUID.randomUUID().toString(),
                            name = name.trim(),
                            symbol = symbol.trim().uppercase(),
                            avgPrice = parseNum(avg),
                            fairPe = parseNum(fairPe),
                            manualGrowth = parseNum(growth)?.div(100),
                            manualForwardPe = parseNum(fpe),
                            manualDividendYield = parseNum(div)?.div(100),
                            note = initial?.note,
                            inderesSlug = slug.trim().takeIf { it.isNotEmpty() },
                            dataSymbol = dataSym.trim().uppercase().takeIf { it.isNotEmpty() },
                            op = OpInput(
                                year = opYear.trim().toIntOrNull() ?: defaultOpYear,
                                targetPrice = parseNum(opTarget),
                                eps1 = parseNum(opEps1),
                                eps2 = parseNum(opEps2),
                                dps1 = parseNum(opDps),
                                recommendation = opRec.trim().takeIf { it.isNotEmpty() },
                                date = opDate.trim().takeIf { it.isNotEmpty() },
                            ).takeIf { it.targetPrice != null || it.eps1 != null || it.dps1 != null },
                        )
                    )
                },
            ) { Text("Tallenna") }
        },
        dismissButton = {
            if (onDelete != null) {
                TextButton(onClick = { if (confirmDelete) onDelete() else confirmDelete = true }) {
                    Text(if (confirmDelete) "Vahvista poisto" else "Poista")
                }
            }
            TextButton(onClick = onDismiss) { Text("Peruuta") }
        },
    )
}

@Composable
private fun NumField(label: String, value: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value, onChange, label = { Text(label) }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
fun SettingsDialog(fairPe: Double, onDismiss: () -> Unit, onSave: (Double) -> Unit, onReset: () -> Unit, onDisclaimer: () -> Unit = {}) {
    var pe by remember { mutableStateOf(fmtNum(fairPe)) }
    var confirmReset by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Asetukset") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                NumField("Normaali P/E kaikille yhtiöille", pe) { pe = it }
                Text("Pitkän aikavälin keskimääräinen P/E Euroopassa on noin 13–16.", fontSize = 12.sp)
                TextButton(onClick = onDisclaimer) { Text("Vastuuvapauslauseke") }
                Text("© 2026 Rauno Asp. Kaikki oikeudet pidätetään.", fontSize = 11.sp)
                TextButton(onClick = { if (confirmReset) onReset() else confirmReset = true }) {
                    Text(if (confirmReset) "Vahvista: palauta oletussalkku" else "Palauta oletussalkku")
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { parseNum(pe)?.takeIf { it > 0 }?.let(onSave) ?: onDismiss() }) { Text("Tallenna") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Peruuta") } },
    )
}
