package app.airgive.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.AlertDialog
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.airgive.R
import app.airgive.data.LydiaLink

/** Lien discret vers les Paramètres, en bas des écrans principaux. */
@Composable
fun SettingsLink(onClick: () -> Unit) {
    TextButton(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.settings_link), style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun SectionTitle(text: Int) {
    HorizontalDivider()
    Text(stringResource(text), style = MaterialTheme.typography.titleLarge)
}

@Composable
private fun SwitchRow(title: String, hint: String, checked: Boolean, onToggle: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { onToggle() }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(hint, style = MaterialTheme.typography.bodyMedium)
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = { onToggle() })
    }
}

/** Nombre de touches sur le numéro de version qui ouvre la saisie du code du mode démo. */
private const val DEMO_TAPS = 7
/** Code du mode démo, communiqué à l'examinateur Google Play. Ce n'est pas un secret de sécurité. */
private const val DEMO_CODE = "261124"

/**
 * Tous les réglages au même endroit, pour garder les écrans principaux dépouillés.
 * Le contenu dépend du mode : [giver] vrai pour « Je donne », faux pour « Je reçois ».
 */
@Composable
fun SettingsScreen(
    giver: Boolean,
    donorPaysFees: Boolean,
    email: String,
    photoCount: Int,
    hiddenCount: Int,
    onUnhideAll: () -> Unit,
    onTerms: () -> Unit,
    onPrivacy: () -> Unit,
    lydiaAccess: Boolean,
    bleStatus: Int,
    version: String,
    demo: Boolean,
    onToggleDemo: () -> Unit,
    onToggleFees: () -> Unit,
    onEmail: (String) -> Unit,
    onClearPhotos: () -> Unit,
    onEnableLydia: () -> Unit,
    onShowLydiaLog: () -> Unit,
    onChangeMode: () -> Unit,
    onDiagnostic: () -> Unit,
    onBack: () -> Unit,
    keepCrossed: Boolean = true,
    crossedCount: Int = 0,
    favoritesCount: Int = 0,
    onToggleKeepCrossed: () -> Unit = {},
    onClearCrossed: () -> Unit = {},
    onClearFavorites: () -> Unit = {},
    listedInCrossed: Boolean = true,
    onToggleListed: () -> Unit = {},
    coinsSound: Boolean = true,
    onToggleCoinsSound: () -> Unit = {},
    coinsWhenSilent: Boolean = true,
    onToggleCoins: () -> Unit = {},
    onTestNotif: (Int) -> Unit = {},
) = ScreenFrame(demo, onToggleDemo) {
    Text(stringResource(R.string.settings_title), style = MaterialTheme.typography.headlineMedium)

    if (giver) {
        SectionTitle(R.string.settings_donations)
        SwitchRow(
            stringResource(R.string.donor_fees_title),
            stringResource(if (donorPaysFees) R.string.settings_fees_on else R.string.settings_fees_off),
            donorPaysFees, onToggleFees,
        )
        OutlinedTextField(
            value = email,
            onValueChange = { onEmail(it.trim().take(120)) },
            label = { Text(stringResource(R.string.donor_email_field)) },
            singleLine = true,
            isError = email.isNotEmpty() && !LydiaLink.looksLikeEmail(email),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
            textStyle = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.fillMaxWidth(),
        )
        Text(stringResource(R.string.settings_email_hint), style = MaterialTheme.typography.bodyMedium)

        SectionTitle(R.string.settings_photos_title)
        Text(stringResource(R.string.settings_photos_count, photoCount), style = MaterialTheme.typography.bodyLarge)
        Text(stringResource(R.string.settings_photos_hint), style = MaterialTheme.typography.bodyMedium)
        if (photoCount > 0) SecondaryButton(stringResource(R.string.settings_photos_clear), onClearPhotos)

        SectionTitle(R.string.settings_hidden_title)
        Text(stringResource(R.string.settings_hidden_count, hiddenCount), style = MaterialTheme.typography.bodyLarge)
        Text(stringResource(R.string.settings_hidden_hint), style = MaterialTheme.typography.bodyMedium)
        if (hiddenCount > 0) SecondaryButton(stringResource(R.string.settings_hidden_clear), onUnhideAll)

        SectionTitle(R.string.settings_memory_title)
        SwitchRow(
            stringResource(R.string.settings_keep_crossed),
            stringResource(R.string.settings_keep_crossed_hint),
            keepCrossed, onToggleKeepCrossed,
        )
        if (crossedCount > 0) SecondaryButton(stringResource(R.string.settings_crossed_clear), onClearCrossed)
        Text(stringResource(R.string.settings_favorites_count, favoritesCount), style = MaterialTheme.typography.bodyLarge)
        if (favoritesCount > 0) SecondaryButton(stringResource(R.string.settings_favorites_clear), onClearFavorites)
    } else {
        SectionTitle(R.string.settings_counting)
        if (lydiaAccess) {
            Text(stringResource(R.string.home_confirm_on), style = MaterialTheme.typography.bodyLarge)
            SecondaryButton(stringResource(R.string.home_lydia_log), onShowLydiaLog)
        } else {
            Text(stringResource(R.string.settings_counting_off), style = MaterialTheme.typography.bodyLarge)
            SecondaryButton(stringResource(R.string.home_enable_lydia), onEnableLydia)
        }

        SectionTitle(R.string.settings_listed_title)
        SwitchRow(
            stringResource(R.string.settings_listed),
            stringResource(if (listedInCrossed) R.string.settings_listed_on else R.string.settings_listed_off),
            listedInCrossed, onToggleListed,
        )

        SectionTitle(R.string.settings_coins_title)
        SwitchRow(
            stringResource(R.string.settings_coins_sound),
            stringResource(if (coinsSound) R.string.settings_coins_sound_on else R.string.settings_coins_sound_off),
            coinsSound, onToggleCoinsSound,
        )
        if (coinsSound) SwitchRow(
            stringResource(R.string.settings_coins),
            stringResource(if (coinsWhenSilent) R.string.settings_coins_on else R.string.settings_coins_off),
            coinsWhenSilent, onToggleCoins,
        )
        Text(stringResource(R.string.settings_test_hint), style = MaterialTheme.typography.bodyMedium)
        SecondaryButton(stringResource(R.string.settings_test_1), { onTestNotif(100) })
        SecondaryButton(stringResource(R.string.settings_test_2), { onTestNotif(200) })
        SecondaryButton(stringResource(R.string.settings_test_5), { onTestNotif(500) })

        SectionTitle(R.string.settings_phone)
        Text(stringResource(bleStatus), style = MaterialTheme.typography.bodyMedium)
    }

    SectionTitle(R.string.settings_app)
    SecondaryButton(stringResource(R.string.change_mode), onChangeMode)
    SecondaryButton(stringResource(R.string.diag_title), onDiagnostic)
    SecondaryButton(stringResource(R.string.terms_link), onTerms)
    SecondaryButton(stringResource(R.string.privacy_link), onPrivacy)
    // MODE DÉMO caché (examen Google Play, démonstrations) : 7 touches sur le numéro de version,
    // puis le code DEMO_CODE. Aucune entrée visible dans les Paramètres.
    var versionTaps by remember { mutableIntStateOf(0) }
    var askCode by remember { mutableStateOf(false) }
    var code by remember { mutableStateOf("") }
    Text(
        stringResource(R.string.settings_version, version),
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.clickable {
            versionTaps++
            if (versionTaps >= DEMO_TAPS) { versionTaps = 0; code = ""; askCode = true }
        },
    )
    if (askCode) {
        AlertDialog(
            onDismissRequest = { askCode = false },
            title = { Text(stringResource(R.string.demo_code_title)) },
            text = {
                OutlinedTextField(
                    value = code,
                    onValueChange = { code = it.filter(Char::isDigit).take(8) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    askCode = false
                    if (code == DEMO_CODE) onToggleDemo()
                }) { Text(stringResource(R.string.demo_code_ok)) }
            },
            dismissButton = {
                TextButton(onClick = { askCode = false }) { Text(stringResource(R.string.back)) }
            },
        )
    }
    SecondaryButton(stringResource(R.string.back), onBack)
}
