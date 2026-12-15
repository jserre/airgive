package app.airgive.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.airgive.R

enum class PermissionKind { ADVERTISE, SCAN, LYDIA_NOTIFICATIONS }

/** Écran d'explication affiché juste avant la demande d'autorisation système. */
@Composable
fun PermissionAskScreen(
    kind: PermissionKind,
    demo: Boolean,
    onToggleDemo: () -> Unit,
    onAllow: () -> Unit,
    onLater: () -> Unit,
) = ScreenFrame(demo, onToggleDemo) {
    val (title, body) = when (kind) {
        PermissionKind.ADVERTISE -> R.string.ask_advertise_title to R.string.ask_advertise_body
        PermissionKind.SCAN -> R.string.ask_scan_title to R.string.ask_scan_body
        PermissionKind.LYDIA_NOTIFICATIONS -> R.string.ask_lydia_title to R.string.ask_lydia_body
    }
    Text(stringResource(title), style = MaterialTheme.typography.headlineMedium)
    Text(stringResource(body), style = MaterialTheme.typography.bodyLarge)
    BigButton(
        stringResource(if (kind == PermissionKind.LYDIA_NOTIFICATIONS) R.string.ask_open_settings else R.string.ask_allow),
        onAllow,
    )
    if (kind == PermissionKind.LYDIA_NOTIFICATIONS) {
        Text(stringResource(R.string.ask_lydia_restricted), style = MaterialTheme.typography.bodyMedium)
    }
    SecondaryButton(stringResource(R.string.ask_later), onLater)
}

/** Étape de découverte : texte brut des notifications Lydia reçues (et seulement elles). */
@Composable
fun LydiaLogScreen(
    entries: List<String>,
    demo: Boolean,
    onToggleDemo: () -> Unit,
    onClear: () -> Unit,
    onBack: () -> Unit,
) = ScreenFrame(demo, onToggleDemo) {
    Text(stringResource(R.string.lydia_log_title), style = MaterialTheme.typography.headlineMedium)
    Text(stringResource(R.string.lydia_log_hint), style = MaterialTheme.typography.bodyMedium)
    if (entries.isEmpty()) {
        Text(stringResource(R.string.lydia_log_empty), style = MaterialTheme.typography.bodyLarge)
    }
    entries.forEach { e ->
        androidx.compose.material3.Card(Modifier.fillMaxWidth()) {
            Text(e, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(12.dp))
        }
    }
    if (entries.isNotEmpty()) SecondaryButton(stringResource(R.string.lydia_log_clear), onClear)
    SecondaryButton(stringResource(R.string.back), onBack)
}

/** Journal local : derniers événements en premier, partageable en texte. */
@Composable
fun DiagnosticScreen(
    journal: String,
    demo: Boolean,
    onToggleDemo: () -> Unit,
    onShare: () -> Unit,
    onClear: () -> Unit,
    onBack: () -> Unit,
) = ScreenFrame(demo, onToggleDemo) {
    Text(stringResource(R.string.diag_title), style = MaterialTheme.typography.headlineMedium)
    BigButton(stringResource(R.string.diag_share), onShare)
    val lines = journal.lines().filter { it.isNotBlank() }.takeLast(300).reversed()
    if (lines.isEmpty()) Text(stringResource(R.string.diag_empty), style = MaterialTheme.typography.bodyLarge)
    lines.forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
    SecondaryButton(stringResource(R.string.diag_clear), onClear)
    SecondaryButton(stringResource(R.string.back), onBack)
}
