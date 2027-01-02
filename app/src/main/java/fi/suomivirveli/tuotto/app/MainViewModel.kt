// Copyright (c) 2026 Rauno Asp. All rights reserved.
package fi.suomivirveli.tuotto.app

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import fi.suomivirveli.tuotto.Analysis
import fi.suomivirveli.tuotto.CompanyCandidate
import fi.suomivirveli.tuotto.CompanyResolver
import fi.suomivirveli.tuotto.DefaultPortfolio
import fi.suomivirveli.tuotto.Holding
import fi.suomivirveli.tuotto.HoldingsCodec
import fi.suomivirveli.tuotto.PortfolioService
import fi.suomivirveli.tuotto.ReturnModel
import fi.suomivirveli.tuotto.VixInfo
import fi.suomivirveli.tuotto.ScreenResult
import fi.suomivirveli.tuotto.ScreenSettings
import fi.suomivirveli.tuotto.WorldScreener
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

data class UiState(
    val holdings: List<Holding> = emptyList(),
    val analyses: List<Analysis> = emptyList(),
    val vix: VixInfo? = null,
    /** Helsingin pörssin (OMXH25) 30 pv toteutunut volatiliteetti. */
    val helsinkiVol: fi.suomivirveli.tuotto.MarketVolatility? = null,
    val vixError: String? = null,
    /** Yhtiöhaun virhe (edelliset tulokset jätetään näkyviin). */
    val loadError: String? = null,
    /** Yhtiöt (holding.id), joille näytetään edellinen onnistunut tieto, koska uusin haku epäonnistui -> selitys. */
    val staleNotes: Map<String, String> = emptyMap(),
    val loading: Boolean = false,
    val updatedAt: String? = null,
    val defaultFairPe: Double = ReturnModel.DEFAULT_FAIR_PE,
    /** Näytetäänkö riskivaroitukselliset yhtiöt listassa. */
    val showWarned: Boolean = true,
    /** Onko käyttäjä hyväksynyt nykyisen vastuuvapauslausekkeen. */
    val disclaimerAccepted: Boolean = false,
    /** Oman listan järjestys. */
    val sortMode: fi.suomivirveli.tuotto.SortMode = fi.suomivirveli.tuotto.SortMode.EXPECTED,
)

data class SearchState(
    val query: String = "",
    val loading: Boolean = false,
    val results: List<CompanyCandidate> = emptyList(),
    val searched: Boolean = false,
    val adding: String? = null,
    val error: String? = null,
)

data class ScreenState(
    val running: Boolean = false,
    val step: String = "",
    val done: Int = 0,
    val total: Int = 0,
    val results: List<Analysis> = emptyList(),
    val error: String? = null,
    val finishedAt: String? = null,
    val settings: ScreenSettings = ScreenSettings(),
    val result: ScreenResult? = null,
)

data class IndexState(
    val running: Boolean = false,
    val step: String = "",
    val done: Int = 0,
    val total: Int = 0,
    val result: fi.suomivirveli.tuotto.IndexComparison? = null,
    val error: String? = null,
    val finishedAt: String? = null,
)

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("tuotto", Context.MODE_PRIVATE)
    private val resolver = CompanyResolver()
    private val _search = MutableStateFlow(SearchState())
    val search: StateFlow<SearchState> = _search.asStateFlow()
    private var searchJob: Job? = null

    fun searchCompanies(query: String) {
        searchJob?.cancel()
        val q = query.trim()
        if (q.length < 2) { _search.value = SearchState(query = query); return }
        _search.update { it.copy(query = query, loading = true, error = null) }
        searchJob = viewModelScope.launch {
            val r = runCatching { resolver.search(q) }
            _search.update {
                it.copy(loading = false, searched = true, results = r.getOrDefault(emptyList()),
                    error = r.exceptionOrNull()?.let { e -> "Haku epäonnistui: ${e.message}" })
            }
        }
    }

    /** Lisää hakutuloksen salkkuun; kaikki muu (Inderes-tunniste, ennustelähde) täydentyy automaattisesti. */
    fun addCandidate(c: CompanyCandidate, avgPrice: Double?, onDone: () -> Unit) {
        _search.update { it.copy(adding = c.yahooSymbol) }
        viewModelScope.launch {
            val h = runCatching { withContext(Dispatchers.IO) { resolver.toHolding(c, UUID.randomUUID().toString(), avgPrice) } }
            _search.update { it.copy(adding = null) }
            h.onSuccess { saveHolding(it); _search.value = SearchState(); onDone() }
                .onFailure { e -> _search.update { it.copy(error = "Lisäys epäonnistui: ${e.message}") } }
        }
    }

    // ---------- Maailman parhaat
    private val screener = WorldScreener()
    private val _screen = MutableStateFlow(ScreenState(settings = loadScreenSettings()))
    val screen: StateFlow<ScreenState> = _screen.asStateFlow()
    private var screenJob: Job? = null

    fun runScreener() {
        screenJob?.cancel()
        _screen.update { it.copy(running = true, step = "Aloitetaan…", done = 0, total = 0, error = null, results = emptyList(), result = null) } // asetukset säilyvät
        screenJob = viewModelScope.launch {
            val r = runCatching {
                screener.search(_screen.value.settings, _state.value.defaultFairPe) { p ->
                    _screen.update { it.copy(step = p.step, done = p.done, total = p.total) }
                }
            }
            _screen.update {
                it.copy(running = false, results = r.getOrNull()?.best ?: emptyList(), result = r.getOrNull(),
                    error = r.exceptionOrNull()?.let { e -> e.message ?: "Haku epäonnistui" },
                    finishedAt = SimpleDateFormat("d.M.yyyy HH:mm", Locale("fi", "FI")).format(Date()))
            }
        }
    }

    // ---------- Indeksien vertailu (Buffett-indikaattori ja tuotto-odotus samalla mallilla)
    private val _indices = MutableStateFlow(IndexState())
    val indices: StateFlow<IndexState> = _indices.asStateFlow()
    private var indexJob: Job? = null

    fun runIndices() {
        indexJob?.cancel()
        _indices.value = IndexState(running = true, step = "Aloitetaan…")
        indexJob = viewModelScope.launch {
            val r = runCatching {
                screener.compareIndices(_state.value.defaultFairPe) { p -> _indices.update { it.copy(step = p.step, done = p.done, total = p.total) } }
            }
            _indices.value = IndexState(result = r.getOrNull(), error = r.exceptionOrNull()?.let { it.message ?: "Vertailu epäonnistui" },
                finishedAt = SimpleDateFormat("d.M.yyyy HH:mm", Locale("fi", "FI")).format(Date()))
        }
    }

    fun cancelIndices() { indexJob?.cancel(); _indices.update { it.copy(running = false) } }

    fun updateScreenSettings(s: ScreenSettings) {
        _screen.update { it.copy(settings = s) }
        prefs.edit()
            .putFloat("scr_min", s.minCapUsd.toFloat())
            .putFloat("scr_max", (s.maxCapUsd ?: -1.0).toFloat())
            .putString("scr_regions", s.regions.joinToString(","))
            .putInt("scr_analysts", s.minAnalysts)
            .putBoolean("scr_inderes", s.includeInderes)
            .putInt("scr_count", s.count)
            .putString("scr_sort", s.sortMode.name)
            .putString("scr_rel", s.minReliability?.name ?: "ALL")
            .putString("scr_divm", s.divMonths.sorted().joinToString(","))
            .putInt("scr_divf", s.divPerYear ?: 0)
            .putBoolean("scr_divpay", s.divByPayment)
            .putString("scr_epstrend", s.minEpsTrend?.name)
            .putBoolean("scr_best", s.bestMode)
            .putBoolean("scr_beatme", s.beatMe)
            .putBoolean("scr_cash", s.cashMode)
            .putBoolean("scr_magic", s.magic)
            .putBoolean("scr_pegy", s.pegy)
            .putBoolean("scr_buffett", s.buffett)
            .putString("scr_buf", listOf(s.buffettMinRoe, s.buffettMaxGearing, s.buffettMaxDispersion).joinToString(";") { it?.toString() ?: "" })
            .putString("scr_pegyg", s.pegyMaxGrowth?.toString() ?: "")
            .putBoolean("scr_nopol", s.noPolitical)
            .putBoolean("scr_noadr", s.noAdr)
            .putBoolean("scr_cepsok", s.cashEpsNotFalling)
            .putString("scr_mode", listOf(s.modeMinCapUsd, s.cashMaxPayout, s.cashMaxYield, s.cashMaxGearing).joinToString(";") { it?.toString() ?: "" })
            .putString("scr_my", listOf(s.my.roe, s.my.pe, s.my.pb, s.my.dividendYield, s.my.netGearing).joinToString(";") { it?.toString() ?: "" })
            .putString("scr_lim", listOf(s.minDividendYield, s.minRoe, s.maxPe, s.maxPb, s.minExpected, s.maxNetGearing, s.minEpsGrowth).joinToString(";") { it?.toString() ?: "" })
            .apply()
    }

    private fun loadScreenSettings(): ScreenSettings {
        val d = ScreenSettings()
        val modeV = prefs.getString("scr_mode", null)?.split(";")?.map { it.toDoubleOrNull() }
        val bufV = prefs.getString("scr_buf", null)?.split(";")?.map { it.toDoubleOrNull() }
        if (!prefs.contains("scr_min")) return d
        val lim = prefs.getString("scr_lim", "")!!.split(";").map { it.toDoubleOrNull() }
        return ScreenSettings(
            minCapUsd = prefs.getFloat("scr_min", d.minCapUsd.toFloat()).toDouble(),
            maxCapUsd = prefs.getFloat("scr_max", -1f).toDouble().takeIf { it > 0 },
            regions = prefs.getString("scr_regions", null)?.split(',')?.filter { it.isNotBlank() }?.toSet() ?: d.regions,
            minAnalysts = prefs.getInt("scr_analysts", d.minAnalysts),
            includeInderes = prefs.getBoolean("scr_inderes", d.includeInderes),
            count = prefs.getInt("scr_count", d.count),
            sortMode = runCatching { fi.suomivirveli.tuotto.SortMode.valueOf(prefs.getString("scr_sort", "EXPECTED")!!) }.getOrDefault(d.sortMode),
            divMonths = prefs.getString("scr_divm", "")!!.split(',').mapNotNull { it.trim().toIntOrNull() }.toSet(),
            divPerYear = prefs.getInt("scr_divf", 0).takeIf { it > 0 },
            divByPayment = prefs.getBoolean("scr_divpay", false),
            bestMode = prefs.getBoolean("scr_best", false),
            beatMe = prefs.getBoolean("scr_beatme", false),
            cashMode = prefs.getBoolean("scr_cash", false),
            magic = prefs.getBoolean("scr_magic", false),
            pegy = prefs.getBoolean("scr_pegy", false),
            buffett = prefs.getBoolean("scr_buffett", false),
            buffettMinRoe = bufV?.let { it.getOrNull(0) } ?: if (bufV == null) 0.15 else null,
            buffettMaxGearing = bufV?.let { it.getOrNull(1) } ?: if (bufV == null) 0.5 else null,
            buffettMaxDispersion = bufV?.let { it.getOrNull(2) } ?: if (bufV == null) 0.3 else null,
            pegyMaxGrowth = prefs.getString("scr_pegyg", null).let { if (it == null) fi.suomivirveli.tuotto.Formulas.DEFAULT_PEGY_MAX_GROWTH else it.toDoubleOrNull() },
            noPolitical = prefs.getBoolean("scr_nopol", true),
            noAdr = prefs.getBoolean("scr_noadr", true),
            cashEpsNotFalling = prefs.getBoolean("scr_cepsok", true),
            modeMinCapUsd = modeV?.getOrNull(0),
            cashMaxPayout = if (modeV == null) 0.8 else modeV.getOrNull(1),
            cashMaxYield = if (modeV == null) 0.15 else modeV.getOrNull(2),
            cashMaxGearing = if (modeV == null) 1.0 else modeV.getOrNull(3),
            my = prefs.getString("scr_my", "")!!.split(";").map { it.toDoubleOrNull() }.let { v ->
                fi.suomivirveli.tuotto.MyFigures(v.getOrNull(0), v.getOrNull(1), v.getOrNull(2), v.getOrNull(3), v.getOrNull(4)) },
            minDividendYield = lim.getOrNull(0), minRoe = lim.getOrNull(1), maxPe = lim.getOrNull(2),
            maxPb = lim.getOrNull(3), minExpected = lim.getOrNull(4), maxNetGearing = lim.getOrNull(5), minEpsGrowth = lim.getOrNull(6),
            minEpsTrend = prefs.getString("scr_epstrend", null)?.let { n -> runCatching { fi.suomivirveli.tuotto.EpsTrend.Level.valueOf(n) }.getOrNull() },
            minReliability = prefs.getString("scr_rel", null).let { v ->
                if (v == "ALL") null else runCatching { fi.suomivirveli.tuotto.Reliability.Level.valueOf(v!!) }.getOrDefault(d.minReliability)
            },
        )
    }

    fun cancelScreener() { screenJob?.cancel(); _screen.update { it.copy(running = false) } }

    /** Lisää seulonnan löytämän yhtiön salkkuun. */
    fun addAnalysis(a: Analysis, onDone: () -> Unit) {
        val c = CompanyCandidate(a.holding.name, a.holding.symbol, null, a.fundamentals?.price, a.fundamentals?.currency)
        addCandidate(c, null, onDone)
    }

    fun clearSearch() { searchJob?.cancel(); _search.value = SearchState() }

    private val service = PortfolioService()
    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    init {
        val saved = prefs.getString(KEY_HOLDINGS, null)
        val defaults = DefaultPortfolio.holdings.associateBy { it.id }
        val holdings = saved?.let { runCatching { HoldingsCodec.decode(it) }.getOrNull() }
            // Vanhoille tallennuksille täydennetään Inderes-tunniste oletussalkusta
            ?.map { h ->
                val d = defaults[h.id]
                h.copy(inderesSlug = h.inderesSlug ?: d?.inderesSlug, dataSymbol = h.dataSymbol ?: d?.dataSymbol)
            }
            ?: emptyList()   // uusi asennus: tyhjä salkku (sovellus jaettavissa kenelle tahansa)
        val fairPe = prefs.getFloat(KEY_FAIR_PE, ReturnModel.DEFAULT_FAIR_PE.toFloat()).toDouble()
        _state.update { it.copy(holdings = holdings, defaultFairPe = fairPe, showWarned = prefs.getBoolean(KEY_SHOW_WARNED, true),
            disclaimerAccepted = prefs.getInt(KEY_DISCLAIMER, 0) >= Disclaimer.VERSION,
            sortMode = runCatching { fi.suomivirveli.tuotto.SortMode.valueOf(prefs.getString(KEY_SORT, "EXPECTED")!!) }
                .getOrDefault(fi.suomivirveli.tuotto.SortMode.EXPECTED)) }
        refresh()
    }

    private var job: Job? = null

    fun refresh() {
        job?.cancel()
        _state.update { it.copy(loading = true) }
        job = viewModelScope.launch {
            val s = _state.value
            val vixResult = runCatching { service.vix() }
            val hVol = runCatching { service.helsinkiVolatility() }.getOrNull()
            // Keskeytys (uusi päivitys alkoi) ei saa tyhjentää listaa: CancellationException heitetään eteenpäin
            val result = try {
                Result.success(service.analyzeAll(s.holdings, s.defaultFairPe))
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            }
            _state.update { prev ->
                val (merged, stale) = result.getOrNull()?.let { mergeWithPrevious(it, prev) } ?: (prev.analyses to prev.staleNotes)
                prev.copy(
                    analyses = merged,
                    staleNotes = stale,
                    loadError = result.exceptionOrNull()?.let { e -> "Yhtiötietojen haku epäonnistui: ${e.message ?: e.javaClass.simpleName}" },
                    vix = vixResult.getOrNull() ?: prev.vix,
                    helsinkiVol = hVol ?: prev.helsinkiVol,
                    vixError = vixResult.exceptionOrNull()?.message,
                    loading = false,
                    updatedAt = SimpleDateFormat("d.M.yyyy HH:mm", Locale("fi", "FI")).format(Date()),
                )
            }
        }
    }

    /**
     * Jos yhtiön uusin haku jäi vajaaksi (ei tuotto-odotusta, esim. Yahoon pyyntörajoitus), mutta edellinen
     * onnistui, näytetään edellinen tieto ja kerrotaan miksi. Ei koske muutettuja yhtiöitä (eri tunnus).
     */
    private fun mergeWithPrevious(fresh: List<Analysis>, prev: UiState): Pair<List<Analysis>, Map<String, String>> {
        val old = prev.analyses.associateBy { it.holding.id }
        val now = SimpleDateFormat("HH:mm", Locale("fi", "FI")).format(Date())
        val notes = mutableMapOf<String, String>()
        val list = fresh.map { a ->
            val o = old[a.holding.id]
            if (a.expected.total == null && o != null && o.expected.total != null && o.holding.symbol == a.holding.symbol) {
                val why = a.fundamentals?.fetchProblem ?: a.error ?: "tiedot jäivät vajaiksi"
                notes[a.holding.id] = prev.staleNotes[a.holding.id]
                    ?: "Näytetään edellinen tieto (${prev.updatedAt ?: "aiempi haku"}). Päivitys klo $now epäonnistui: $why."
                o.copy(holding = a.holding)
            } else a
        }
        return list to notes
    }

    fun saveHolding(h: Holding) {
        val list = _state.value.holdings.toMutableList()
        val i = list.indexOfFirst { it.id == h.id }
        if (i >= 0) list[i] = h else list += h
        persist(list)
        refresh()
    }

    fun deleteHolding(id: String) {
        persist(_state.value.holdings.filterNot { it.id == id })
        _state.update { s -> s.copy(analyses = s.analyses.filterNot { it.holding.id == id }) }
    }

    fun setSortMode(m: fi.suomivirveli.tuotto.SortMode) {
        prefs.edit().putString(KEY_SORT, m.name).apply()
        _state.update { it.copy(sortMode = m) }
    }

    fun acceptDisclaimer() {
        prefs.edit().putInt(KEY_DISCLAIMER, Disclaimer.VERSION).apply()
        _state.update { it.copy(disclaimerAccepted = true) }
    }

    fun setShowWarned(show: Boolean) {
        prefs.edit().putBoolean(KEY_SHOW_WARNED, show).apply()
        _state.update { it.copy(showWarned = show) }
    }

    fun setDefaultFairPe(v: Double) {
        prefs.edit().putFloat(KEY_FAIR_PE, v.toFloat()).apply()
        _state.update { it.copy(defaultFairPe = v) }
        refresh()
    }

    /** Lisää esimerkkiyhtiöt (ilman hankintahintoja); jo salkussa olevia ei lisätä uudelleen. */
    fun addExamples() {
        val have = _state.value.holdings.map { it.symbol.uppercase() }.toSet()
        persist(_state.value.holdings + DefaultPortfolio.holdings.filter { it.symbol.uppercase() !in have })
        refresh()
    }

    private fun persist(list: List<Holding>) {
        prefs.edit().putString(KEY_HOLDINGS, HoldingsCodec.encode(list)).apply()
        _state.update { it.copy(holdings = list) }
    }

    companion object {
        private const val KEY_HOLDINGS = "holdings_v1"
        private const val KEY_FAIR_PE = "fair_pe"
        private const val KEY_SHOW_WARNED = "show_warned"
        private const val KEY_DISCLAIMER = "disclaimer_accepted_version"
        private const val KEY_SORT = "sort_mode"
    }
}
