package app.aaps.pump.ipele.compose

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.aaps.core.ui.compose.AapsCard
import app.aaps.core.ui.compose.pump.PumpHistoryScreen
import app.aaps.pump.ipele.IpeleRecordTypes
import app.aaps.pump.ipele.database.IpeleHistoryRecord

@Composable
fun IpeleHistoryScreen(
    viewModel: IpeleHistoryViewModel
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    PumpHistoryScreen(
        state = state,
        onSelectType = viewModel::selectType,
        onReload = viewModel::reload,
        itemKey = { it.timestamp },
        historyItem = { record, type -> IpeleHistoryItem(record, type, viewModel) }
    )
}

@Composable
private fun IpeleHistoryItem(
    record: IpeleHistoryRecord,
    type: Byte,
    viewModel: IpeleHistoryViewModel
) {
    AapsCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                text = viewModel.formatTime(record),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            when (type) {
                IpeleRecordTypes.RECORD_TYPE_ALARM   -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(text = record.alarm, style = MaterialTheme.typography.bodyMedium)
                    }
                }

                IpeleRecordTypes.RECORD_TYPE_BOLUS   -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = stringResource(app.aaps.core.interfaces.R.string.bolus),
                            style = MaterialTheme.typography.bodySmall
                        )
                        Text(
                            text = viewModel.formatValue(record),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }

                IpeleRecordTypes.RECORD_TYPE_DAILY   -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = stringResource(app.aaps.pump.ipele.R.string.ipele_history_dailyinsulin),
                            style = MaterialTheme.typography.bodySmall
                        )
                        Text(
                            text = viewModel.formatValue(record),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }

                IpeleRecordTypes.RECORD_TYPE_BASALHOUR -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = viewModel.formatDailyBasal(record),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }

                else -> {
                    Text(
                        text = viewModel.formatValue(record),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }
    }
}
