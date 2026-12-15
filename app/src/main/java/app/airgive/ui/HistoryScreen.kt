package app.airgive.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.airgive.R

data class HistoryLine(val label: String, val amount: String, val status: String)
data class HistoryMonth(val label: String, val summary: String, val lines: List<HistoryLine>)

/** Historique des dons, groupé par mois. Sert au donneur et au receveur. */
@Composable
fun HistoryScreen(
    title: String,
    months: List<HistoryMonth>,
    emptyText: String,
    note: String,
    demo: Boolean,
    onToggleDemo: () -> Unit,
    onBack: () -> Unit,
) = ScreenFrame(demo, onToggleDemo) {
    Text(title, style = MaterialTheme.typography.headlineMedium)
    if (months.isEmpty()) Text(emptyText, style = MaterialTheme.typography.bodyLarge)
    months.forEach { month ->
        Column(
            Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(20.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(month.label.replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.titleLarge)
            Text(month.summary, style = MaterialTheme.typography.titleMedium)
            month.lines.forEach { line ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(Modifier.weight(1f)) {
                        Text(line.label, style = MaterialTheme.typography.bodyLarge)
                        if (line.status.isNotBlank()) Text(line.status, style = MaterialTheme.typography.bodyMedium)
                    }
                    Text(line.amount, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
    Text(note, style = MaterialTheme.typography.bodyMedium)
    SecondaryButton(stringResource(R.string.back), onBack)
}
