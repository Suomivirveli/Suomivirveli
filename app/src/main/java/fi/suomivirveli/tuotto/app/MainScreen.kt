package fi.suomivirveli.tuotto.app

import android.Manifest
import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fi.suomivirveli.tuotto.Analysis
import fi.suomivirveli.tuotto.AnalystEstimate
import fi.suomivirveli.tuotto.KeyFigures
import fi.suomivirveli.tuotto.Ranking
import fi.suomivirveli.tuotto.SortMode
import fi.suomivirveli.tuotto.Holding
import fi.suomivirveli.tuotto.ReturnModel
import fi.suomivirveli.tuotto.Severity
import fi.suomivirveli.tuotto.VixInfo
import fi.suomivirveli.tuotto.VixZone

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(vm: MainViewModel) {
    val state by vm.state.collectAsStateWithLifecycle()
    val screen by vm.screen.collectAsStateWithLifecycle()
    val indices by vm.indices.collectAsStateWithLifecycle()
    val search by vm.search.collectAsStateWithLifecycle()
    var detail by remember { mutableStateOf<Analysis?>(null) }
    var detailFromScreen by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Holding?>(null) }
    var adding by remember { mutableStateOf(false) }
    var addingManual by remember { mutableStateOf(false) }
    var settings by remember { mutableStateOf(false) }
    var showDisclaimer by remember { mutableStateOf(false) }
    val context = androidx.compose.ui.platform.LocalContext.current
    var alertScreaming by remember { mutableStateOf(VixAlerts.screamingEnabled(context)) }
    var alertBuy by remember { mutableStateOf(VixAlerts.buyEnabled(context)) }
    var bgAllowed by remember { mutableStateOf(VixAlerts.backgroundAllowed(context)) }
    // Sovelluksen hakema VIX ohjaa myös taustatarkistuksen tiheyttä
    androidx.compose.runtime.LaunchedEffect(state.vix?.current, alertScreaming, alertBuy) {
        state.vix?.current?.let { v -> VixAlerts.rememberVix(context, v); VixAlerts.scheduleNext(context, v) }
    }
    // Tila päivitetään, kun käyttäjä palaa asetuksista sovellukseen
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
        bgAllowed = VixAlerts.backgroundAllowed(context)
        onPauseOrDispose { }
    }
    fun askBackgroundOnce() {
        if (VixAlerts.shouldAutoAskBackground(context)) {
            VixAlerts.markBackgroundAsked(context)
            VixAlerts.requestBackground(context)
        }
    }
    val permLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { askBackgroundOnce() }
    // Lauseke hyväksytty -> ilmoituslupa (Android 13+) ja sen jälkeen taustatoiminnan lupa, jos hälytykset ovat päällä
    androidx.compose.runtime.LaunchedEffect(state.disclaimerAccepted) {
        if (state.disclaimerAccepted && (alertScreaming || alertBuy)) {
            if (!VixAlerts.canNotify(context) && Build.VERSION.SDK_INT >= 33) permLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            else askBackgroundOnce()
        }
    }

    // Yhtiöt, joita ei vielä ole analysoitu (esim. juuri lisätyt), näytetään listan lopussa.
    val analyzedIds = state.analyses.map { it.holding.id }.toSet()
    val pending = state.holdings.filterNot { it.id in analyzedIds }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Tuotto-odotukset", fontWeight = FontWeight.Bold)
                        state.updatedAt?.let { Text("Päivitetty $it", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                },
                actions = {
                    IconButton(onClick = { settings = true }) { Icon(Icons.Filled.Settings, "Asetukset") }
                    IconButton(onClick = { vm.refresh() }) { Icon(Icons.Filled.Refresh, "Päivitä") }
                },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { adding = true },
                icon = { Icon(Icons.Filled.Add, null) },
                text = { Text("Lisää yhtiö") },
            )
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            if (state.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            LazyColumn(
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                state.vix?.let { v -> item { VixBuyBanner(v) } }
                item {
                    VixCard(state.vix, state.vixError, alertScreaming, alertBuy,
                        onAlerts = { sc, b ->
                            alertScreaming = sc; alertBuy = b
                            VixAlerts.setEnabled(context, sc, b)
                            if ((sc || b) && !VixAlerts.canNotify(context) && Build.VERSION.SDK_INT >= 33) {
                                permLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }
                        },
                        backgroundAllowed = bgAllowed,
                        onAllowBackground = { VixAlerts.requestBackground(context) },
                        onTest = {
                            if (!VixAlerts.canNotify(context) && Build.VERSION.SDK_INT >= 33) {
                                permLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                val ok = VixAlerts.notify(context, fi.suomivirveli.tuotto.VixAlert.Level.SCREAMING, state.vix?.current ?: 55.0, test = true)
                                if (!ok) android.widget.Toast.makeText(context, "Ilmoituslupa puuttuu: salli ilmoitukset sovelluksen asetuksista.", android.widget.Toast.LENGTH_LONG).show()
                            }
                        })
                }
                state.helsinkiVol?.let { hv -> item { HelsinkiVolCard(hv) } }
                item {
                    WorldScreenCard(screen, owned = state.holdings.flatMap { listOfNotNull(it.symbol.uppercase(), it.dataSymbol?.uppercase()) }.toSet(),
                        onRun = { vm.runScreener() }, onCancel = { vm.cancelScreener() },
                        onOpen = { detail = it; detailFromScreen = true }, onSettings = { vm.updateScreenSettings(it) })
                }
                item { IndexCompareCard(indices, state.analyses, onRun = { vm.runIndices() }, onCancel = { vm.cancelIndices() }) }
                if (state.holdings.isEmpty()) {
                    item {
                        Card(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Salkkusi on tyhjä", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                                Text("Lisää omat yhtiösi kirjoittamalla nimi tai tunnus (esim. Nordea, Kone, AAPL). " +
                                    "Voit myös aloittaa esimerkkiyhtiöillä ja poistaa tai muokata niitä myöhemmin.", fontSize = 13.sp)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    androidx.compose.material3.Button(onClick = { adding = true }) { Text("Lisää yhtiö") }
                                    androidx.compose.material3.OutlinedButton(onClick = { vm.addExamples() }) { Text("Lisää esimerkkiyhtiöt") }
                                }
                            }
                        }
                    }
                }
                val warnedCount = state.analyses.count { it.risks.isNotEmpty() }
                item {
                    Row(
                        Modifier.fillMaxWidth().padding(top = 6.dp, start = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            if (state.sortMode == SortMode.EXPECTED) "Yhtiöt – paras tuotto-odotus ensin" else "Yhtiöt – ${state.sortMode.label.lowercase()}",
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f),
                        )
                        if (warnedCount > 0) {
                            FilterChip(
                                selected = !state.showWarned,
                                onClick = { vm.setShowWarned(!state.showWarned) },
                                label = {
                                    Text(if (state.showWarned) "Piilota ⚠ ($warnedCount)" else "Näytä ⚠ ($warnedCount)", fontSize = 12.sp)
                                },
                                leadingIcon = { Icon(Icons.Filled.Warning, null, modifier = Modifier.size(16.dp)) },
                            )
                        }
                    }
                }
                if (!state.showWarned && warnedCount > 0) {
                    item {
                        Text(
                            "$warnedCount riskivaroituksellista yhtiötä piilotettu. Sijat ovat koko salkun järjestyksestä.",
                            fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 4.dp),
                        )
                    }
                }
                state.loadError?.let { err ->
                    item {
                        Card(Modifier.fillMaxWidth()) {
                            Text("⚠️ $err. Näytetään edelliset tiedot. Yritä uudelleen päivitä-napista.",
                                Modifier.padding(16.dp), color = MaterialTheme.colorScheme.error, fontSize = 13.sp)
                        }
                    }
                }
                item { SortChips(state.sortMode) { vm.setSortMode(it) } }
                // Sija lasketaan koko listasta valitulla järjestyksellä, jotta se ei muutu piilotettaessa
                val ranked = Ranking.sort(state.analyses, state.sortMode)
                    .filter { state.showWarned || it.analysis.risks.isEmpty() }
                items(ranked, key = { it.analysis.holding.id }) { r ->
                    AnalysisCard(rank = r.rank, a = r.analysis, note = Ranking.note(r, state.sortMode), stale = state.staleNotes[r.analysis.holding.id],
                        onClick = { detail = r.analysis; detailFromScreen = false })
                }
                items(pending, key = { "p-" + it.id }) { h ->
                    Card(Modifier.fillMaxWidth().clickable { editing = h }) {
                        Text("${h.name} (${h.symbol}) – " + (if (state.loading) "haetaan ennusteita…" else "odottaa päivitystä…"), Modifier.padding(16.dp))
                    }
                }
                item { MethodNote(state.defaultFairPe) }
            }
        }
    }

    detail?.let { a ->
        if (detailFromScreen) {
            AnalysisDetailDialog(a, onDismiss = { detail = null },
                onAdd = { vm.addAnalysis(a) { detail = null } }, adding = search.adding == a.holding.symbol)
        } else {
            AnalysisDetailDialog(a, onDismiss = { detail = null }, onEdit = { detail = null; editing = a.holding })
        }
    }
    if (adding) {
        AddCompanyDialog(
            vm,
            existingSymbols = state.holdings.map { it.symbol.uppercase() }.toSet(),
            onDismiss = { adding = false },
            onManual = { adding = false; addingManual = true },
        )
    }
    if (addingManual) {
        HoldingDialog(null, onDismiss = { addingManual = false }, onSave = { vm.saveHolding(it); addingManual = false }, onDelete = null)
    }
    editing?.let { h ->
        HoldingDialog(h, onDismiss = { editing = null }, onSave = { vm.saveHolding(it); editing = null },
            onDelete = { vm.deleteHolding(h.id); editing = null })
    }
    if (settings) {
        SettingsDialog(state.defaultFairPe, onDismiss = { settings = false },
            onSave = { vm.setDefaultFairPe(it); settings = false },
            onExamples = { vm.addExamples(); settings = false },
            onDisclaimer = { settings = false; showDisclaimer = true })
    }
    if (showDisclaimer) DisclaimerDialog(onAccept = null, onDismiss = { showDisclaimer = false })
    // Ensimmäinen käynnistys: vastuuvapauslauseke on hyväksyttävä
    if (!state.disclaimerAccepted) DisclaimerDialog(onAccept = { vm.acceptDisclaimer() })
}

fun returnColor(v: Double?): Color = when {
    v == null -> Color.Gray
    v >= 0.10 -> Positive
    v >= 0.06 -> Color(0xFF8BC34A)
    v >= 0.0 -> WarnColor
    else -> Negative
}

@Composable
fun AnalysisCard(rank: Int, a: Analysis, onClick: () -> Unit, note: String? = null, stale: String? = null) {
    val e = a.expected
    val f = a.fundamentals
    Card(
        Modifier.fillMaxWidth().clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(30.dp).background(MaterialTheme.colorScheme.surfaceVariant, CircleShape),
                    contentAlignment = Alignment.Center,
                ) { Text("$rank", fontWeight = FontWeight.Bold) }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(a.holding.name, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    val px = a.quotePrice?.let { "${ReturnModel.fmt2(it)} ${a.quoteCurrency ?: ""}" }
                        ?: f?.price?.let { "${ReturnModel.fmt2(it)} ${f?.currency ?: ""}" } ?: "–"
                    Text("${a.holding.symbol} · $px", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    fi.suomivirveli.tuotto.Industry.of(a)?.let { Text("🏭 $it", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    a.dividendSchedule?.let { Text("💶 ${it.text()}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    if (note != null) Text("▲ $note", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                    when {
                        stale != null -> Text("🕘 $stale", fontSize = 12.sp, color = MaterialTheme.colorScheme.tertiary)
                        f?.fetchProblem != null -> Text("⚠️ Tunnusluvut ja ennusteet puuttuvat: ${f.fetchProblem}. Päivitä hetken päästä uudelleen.",
                            fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.error)
                    }
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        e.total?.let { ReturnModel.pct(it) } ?: "n/a",
                        color = returnColor(e.total), fontWeight = FontWeight.Bold, fontSize = 24.sp,
                    )
                    Text("odotus / vuosi", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            if (a.risks.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                RiskBanner(a)
            }

            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Metric("Osinko", e.dividendPart)
                Metric("Kasvu", e.growthPart)
                Metric("Arvostus", e.valuationPart)
                Metric("Analyytikot", e.analystReturn)
            }
            Spacer(Modifier.height(8.dp))
            KeyFiguresRow(KeyFigures.of(a))
            Spacer(Modifier.height(8.dp))
            val kf = KeyFigures.of(a)
            val rel = fi.suomivirveli.tuotto.Reliability.of(a)
            val tr = fi.suomivirveli.tuotto.EpsTrend.of(a)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(listOfNotNull("Ennusteet: ${e.source}", kf.analysts?.let { "$it anal." }).joinToString(" · "),
                    fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Text("Luotettavuus: ${rel.level.label}", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = reliabilityColor(rel.level),
                    modifier = Modifier.background(reliabilityColor(rel.level).copy(alpha = 0.15f), RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 2.dp))
            }
            if (tr.level != fi.suomivirveli.tuotto.EpsTrend.Level.UNKNOWN) {
                Text(
                    "${tr.basis} ${tr.change?.let { ReturnModel.pct(it) } ?: ""} · ${tr.level.label} ${tr.level.arrow}",
                    fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = trendColor(tr.level),
                )
            }
            a.estimates.forEach { est -> EstimateRow(est) }
            Spacer(Modifier.height(6.dp))
            HorizontalDivider()
            Spacer(Modifier.height(6.dp))
            val line = buildList {
                f?.trailingPe?.let { add("P/E ${ReturnModel.fmt1(it)}") }
                f?.evToEbitda?.let { add("EV/EBITDA ${ReturnModel.fmt1(it)}") }
                if (a.estimates.isEmpty()) f?.targetMeanPrice?.let { add("Konsensustavoite ${ReturnModel.fmt2(it)} (${f?.analystCount ?: 0} anal.)") }
                a.ownReturn?.let { add("Oma tuotto ${ReturnModel.pct(it)}") }
            }.joinToString(" · ")
            if (line.isNotEmpty()) Text(line, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            e.explanation.drop(if (e.forwardPe != null) 1 else 0).forEach {
                Text("ℹ $it", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            a.holding.note?.let { Text("📝 $it", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            a.error?.let { Text("Virhe: $it", fontSize = 11.sp, color = Negative) }
            Text(Disclaimer.CARDS, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp))
        }
    }
}

@Composable
fun EstimateRow(est: AnalystEstimate) {
    val uri = LocalUriHandler.current
    val parts = buildList {
        est.recommendation?.let { add(it) }
        est.targetPrice?.let { add("tavoite ${ReturnModel.fmt2(it)}") }
        est.eps.entries.take(3).takeIf { it.isNotEmpty() }?.let { add("EPS " + it.joinToString(" / ") { (y, v) -> "${y % 100}e ${ReturnModel.fmt2(v)}" }) }
        if (est.businessRisk != null) add("riski ${est.businessRisk}/4")
        est.convertedFrom?.let { add("$it→${est.currency}") }
        est.date?.let { add(it) }
    }
    val recColor = when (est.recommendation?.lowercase()) {
        "osta", "lisää" -> Positive
        "vähennä", "myy" -> Negative
        else -> MaterialTheme.colorScheme.onSurface
    }
    Row(
        Modifier.fillMaxWidth().then(if (est.url != null) Modifier.clickable { uri.openUri(est.url!!) } else Modifier),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(est.source, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = recColor, modifier = Modifier.width(60.dp))
        Text(parts.joinToString(" · "), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Luotettavuuden väri. */
fun reliabilityColor(l: fi.suomivirveli.tuotto.Reliability.Level): Color = when (l) {
    fi.suomivirveli.tuotto.Reliability.Level.HIGH -> Positive
    fi.suomivirveli.tuotto.Reliability.Level.MEDIUM -> WarnColor
    fi.suomivirveli.tuotto.Reliability.Level.LOW -> Negative
}

/** EPS-ennusteen suunnan väri. */
fun trendColor(l: fi.suomivirveli.tuotto.EpsTrend.Level): Color = when (l) {
    fi.suomivirveli.tuotto.EpsTrend.Level.STRONG_UP -> Color(0xFF00E676)
    fi.suomivirveli.tuotto.EpsTrend.Level.UP -> Positive
    fi.suomivirveli.tuotto.EpsTrend.Level.NEUTRAL -> Color(0xFFB0B0B0)
    fi.suomivirveli.tuotto.EpsTrend.Level.DOWN -> WarnColor
    fi.suomivirveli.tuotto.EpsTrend.Level.STRONG_DOWN -> Negative
    fi.suomivirveli.tuotto.EpsTrend.Level.UNKNOWN -> Color(0xFF808080)
}

/** Järjestysvalinta. Tuotto-odotus näkyy korteissa aina. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun SortChips(mode: SortMode, onChange: (SortMode) -> Unit) {
    Column(Modifier.padding(start = 4.dp)) {
        Text("Järjestä:", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SortMode.entries.forEach { m ->
                FilterChip(selected = m == mode, onClick = { onChange(m) }, label = { Text(m.label, fontSize = 12.sp) })
            }
        }
    }
}

/** Tunnusluvut: osinkotuotto, P/B, ROE, P/E · EPS, PEG, liikevaihto, EBIT-%. */
@Composable
fun KeyFiguresRow(k: KeyFigures) {
    Column(
        Modifier.fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(10.dp))
            .padding(vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(Modifier.fillMaxWidth()) {
            KeyFigure("Osinko 12 kk", k.dividendYield?.let { ReturnModel.fmt1(it * 100) + " %" },
                k.dps?.let { ReturnModel.fmt2(it) + " " + (k.epsCurrency ?: "") })
            KeyFigure(if (k.pbForward) "P/B (enn.)" else "P/B", k.priceToBook?.let { ReturnModel.fmt2(it) })
            KeyFigure(if (k.roeForward) "ROE (enn.)" else "ROE", k.roe?.let { ReturnModel.pct0(it) })
            KeyFigure("P/E 12 kk", k.forwardPe?.let { ReturnModel.fmt1(it) })
        }
        Row(Modifier.fillMaxWidth()) {
            KeyFigure("EPS 12 kk", k.eps?.let { ReturnModel.fmt2(it) + " " + (k.epsCurrency ?: "") },
                k.payout?.let { "jako " + ReturnModel.pct0(it) })
            KeyFigure("PEG", k.peg?.let { ReturnModel.fmt2(it) },
                k.pegGrowth?.takeIf { k.peg == null }?.let { "kasvu ${ReturnModel.pct(it)}/v" })
            KeyFigure(
                "Liikevaihto" + (k.revenueYear?.let { " ${it % 100}e" } ?: ""),
                k.revenue?.let { KeyFigures.money(it, null) },
                listOfNotNull(k.revenueCurrency, k.revenueGrowth?.let { ReturnModel.pct(it) }).joinToString(" · ").ifEmpty { null },
            )
            KeyFigure("EBIT-%", k.ebitMargin?.let { ReturnModel.fmt1(it * 100) + " %" })
        }
        Row(Modifier.fillMaxWidth()) {
            KeyFigure("EPS-kasvu (enn.)", k.pegGrowth?.let { ReturnModel.pct(it) + "/v" })
            KeyFigure("Nettovelka / OP", k.netGearing?.let { ReturnModel.pct0(it) },
                k.netGearing?.let { if (k.netGearingForward) "ennuste" else "viim. tase" })
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.KeyFigure(label: String, value: String?, sub: String? = null) {
    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value ?: "–", fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurface)
        if (sub != null) Text(sub, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun Metric(label: String, v: Double?) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(v?.let { ReturnModel.pct(it) } ?: "–", fontWeight = FontWeight.SemiBold,
            color = if (v == null) Color.Gray else if (v >= 0) Positive else Negative)
    }
}

@Composable
fun RiskBanner(a: Analysis) {
    val high = a.hasHighRisk
    val color = if (high) DangerColor else WarnColor
    Column(
        Modifier.fillMaxWidth()
            .background(color.copy(alpha = 0.16f), RoundedCornerShape(10.dp))
            .padding(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Warning, null, tint = color, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(if (high) "RISKIVAROITUS – VAKAVA" else "Riskivaroitus", color = color, fontWeight = FontWeight.Bold)
        }
        a.risks.forEach { r ->
            Text(
                "• ${r.reason}",
                fontSize = 13.sp,
                color = if (r.severity == Severity.HIGH) DangerColor else MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
fun VixCard(
    v: VixInfo?,
    error: String?,
    alertScreaming: Boolean? = null,
    alertBuy: Boolean = false,
    onAlerts: (screaming: Boolean, buy: Boolean) -> Unit = { _, _ -> },
    onTest: () -> Unit = {},
    backgroundAllowed: Boolean = true,
    onAllowBackground: () -> Unit = {},
) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp)) {
            Text("VIX – pelkoindeksi (tankkausajankohta)", fontWeight = FontWeight.Bold)
            if (alertScreaming != null) VixAlertSettings(alertScreaming, alertBuy, onAlerts, onTest, backgroundAllowed, onAllowBackground, v?.current)
            if (v == null) {
                Text(error?.let { "VIX-haku epäonnistui: $it" } ?: "Haetaan…", fontSize = 13.sp)
                return@Column
            }
            val zoneColor = when (v.zone) {
                VixZone.CALM -> Color(0xFF7FA7D9)
                VixZone.NORMAL -> Color(0xFFB0B0B0)
                VixZone.ELEVATED -> WarnColor
                VixZone.PANIC -> Positive
                VixZone.EXTREME -> Color(0xFF00E676)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(ReturnModel.fmt2(v.current), fontSize = 32.sp, fontWeight = FontWeight.Bold)
                        v.previousClose?.let {
                            val ch = v.current / it - 1
                            Text("  ${ReturnModel.pct(ch)}", color = if (ch >= 0) Negative else Positive, fontSize = 14.sp)
                        }
                    }
                    Text(v.zone.label, color = zoneColor, fontWeight = FontWeight.Bold)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text("Tankkauspisteet", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("${v.buyScore}/100", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = zoneColor)
                }
            }
            Spacer(Modifier.height(6.dp))
            Sparkline(v.history, zoneColor, Modifier.fillMaxWidth().height(56.dp))
            Spacer(Modifier.height(6.dp))
            Text(v.zone.advice, fontSize = 13.sp)
            Text(
                "1 v keskiarvo ${ReturnModel.fmt1(v.average1y)} · nykytaso korkeampi kuin ${ReturnModel.pct0(v.percentile1y)} vuoden päivistä",
                fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text("Rajat: <15 tyyni · 15–20 normaali · 20–30 kohonnut · ≥30 OSTA · ≥50 HUUTAVA OSTA",
                fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Hälytysten kytkimet VIX-kortissa. */
@Composable
private fun VixAlertSettings(
    screaming: Boolean, buy: Boolean, onAlerts: (Boolean, Boolean) -> Unit, onTest: () -> Unit,
    backgroundAllowed: Boolean, onAllowBackground: () -> Unit, vixNow: Double? = null,
) {
    Column(Modifier.padding(vertical = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.material3.Switch(checked = screaming, onCheckedChange = { onAlerts(it, buy) })
            Spacer(Modifier.width(8.dp))
            Text("🔔 Hälytys VIX ≥ 50 – HUUTAVA OSTA", fontSize = 13.sp, modifier = Modifier.weight(1f))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.material3.Switch(checked = buy, onCheckedChange = { onAlerts(screaming, it) })
            Spacer(Modifier.width(8.dp))
            Text("🔔 Hälytys VIX ≥ 30 – OSTA", fontSize = 13.sp, modifier = Modifier.weight(1f))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Tarkistus myös sovelluksen ollessa kiinni, nyt välein " +
                fi.suomivirveli.tuotto.VixAlert.intervalText(fi.suomivirveli.tuotto.VixAlert.nextCheckMinutes(vixNow, buy, screaming)) +
                ". Väli tihenee 5 minuuttiin VIX:n lähestyessä rajaa.", fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
            androidx.compose.material3.TextButton(onClick = onTest) { Text("Testaa ilmoitus", fontSize = 12.sp) }
        }
        if (screaming || buy) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (backgroundAllowed) {
                    Text("Taustatoiminta: sallittu ✓", fontSize = 12.sp, color = Positive, modifier = Modifier.weight(1f))
                } else {
                    Text("Taustatoiminta ei sallittu – virransäästö voi viivästyttää hälytyksiä.", fontSize = 12.sp,
                        color = WarnColor, modifier = Modifier.weight(1f))
                    androidx.compose.material3.TextButton(onClick = onAllowBackground) { Text("Salli taustatoiminta", fontSize = 12.sp) }
                }
            }
        }
    }
}

/** Helsingin pörssin toteutunut heilunta (OMXH25) – paikallinen täydennys VIX:lle. */
@Composable
fun HelsinkiVolCard(hv: fi.suomivirveli.tuotto.MarketVolatility) {
    // Samat rajat, sanat ja värit kuin VIX-kortissa
    val color = when (hv.level) {
        VixZone.CALM -> Color(0xFF7FA7D9)
        VixZone.NORMAL -> Color(0xFFB0B0B0)
        VixZone.ELEVATED -> WarnColor
        VixZone.PANIC -> Positive
        VixZone.EXTREME -> Color(0xFF00E676)
    }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp)) {
            Text("Helsingin pörssin heilunta (OMXH25)", fontWeight = FontWeight.Bold)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(ReturnModel.fmt2(hv.currentPct), fontSize = 28.sp, fontWeight = FontWeight.Bold)
                    Text(hv.level.label, color = color, fontWeight = FontWeight.Bold)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text("1 v keskiarvo", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(ReturnModel.fmt1(hv.average1y * 100), fontWeight = FontWeight.SemiBold)
                }
            }
            Spacer(Modifier.height(6.dp))
            Sparkline(hv.history.map { it * 100 }, color, Modifier.fillMaxWidth().height(44.dp))
            Spacer(Modifier.height(6.dp))
            Text(hv.level.advice, fontSize = 13.sp)
            Text("Heilunta suurempaa kuin ${ReturnModel.pct0(hv.percentile1y)} vuoden päivistä. " +
                "30 päivän toteutunut volatiliteetti vuositasolla (OMXH25 ${ReturnModel.fmt1(hv.indexLast)}) – kertoo jo tapahtuneesta " +
                "heilunnasta, ei markkinan odotusta kuten VIX. Helsingille ei ole julkista VIX-tyyppistä indeksiä.",
                fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("Rajat: <15 tyyni · 15–20 normaali · 20–30 kohonnut · ≥30 OSTA · ≥50 HUUTAVA OSTA",
                fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Näkyvä banneri sovelluksen yläosassa, kun VIX on OSTA- tai HUUTAVA OSTA -tasolla. */
@Composable
fun VixBuyBanner(v: VixInfo) {
    val level = fi.suomivirveli.tuotto.VixAlert.level(v.current)
    if (level == fi.suomivirveli.tuotto.VixAlert.Level.NONE) return
    val screaming = level == fi.suomivirveli.tuotto.VixAlert.Level.SCREAMING
    val color = if (screaming) Color(0xFF00C853) else Positive
    Column(
        Modifier.fillMaxWidth()
            .background(color.copy(alpha = 0.22f), RoundedCornerShape(12.dp))
            .padding(14.dp),
    ) {
        Text(if (screaming) "🚨 HUUTAVA OSTA – VIX ${ReturnModel.fmt1(v.current)}" else "📈 OSTA – VIX ${ReturnModel.fmt1(v.current)}",
            fontWeight = FontWeight.Bold, fontSize = if (screaming) 22.sp else 18.sp, color = color)
        Text(fi.suomivirveli.tuotto.VixAlert.message(level, v.current), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface)
        Text(Disclaimer.SHORT, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun Sparkline(values: List<Double>, color: Color, modifier: Modifier) {
    if (values.size < 2) return
    Canvas(modifier) {
        val min = values.min()
        val max = values.max()
        val span = (max - min).takeIf { it > 0 } ?: 1.0
        val stepX = size.width / (values.size - 1)
        fun y(v: Double) = (size.height - ((v - min) / span) * size.height).toFloat()
        // 20:n raja katkoviivan sijaan ohuena viivana
        if (20.0 in min..max) {
            drawLine(Color.Gray.copy(alpha = 0.5f), Offset(0f, y(20.0)), Offset(size.width, y(20.0)), strokeWidth = 1f)
        }
        val path = Path()
        values.forEachIndexed { i, v -> if (i == 0) path.moveTo(0f, y(v)) else path.lineTo(i * stepX, y(v)) }
        drawPath(path, color, style = Stroke(width = 2.5f))
    }
}

@Composable
fun MethodNote(fairPe: Double) {
    Column(Modifier.padding(horizontal = 4.dp, vertical = 8.dp)) {
        Text("Laskentatapa", fontWeight = FontWeight.Bold)
        Text(
            "Tuotto-odotus (vuosittain, ~5 v) = 12 kk osinkotuotto + tuloskasvu + arvostuskertoimen muutos.\n" +
                "• Ennusteet: ensisijaisesti Inderesin ja OP:n keskiarvo (OP syötetään käsin), muuten Yahoo-konsensus.\n" +
                "• 12 kk EPS/osinko: kuluvan ja ensi vuoden ennusteiden aikapainotettu keskiarvo.\n" +
                "• Kasvu: 3 v EPS-ennusteiden vuosikasvu (paino 3/5) + pitkän aikavälin 3 % (paino 2/5), rajattu −10…+15 %.\n" +
                "• Arvostus: forward-P/E:n oletetaan palautuvan normaaliin P/E:hen (${ReturnModel.fmt1(fairPe)}) viidessä vuodessa (rajattu ±8 %/v).\n" +
                "• Jos tavoitehinta on: 70 % malli + 30 % tavoitehinnan nousuvara + osinko.\n" +
                "Napauta yhtiötä nähdäksesi analyysin; sieltä Muokkaa-napilla OP:n luvut ja omat oletukset.\n" +
                "Maailman parhaat: kattava Yahoo-seulonta valituista maista säädettävällä markkina-arvovälillä (Hakuasetukset); kaikki analyytikko- tai Inderes-seurannassa olevat analysoidaan täysin; mukaan vain yhtiöt ilman riskivaroituksia.\n" +
                "Data: Inderes.fi (julkiset yhtiösivut), OP (käsin), Yahoo Finance, Cboe.\n\n" +
                "VASTUUVAPAUS: Ohjelma vain laskee tuotto-odotuksen analyytikkojen eteenpäin katsovista ennusteista " +
                "ja järjestää yhtiöt laskennallisesti. Tämä ei ole sijoitusneuvontaa vaan puhdasta matematiikkaa. " +
                "Ennusteet eivät koskaan korvaa jalkatyötä: yhtiöiden tarkempi tutkiminen on sinun vastuullasi ja sijoituspäätökset teet vain sinä itse. " +
                "Sijoittamisessa on aina riski, ettet saa sijoittamiasi rahoja takaisin (koko teksti: Asetukset → Vastuuvapauslauseke).\n\n" +
                "© 2026 Rauno Asp. Kaikki oikeudet pidätetään. Versio ${BuildConfig.VERSION_NAME}",
            fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
