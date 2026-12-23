package app.aaps.pump.ipele.compose

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.runtime.Stable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.aaps.core.data.time.T
import app.aaps.core.interfaces.insulin.ConcentrationHelper
import app.aaps.core.interfaces.logging.AAPSLogger
import app.aaps.core.interfaces.logging.LTag
import app.aaps.core.interfaces.pump.PumpInsulin
import app.aaps.core.interfaces.queue.CommandQueue
import app.aaps.core.interfaces.resources.ResourceHelper
import app.aaps.core.interfaces.rx.bus.RxBus
import app.aaps.core.interfaces.utils.DateUtil
import app.aaps.core.keys.interfaces.Preferences
import app.aaps.core.ui.compose.ScreenAction
import app.aaps.core.ui.compose.StatusLevel
import app.aaps.core.ui.compose.pump.PumpCommunicationStatus
import app.aaps.core.ui.compose.pump.PumpInfoRow
import app.aaps.core.ui.compose.pump.PumpOverviewUiState
import app.aaps.core.ui.compose.pump.StatusBanner
import app.aaps.core.ui.compose.pump.tickerFlow
import app.aaps.pump.ipele.IpelePump
import app.aaps.pump.ipele.IpelePumpPlugin
import app.aaps.pump.ipele.R
import app.aaps.pump.ipele.database.IpeleFrameSp
import app.aaps.pump.ipele.keys.IpeleStringNonKey
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.binding
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import app.aaps.core.ui.R as CoreUiR

sealed class IpeleOverviewEvent {
    data object StartPairWizard : IpeleOverviewEvent()
    data object StartHistory : IpeleOverviewEvent()
    data object ConfirmUnpair : IpeleOverviewEvent()
}

// Registers itself: @ViewModelKey infers the key from the class. No graph entry, and deliberately
// unscoped so each screen gets its own.
@ContributesIntoMap(AppScope::class, binding = binding<ViewModel>())
@ViewModelKey
@Stable
@Inject
class IpeleOverviewViewModel(
    private val rh: ResourceHelper,
    private val aapsLogger: AAPSLogger,
    private val dateUtil: DateUtil,
    private val ch: ConcentrationHelper,
    private val ipelePump: IpelePump,
    private val ipelePumpPlugin: IpelePumpPlugin,
    private val ipelesp: IpeleFrameSp,
    private val preferences: Preferences,
    private val commandQueue: CommandQueue,
    private val rxBus: RxBus
) : ViewModel() {

    private val _events = MutableSharedFlow<IpeleOverviewEvent>(extraBufferCapacity = 5)
    val events: SharedFlow<IpeleOverviewEvent> = _events

    private val communicationStatus = PumpCommunicationStatus(rxBus, commandQueue, rh, viewModelScope)

    private val refreshTrigger = MutableStateFlow(0L)

    init {
        tickerFlow(T.secs(10).msecs()).onEach { refreshTrigger.value = System.currentTimeMillis() }.launchIn(viewModelScope)
        ipelePump.lastConnectionFlow.onEach { refreshTrigger.value = System.currentTimeMillis() }.launchIn(viewModelScope)
        ipelePump.batteryRemainingFlow.onEach { refreshTrigger.value = System.currentTimeMillis() }.launchIn(viewModelScope)
        ipelePump.reservoirRemainingUnitsFlow.onEach { refreshTrigger.value = System.currentTimeMillis() }.launchIn(viewModelScope)
        ipelePump.lastBolusTimeFlow.onEach { refreshTrigger.value = System.currentTimeMillis() }.launchIn(viewModelScope)
        ipelePump.lastBolusAmountFlow.onEach { refreshTrigger.value = System.currentTimeMillis() }.launchIn(viewModelScope)
    }

    val uiState: StateFlow<PumpOverviewUiState> = combine(
        refreshTrigger,
        communicationStatus.refreshTrigger
    ) { _, _ ->
        buildUiState()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), buildUiState())

    private fun buildUiState(): PumpOverviewUiState {
        val isPaired = preferences.get(IpeleStringNonKey.IpeleName).isNotEmpty()
        val infoRows = if (isPaired) buildInfoRows() else emptyList()
        return PumpOverviewUiState(
            statusBanner = communicationStatus.statusBanner(),
            queueStatus = communicationStatus.queueStatus(),
            infoRows = infoRows,
            primaryActions = buildPrimaryActions(isPaired),
            managementActions = buildManagementActions(isPaired)
        )
    }

    private fun buildInfoRows(): List<PumpInfoRow> = buildList {
        val now = dateUtil.now()
        val serial = ipelePumpPlugin.serialNumber()
        add(
            PumpInfoRow(
                label = rh.gs(CoreUiR.string.status),
                value = when {
                    serial.isEmpty()            -> rh.gs(R.string.ipele_status_not_paired)
                    ipelePumpPlugin.isConnected() -> rh.gs(R.string.ipele_status_connected)
                    else                        -> rh.gs(R.string.ipele_status_disconnected)
                },
                level = when {
                    serial.isEmpty()            -> StatusLevel.WARNING
                    ipelePumpPlugin.isConnected() -> StatusLevel.NORMAL
                    else                        -> StatusLevel.WARNING
                }
            )
        )

        // Last connection
        val lastConnection = ipelePump.lastConnection
        if (lastConnection != 0L) {
            val agoMin = ((now - lastConnection).toDouble() / 60.0 / 1000.0).toInt()
            add(
                PumpInfoRow(
                    label = rh.gs(CoreUiR.string.last_connection_label),
                    value = dateUtil.timeString(lastConnection) + " (" + rh.gs(app.aaps.core.interfaces.R.string.minago, agoMin) + ")",
                    level = when {
                        agoMin >= 31 -> StatusLevel.CRITICAL
                        agoMin >= 16 -> StatusLevel.WARNING
                        else         -> StatusLevel.UNSPECIFIED
                    }
                )
            )
        }

        // Last bolus (max 6h back)
        val lastBolusTime = ipelesp.lastBolusTime()
        val lastBolusAmount = ipelesp.lastBolus()
        if (lastBolusTime != 0L) {
            val agoHours = (now - lastBolusTime).toDouble() / 60.0 / 60.0 / 1000.0
            if (agoHours < 6) {
                add(
                    PumpInfoRow(
                        label = rh.gs(R.string.ipele_last_bolus_label),
                        value = dateUtil.timeString(lastBolusTime) + " " + dateUtil.sinceString(lastBolusTime, rh) + " " +
                            rh.gs(app.aaps.core.interfaces.R.string.format_insulin_units, lastBolusAmount)
                    )
                )
            }
        }

        // Daily total
        val daily = ipelePump.dailyTotalUnits
        val maxDaily = ipelePump.maxDailyTotalUnits
        val dailyLevel = when {
            maxDaily <= 0                       -> StatusLevel.UNSPECIFIED
            daily >= maxDaily * 0.9             -> StatusLevel.CRITICAL
            daily >= maxDaily * 0.75            -> StatusLevel.WARNING
            else                                -> StatusLevel.UNSPECIFIED
        }
        add(
            PumpInfoRow(
                label = rh.gs(R.string.ipele_daily_total_label),
                value = if (maxDaily > 0) rh.gs(R.string.ipele_daily_total, daily, maxDaily)
                else rh.gs(app.aaps.core.interfaces.R.string.format_insulin_units, daily),
                level = dailyLevel
            )
        )

        // Base basal rate
        add(
            PumpInfoRow(
                label = rh.gs(R.string.ipele_base_basal_label),
                value = rh.gs(CoreUiR.string.pump_base_basal_rate, ipelePump.basalRate())
            )
        )

        // Temp basal
        val tempBasal = ipelesp.lastTempBasual()
        if (tempBasal.isNotEmpty()) {
            add(PumpInfoRow(label = rh.gs(R.string.ipele_temp_basal_label), value = tempBasal))
        }

        // Reservoir
        val reservoir = ipelePump.reservoirRemainingUnits
        add(
            PumpInfoRow(
                label = rh.gs(CoreUiR.string.reservoir_label),
                value = ch.insulinAmountString(PumpInsulin(reservoir)),
                level = when {
                    reservoir <= 20 -> StatusLevel.CRITICAL
                    reservoir <= 50 -> StatusLevel.WARNING
                    else            -> StatusLevel.UNSPECIFIED
                }
            )
        )

        // Battery
        val battery = ipelePump.batteryRemainingFlow.value
        add(
            PumpInfoRow(
                label = rh.gs(CoreUiR.string.battery_label),
                value = battery?.let { rh.gs(CoreUiR.string.units_format_percent, it) } ?: "-",
                level = when {
                    battery == null -> StatusLevel.UNSPECIFIED
                    battery <= 26   -> StatusLevel.CRITICAL
                    battery <= 51   -> StatusLevel.WARNING
                    else            -> StatusLevel.UNSPECIFIED
                }
            )
        )

        add(PumpInfoRow(label = rh.gs(R.string.ipele_serial_number), value = serial.ifEmpty { "-" }))
        add(PumpInfoRow(label = rh.gs(R.string.ipele_firmware), value = ipelePump.firmware.ifEmpty { "-" }))
    }

    private fun buildPrimaryActions(isPaired: Boolean): List<ScreenAction> = buildList {
        if (isPaired) {
            add(
                ScreenAction(
                    label = rh.gs(CoreUiR.string.refresh),
                    icon = Icons.Filled.Refresh,
                    onClick = { onRefreshClick() }
                )
            )
            add(
                ScreenAction(
                    label = rh.gs(CoreUiR.string.history),
                    icon = Icons.Filled.History,
                    onClick = { _events.tryEmit(IpeleOverviewEvent.StartHistory) }
                )
            )
        }
    }

    private fun buildManagementActions(isPaired: Boolean): List<ScreenAction> = buildList {
        if (!isPaired) {
            add(
                ScreenAction(
                    label = rh.gs(CoreUiR.string.pairing),
                    icon = Icons.Filled.Bluetooth,
                    onClick = { _events.tryEmit(IpeleOverviewEvent.StartPairWizard) }
                )
            )
        } else {
            add(
                ScreenAction(
                    label = rh.gs(R.string.rm_device_btn),
                    icon = Icons.Filled.Bluetooth,
                    onClick = { _events.tryEmit(IpeleOverviewEvent.ConfirmUnpair) }
                )
            )
        }
    }

    private fun onRefreshClick() {
        ipelePump.reset()
        viewModelScope.launch {
            commandQueue.readStatus(rh.gs(CoreUiR.string.clicked_connect_to_pump))
        }
    }

    fun performUnpair() {
        viewModelScope.launch {
            try {
                ipelePumpPlugin.unpair()
            } catch (e: Exception) {
                aapsLogger.error(LTag.PUMP, "ipele unpair failed", e)
            }
        }
    }
}
