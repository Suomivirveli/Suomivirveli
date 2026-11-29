package fi.suomivirveli.tuotto.app

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fi.suomivirveli.tuotto.CompanyCandidate
import fi.suomivirveli.tuotto.ReturnModel
import kotlinx.coroutines.delay

/** Lisää yhtiö pelkällä nimellä tai tunnuksella – muu täydentyy automaattisesti. */
@Composable
fun AddCompanyDialog(vm: MainViewModel, existingSymbols: Set<String>, onDismiss: () -> Unit, onManual: () -> Unit) {
    val s by vm.search.collectAsStateWithLifecycle()
    var query by remember { mutableStateOf("") }
    var avg by remember { mutableStateOf("") }

    // Haku käynnistyy automaattisesti, kun kirjoittaminen taukoaa
    LaunchedEffect(query) {
        delay(600)
        if (query.trim().length >= 2 && query != s.query) vm.searchCompanies(query)
    }

    AlertDialog(
        onDismissRequest = { vm.clearSearch(); onDismiss() },
        title = { Text("Lisää yhtiö") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    query, { query = it },
                    label = { Text("Yhtiön nimi tai tunnus") },
                    placeholder = { Text("esim. Neste, Wärtsilä, KNEBV") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { vm.searchCompanies(query) }),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    avg, { avg = it },
                    label = { Text("Keskihankintahinta (valinnainen)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                )
                when {
                    s.loading -> Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp)); Text("Haetaan…", fontSize = 13.sp)
                    }
                    s.error != null -> Text(s.error!!, color = Negative, fontSize = 13.sp)
                    s.searched && s.results.isEmpty() -> Text("Ei osumia. Kokeile toista kirjoitusasua tai tunnusta.", fontSize = 13.sp)
                }
                if (s.results.isNotEmpty()) {
                    Text("Napauta lisätäksesi:", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    LazyColumn(Modifier.heightIn(max = 320.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(s.results, key = { it.yahooSymbol }) { c ->
                            CandidateRow(c, owned = c.yahooSymbol.uppercase() in existingSymbols, adding = s.adding == c.yahooSymbol) {
                                if (s.adding == null) {
                                    vm.addCandidate(c, avg.trim().replace(',', '.').toDoubleOrNull(), onDismiss)
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { vm.clearSearch(); onManual() }) { Text("Lisää käsin") } },
        dismissButton = { TextButton(onClick = { vm.clearSearch(); onDismiss() }) { Text("Peruuta") } },
    )
}

@Composable
private fun CandidateRow(c: CompanyCandidate, owned: Boolean, adding: Boolean, onClick: () -> Unit) {
    Card(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(c.name, fontWeight = FontWeight.Bold)
                val px = c.price?.let { " · ${ReturnModel.fmt2(it)} ${c.currency ?: ""}" } ?: ""
                Text("${c.yahooSymbol}$px", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                val tags = buildList {
                    if (c.inderesSlug != null) add("Inderes ✓")
                    if (owned) add("jo salkussa")
                }
                if (tags.isNotEmpty()) Text(tags.joinToString(" · "), fontSize = 11.sp, color = Positive)
            }
            if (adding) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
        }
    }
}
