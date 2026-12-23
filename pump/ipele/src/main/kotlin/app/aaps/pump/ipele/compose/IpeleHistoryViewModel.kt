package app.aaps.pump.ipele.compose

import androidx.compose.runtime.Stable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.aaps.core.data.time.T
import app.aaps.core.interfaces.logging.AAPSLogger
import app.aaps.core.interfaces.logging.LTag
import app.aaps.core.interfaces.resources.ResourceHelper
import app.aaps.core.interfaces.rx.bus.RxBus
import app.aaps.core.interfaces.rx.collectResilient
import app.aaps.core.interfaces.rx.events.EventPumpStatusChanged
import app.aaps.core.interfaces.utils.DateUtil
import app.aaps.core.keys.interfaces.Preferences
import app.aaps.core.ui.compose.pump.PumpHistoryType
import app.aaps.core.ui.compose.pump.PumpHistoryUiState
import app.aaps.pump.ipele.IpelePumpPlugin
import app.aaps.pump.ipele.IpeleRecordTypes
import app.aaps.pump.ipele.R
import app.aaps.pump.ipele.database.IpeleHistoryRecord
import app.aaps.pump.ipele.database.IpeleHistoryRecordDao
import app.aaps.pump.ipele.keys.IpeleStringNonKey
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.binding
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

// Registers itself: @ViewModelKey infers the key from the class. No graph entry, and deliberately
// unscoped so each screen gets its own.
@ContributesIntoMap(AppScope::class, binding = binding<ViewModel>())
@ViewModelKey
@Stable
@Inject
class IpeleHistoryViewModel(
    private val aapsLogger: AAPSLogger,
    private val rh: ResourceHelper,
    private val ipelePumpPlugin: IpelePumpPlugin,
    private val ipeleHistoryRecordDao: IpeleHistoryRecordDao,
    private val preferences: Preferences,
    private val dateUtil: DateUtil,
    private val rxBus: RxBus
) : ViewModel() {

    private val _uiState = MutableStateFlow(PumpHistoryUiState<IpeleHistoryRecord>())
    val uiState: StateFlow<PumpHistoryUiState<IpeleHistoryRecord>> = _uiState

    init {
        val types = listOf(
            PumpHistoryType(IpeleRecordTypes.RECORD_TYPE_ALARM, rh.gs(R.string.ipele_history_alarm)),
            PumpHistoryType(IpeleRecordTypes.RECORD_TYPE_BASALHOUR, rh.gs(R.string.ipele_history_basalhours)),
            PumpHistoryType(IpeleRecordTypes.RECORD_TYPE_BOLUS, rh.gs(R.string.ipele_history_bolus)),
            PumpHistoryType(IpeleRecordTypes.RECORD_TYPE_DAILY, rh.gs(R.string.ipele_history_dailyinsulin))
        )
        _uiState.value = PumpHistoryUiState(availableTypes = types, selectedType = types.firstOrNull())

        rxBus.toFlow(EventPumpStatusChanged::class)
            .collectResilient(viewModelScope, aapsLogger, LTag.PUMP, start = CoroutineStart.UNDISPATCHED) { event ->
                _uiState.update { it.copy(statusMessage = rh.gs(event.getStatus())) }
            }

        types.firstOrNull()?.let { type -> viewModelScope.launch { loadRecords(type.type) } }
    }

    fun selectType(type: PumpHistoryType) {
        _uiState.update { it.copy(selectedType = type) }
        viewModelScope.launch { loadRecords(type.type) }
    }

    fun reload() {
        val type = _uiState.value.selectedType ?: return
        _uiState.update {
            it.copy(
                isLoading = true,
                statusMessage = rh.gs(R.string.history_onload),
                records = emptyList()
            )
        }
        viewModelScope.launch {
            try {
                val result = ipelePumpPlugin.loadHistory(type.type)
                loadRecords(type.type)
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        statusMessage = if (result.success) "" else result.comment
                    )
                }
            } catch (e: Exception) {
                aapsLogger.error(LTag.PUMP, "Error downloading IPELE history", e)
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        statusMessage = rh.gs(app.aaps.core.ui.R.string.error)
                    )
                }
            }
        }
    }

    fun formatTime(record: IpeleHistoryRecord): String {
        val type = _uiState.value.selectedType?.type ?: return ""
        return when (type) {
            IpeleRecordTypes.RECORD_TYPE_DAILY -> dateUtil.dateString(record.timestamp)
            else                                -> dateUtil.dateAndTimeString(record.timestamp)
        }
    }

    fun formatValue(record: IpeleHistoryRecord): String =
        rh.gs(app.aaps.core.interfaces.R.string.format_insulin_units, record.value)

    fun formatDailyBasal(record: IpeleHistoryRecord): String =
        rh.gs(app.aaps.core.interfaces.R.string.format_insulin_units, record.dailyBasal)

    // Room runs the suspend query on its own executor, so no dispatcher switch is needed here.
    private suspend fun loadRecords(type: Byte) {
        val name = preferences.get(IpeleStringNonKey.IpeleName)
        val endOfDay = dateUtil.beginOfDay(dateUtil.now()) + T.days(1).msecs() - 1
        try {
            val records = ipeleHistoryRecordDao.allFromByType(endOfDay, type, name)
            _uiState.update { it.copy(records = records) }
        } catch (e: Exception) {
            aapsLogger.error(LTag.PUMP, "Error loading IPELE history", e)
        }
    }
}
