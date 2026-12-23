package app.aaps.pump.ipele.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.aaps.core.ui.compose.pump.BleScanStep

@Composable
fun IpelePairWizardScreen(
    viewModel: IpelePairWizardViewModel,
    onCancel: () -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    BleScanStep(
        devices = state.devices,
        onSelectDevice = viewModel::selectDevice,
        onStartScan = viewModel::startScan,
        onStopScan = viewModel::stopScan,
        onCancel = onCancel
    )
}
