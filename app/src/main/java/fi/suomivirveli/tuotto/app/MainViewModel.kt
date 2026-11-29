package fi.suomivirveli.tuotto.app

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import fi.suomivirveli.tuotto.Analysis
import fi.suomivirveli.tuotto.DefaultPortfolio
import fi.suomivirveli.tuotto.Holding
import fi.suomivirveli.tuotto.HoldingsCodec
import fi.suomivirveli.tuotto.PortfolioService
import fi.suomivirveli.tuotto.ReturnModel
import fi.suomivirveli.tuotto.VixInfo
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class UiState(
    val holdings: List<Holding> = emptyList(),
    val analyses: List<Analysis> = emptyList(),
    val vix: VixInfo? = null,
    val vixError: String? = null,
    val loading: Boolean = false,
    val updatedAt: String? = null,
    val defaultFairPe: Double = ReturnModel.DEFAULT_FAIR_PE,
)

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("tuotto", Context.MODE_PRIVATE)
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
            ?: DefaultPortfolio.holdings
        val fairPe = prefs.getFloat(KEY_FAIR_PE, ReturnModel.DEFAULT_FAIR_PE.toFloat()).toDouble()
        _state.update { it.copy(holdings = holdings, defaultFairPe = fairPe) }
        refresh()
    }

    private var job: Job? = null

    fun refresh() {
        job?.cancel()
        _state.update { it.copy(loading = true) }
        job = viewModelScope.launch {
            val s = _state.value
            val vixResult = runCatching { service.vix() }
            val analyses = runCatching { service.analyzeAll(s.holdings, s.defaultFairPe) }.getOrElse { emptyList() }
            _state.update {
                it.copy(
                    analyses = analyses,
                    vix = vixResult.getOrNull() ?: it.vix,
                    vixError = vixResult.exceptionOrNull()?.message,
                    loading = false,
                    updatedAt = SimpleDateFormat("d.M.yyyy HH:mm", Locale("fi", "FI")).format(Date()),
                )
            }
        }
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

    fun setDefaultFairPe(v: Double) {
        prefs.edit().putFloat(KEY_FAIR_PE, v.toFloat()).apply()
        _state.update { it.copy(defaultFairPe = v) }
        refresh()
    }

    fun resetToDefaults() {
        persist(DefaultPortfolio.holdings)
        refresh()
    }

    private fun persist(list: List<Holding>) {
        prefs.edit().putString(KEY_HOLDINGS, HoldingsCodec.encode(list)).apply()
        _state.update { it.copy(holdings = list) }
    }

    companion object {
        private const val KEY_HOLDINGS = "holdings_v1"
        private const val KEY_FAIR_PE = "fair_pe"
    }
}
