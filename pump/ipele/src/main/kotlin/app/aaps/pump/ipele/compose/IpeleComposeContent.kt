package app.aaps.pump.ipele.compose

import androidx.compose.foundation.layout.RowScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import app.aaps.core.interfaces.pump.BlePreCheck
import app.aaps.core.ui.compose.ComposablePluginContent
import app.aaps.core.ui.compose.ToolbarConfig
import app.aaps.core.ui.compose.dialogs.OkCancelDialog
import app.aaps.core.ui.compose.metroViewModel
import app.aaps.core.ui.compose.pump.BlePreCheckHost
import app.aaps.core.ui.compose.pump.KeepScreenOnEffect
import app.aaps.pump.ipele.R

private enum class IpeleScreen {
    OVERVIEW,
    PAIR_WIZARD,
    HISTORY
}

class IpeleComposeContent(
    private val pluginName: String,
    private val blePreCheck: BlePreCheck
) : ComposablePluginContent {

    @Composable
    override fun Render(
        setToolbarConfig: (ToolbarConfig) -> Unit,
        onNavigateBack: () -> Unit,
        onSettings: (() -> Unit)?
    ) {
        val overviewViewModel: IpeleOverviewViewModel = metroViewModel()
        val pairWizardViewModel: IpelePairWizardViewModel = metroViewModel()

        var currentScreen by remember { mutableStateOf(IpeleScreen.OVERVIEW) }
        var showUnpairDialog by remember { mutableStateOf(false) }

        if (showUnpairDialog) {
            OkCancelDialog(
                title = pluginName,
                icon = Icons.Filled.Bluetooth,
                message = stringResource(R.string.ipele_remove_device_confirm),
                onConfirm = {
                    showUnpairDialog = false
                    overviewViewModel.performUnpair()
                },
                onDismiss = { showUnpairDialog = false }
            )
        }

        val historyTitle = stringResource(app.aaps.core.ui.R.string.pump_history)
        val pairingTitle = stringResource(app.aaps.core.ui.R.string.pairing)

        val overviewNavIcon: @Composable () -> Unit = {
            IconButton(onClick = onNavigateBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(app.aaps.core.ui.R.string.back))
            }
        }
        val subScreenNavIcon: @Composable () -> Unit = {
            IconButton(onClick = {
                if (currentScreen == IpeleScreen.PAIR_WIZARD) pairWizardViewModel.stopScan()
                currentScreen = IpeleScreen.OVERVIEW
            }) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(app.aaps.core.ui.R.string.back))
            }
        }
        val settingsAction: @Composable RowScope.() -> Unit = {
            onSettings?.let { action ->
                IconButton(onClick = action) {
                    Icon(Icons.Filled.Settings, contentDescription = stringResource(app.aaps.core.ui.R.string.settings))
                }
            }
        }

        LaunchedEffect(currentScreen) {
            setToolbarConfig(
                when (currentScreen) {
                    IpeleScreen.OVERVIEW    -> ToolbarConfig(title = pluginName, navigationIcon = overviewNavIcon, actions = settingsAction)
                    IpeleScreen.PAIR_WIZARD -> ToolbarConfig(title = pairingTitle, navigationIcon = subScreenNavIcon, actions = {})
                    IpeleScreen.HISTORY     -> ToolbarConfig(title = historyTitle, navigationIcon = subScreenNavIcon, actions = {})
                }
            )
        }

        NavigationBackHandler(
            state = rememberNavigationEventState(NavigationEventInfo.None),
            isBackEnabled = currentScreen != IpeleScreen.OVERVIEW,
            onBackCompleted = {
                if (currentScreen == IpeleScreen.PAIR_WIZARD) pairWizardViewModel.stopScan()
                currentScreen = IpeleScreen.OVERVIEW
            }
        )

        LaunchedEffect(overviewViewModel) {
            overviewViewModel.events.collect { event ->
                when (event) {
                    is IpeleOverviewEvent.StartPairWizard -> {
                        pairWizardViewModel.reset()
                        currentScreen = IpeleScreen.PAIR_WIZARD
                    }

                    is IpeleOverviewEvent.StartHistory    -> currentScreen = IpeleScreen.HISTORY
                    is IpeleOverviewEvent.ConfirmUnpair   -> showUnpairDialog = true
                }
            }
        }

        when (currentScreen) {
            IpeleScreen.OVERVIEW    -> {
                IpeleOverviewScreen(viewModel = overviewViewModel)
            }

            IpeleScreen.PAIR_WIZARD -> {
                KeepScreenOnEffect()
                var bleReady by remember { mutableStateOf(false) }
                BlePreCheckHost(
                    blePreCheck = blePreCheck,
                    onReady = { bleReady = true },
                    onFailed = { currentScreen = IpeleScreen.OVERVIEW }
                )
                if (bleReady) {
                    LaunchedEffect(pairWizardViewModel) {
                        pairWizardViewModel.events.collect { event ->
                            when (event) {
                                is IpelePairWizardEvent.Finish -> currentScreen = IpeleScreen.OVERVIEW
                            }
                        }
                    }
                    IpelePairWizardScreen(
                        viewModel = pairWizardViewModel,
                        onCancel = {
                            pairWizardViewModel.stopScan()
                            currentScreen = IpeleScreen.OVERVIEW
                        }
                    )
                }
            }

            IpeleScreen.HISTORY     -> {
                val historyViewModel: IpeleHistoryViewModel = metroViewModel()
                IpeleHistoryScreen(viewModel = historyViewModel)
            }
        }
    }
}
