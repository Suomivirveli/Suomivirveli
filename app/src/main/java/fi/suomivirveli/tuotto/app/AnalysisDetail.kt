// Copyright (c) 2026 Rauno Asp. All rights reserved.
package fi.suomivirveli.tuotto.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
                Text(a.expected.total?.let { ReturnModel.pct(it) + " / vuosi" } ?: "Tuotto-odotus n/a",
                    color = returnColor(a.expected.total), fontWeight = FontWeight.Bold, fontSize = 22.sp)
            }
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (a.risks.isNotEmpty()) RiskBanner(a)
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

@Composable
fun WorldScreenCard(s: ScreenState, onRun: () -> Unit, onCancel: () -> Unit, onOpen: (Analysis) -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp)) {
            Text("🌍 Maailman parhaat tuotto-odotukset", fontWeight = FontWeight.Bold)
            Text("Seuloo 26 maan pörssit (yli 2 mrd USD yhtiöt) ja analysoi kaikki esikarsinnan läpäisevät (~700) täydellä mallilla, analyytikoiden tavoitehinnat mukaan lukien. Mukaan vain yhtiöt, joilla EI ole yhtään riskivaroitusta ja joista on riittävät tiedot (≥3 analyytikkoa tai Inderes). Kestää n. 30 s.",
                fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(8.dp))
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
                    s.results.forEachIndexed { i, a ->
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 6.dp)
                                .then(Modifier),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("${i + 1}.", fontWeight = FontWeight.Bold, modifier = Modifier.width(24.dp))
                            Column(Modifier.weight(1f)) {
                                Text(a.holding.name, fontWeight = FontWeight.SemiBold)
                                Text("${a.holding.symbol} · ${a.holding.note ?: ""}" + (if (a.risks.isNotEmpty()) " · ⚠ ${a.risks.size}" else ""),
                                    fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text(a.expected.total?.let { ReturnModel.pct(it) } ?: "–", color = returnColor(a.expected.total), fontWeight = FontWeight.Bold)
                            Spacer(Modifier.width(6.dp))
                            OutlinedButton(onClick = { onOpen(a) }) { Text("Analyysi", fontSize = 12.sp) }
                        }
                    }
                    s.finishedAt?.let { if (s.results.isNotEmpty()) Text("Haettu $it · ${Disclaimer.SHORT}", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    Button(onClick = onRun) { Text(if (s.results.isEmpty()) "Etsi 4 parasta" else "Hae uudelleen") }
                }
            }
        }
    }
}
