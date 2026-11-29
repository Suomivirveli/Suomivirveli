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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fi.suomivirveli.tuotto.Holding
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
fun SettingsDialog(fairPe: Double, onDismiss: () -> Unit, onSave: (Double) -> Unit, onReset: () -> Unit) {
    var pe by remember { mutableStateOf(fmtNum(fairPe)) }
    var confirmReset by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Asetukset") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                NumField("Normaali P/E kaikille yhtiöille", pe) { pe = it }
                Text("Pitkän aikavälin keskimääräinen P/E Euroopassa on noin 13–16.", fontSize = 12.sp)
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
