package app.aaps.pump.ipele.compose

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.runtime.Stable
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.aaps.core.interfaces.logging.AAPSLogger
import app.aaps.core.interfaces.logging.LTag
import app.aaps.core.interfaces.pump.ble.ScannedDevice
import app.aaps.core.keys.interfaces.Preferences
import app.aaps.pump.ipele.IpelePumpPlugin
import app.aaps.pump.ipele.keys.IpeleStringNonKey
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.binding
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class IpelePairWizardUiState(
    val devices: List<ScannedDevice> = emptyList(),
    val scanning: Boolean = false
)

sealed class IpelePairWizardEvent {
    data object Finish : IpelePairWizardEvent()
}

// Registers itself: @ViewModelKey infers the key from the class. No graph entry, and deliberately
// unscoped so each screen gets its own.
@ContributesIntoMap(AppScope::class, binding = binding<ViewModel>())
@ViewModelKey
@Stable
@Inject
class IpelePairWizardViewModel(
    private val aapsLogger: AAPSLogger,
    private val preferences: Preferences,
    private val ipelePumpPlugin: IpelePumpPlugin,
    private val context: Context
) : ViewModel() {

    private val bluetoothAdapter: BluetoothAdapter?
        get() = (context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager?)?.adapter

    private var scanCallback: ScanCallback? = null

    private val _uiState = MutableStateFlow(IpelePairWizardUiState())
    val uiState: StateFlow<IpelePairWizardUiState> = _uiState

    private val _events = MutableSharedFlow<IpelePairWizardEvent>(extraBufferCapacity = 5)
    val events: SharedFlow<IpelePairWizardEvent> = _events

    private fun hasScanPermission(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED

    private fun hasConnectPermission(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

    fun reset() {
        stopScan()
        _uiState.value = IpelePairWizardUiState()
    }

    @SuppressLint("MissingPermission")
    fun startScan() {
        if (scanCallback != null) return
        if (!hasScanPermission()) {
            aapsLogger.error(LTag.PUMP, "IPELE scan: BLUETOOTH_SCAN permission missing")
            return
        }
        val scanner = bluetoothAdapter?.bluetoothLeScanner ?: return
        _uiState.update { it.copy(devices = emptyList(), scanning = true) }

        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val device = result.device ?: return
                val name = device.name ?: return
                if (name.isEmpty()) return
                val scanned = ScannedDevice(name = name, address = device.address, rssi = result.rssi)
                _uiState.update { current ->
                    if (current.devices.any { it.address == scanned.address }) current
                    else current.copy(devices = current.devices + scanned)
                }
            }

            override fun onScanFailed(errorCode: Int) {
                aapsLogger.error(LTag.PUMP, "IPELE scan failed: $errorCode")
                stopScan()
            }
        }
        scanCallback = callback
        try {
            val settings = ScanSettings.Builder()
                .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
                .build()
            scanner.startScan(emptyList<ScanFilter>(), settings, callback)
            aapsLogger.debug(LTag.PUMP, "IPELE scan started")
        } catch (e: Exception) {
            aapsLogger.error(LTag.PUMP, "IPELE startScan failed", e)
            scanCallback = null
            _uiState.update { it.copy(scanning = false) }
        }
    }

    @SuppressLint("MissingPermission")
    fun stopScan() {
        val callback = scanCallback ?: return
        scanCallback = null
        if (hasScanPermission()) {
            try {
                bluetoothAdapter?.bluetoothLeScanner?.stopScan(callback)
            } catch (e: Exception) {
                aapsLogger.debug(LTag.PUMP, "IPELE stopScan failed: ${e.message}")
            }
        }
        _uiState.update { it.copy(scanning = false) }
    }

    fun selectDevice(device: ScannedDevice) {
        aapsLogger.info(LTag.PUMP, "IPELE pair selected ${device.name} (${device.address})")
        stopScan()

        preferences.put(IpeleStringNonKey.IpeleAddr, device.address)
        preferences.put(IpeleStringNonKey.IpeleName, device.name)

        createBond(device.address)

        viewModelScope.launch {
            try {
                ipelePumpPlugin.changePump()
            } catch (e: Exception) {
                aapsLogger.error(LTag.PUMP, "IPELE changePump after pair failed", e)
            }
        }
        _events.tryEmit(IpelePairWizardEvent.Finish)
    }

    @SuppressLint("MissingPermission")
    private fun createBond(address: String) {
        if (!hasConnectPermission()) {
            aapsLogger.error(LTag.PUMP, "IPELE createBond: BLUETOOTH_CONNECT permission missing")
            return
        }
        try {
            bluetoothAdapter?.getRemoteDevice(address)?.createBond()
        } catch (e: Exception) {
            aapsLogger.error(LTag.PUMP, "IPELE createBond failed", e)
        }
    }

    override fun onCleared() {
        super.onCleared()
        stopScan()
    }
}
