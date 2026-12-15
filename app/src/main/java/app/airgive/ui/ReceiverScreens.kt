package app.airgive.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.unit.dp
import app.airgive.R
import app.airgive.data.LydiaLink
import java.io.File

@Composable
fun ModeChoiceScreen(
    demo: Boolean,
    onToggleDemo: () -> Unit,
    onGive: () -> Unit,
    onReceive: () -> Unit,
) = ScreenFrame(demo, onToggleDemo) {
    Text(stringResource(R.string.mode_title), style = MaterialTheme.typography.headlineMedium)
    Spacer(Modifier.padding(12.dp))
    BigButton(stringResource(R.string.mode_give), onGive, Modifier.heightIn(min = 120.dp))
    BigButton(
        stringResource(R.string.mode_receive), onReceive, Modifier.heightIn(min = 120.dp),
        color = MaterialTheme.colorScheme.secondary,
    )
    Text(stringResource(R.string.mode_hint), style = MaterialTheme.typography.bodyMedium)
}

/**
 * Premier écran de l'app : les règles à accepter avant de donner ou de recevoir.
 * Les règles défilent dans un cadre ; le lien, le bouton et la mention restent toujours visibles.
 */
@Composable
fun TermsScreen(demo: Boolean, onToggleDemo: () -> Unit, onReadFull: () -> Unit, onAccept: () -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        AppHeader(demo, onToggleDemo)
        Column(
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.terms_pitch), style = MaterialTheme.typography.headlineSmall)
            Text(stringResource(R.string.terms_title), style = MaterialTheme.typography.titleMedium)
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(16.dp))
                    .padding(horizontal = 16.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(stringResource(R.string.terms_intro), style = MaterialTheme.typography.bodyMedium)
                listOf(
                    // Ordre choisi par Jérôme (15 déc. 2026) : âge, argent, masquer, contenu du profil, sanction.
                    R.string.terms_rule_1, R.string.terms_rule_5, R.string.terms_rule_3,
                    R.string.terms_rule_2, R.string.terms_rule_4,
                ).forEach { Text("• " + stringResource(it), style = MaterialTheme.typography.bodyMedium) }
            }
            Text(
                stringResource(R.string.terms_read_full),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.primary,
                textDecoration = TextDecoration.Underline,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onReadFull() }
                    .padding(vertical = 6.dp),
            )
            BigButton(stringResource(R.string.terms_accept), onAccept)
            Text(
                stringResource(R.string.terms_accept_note),
                style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
fun ReceiverIntroScreen(demo: Boolean, onToggleDemo: () -> Unit, onNext: () -> Unit, onBack: () -> Unit) =
    ScreenFrame(demo, onToggleDemo) {
        Text(stringResource(R.string.intro_title), style = MaterialTheme.typography.headlineMedium)
        listOf(R.string.intro_1, R.string.intro_2, R.string.intro_3).forEach {
            Text(stringResource(it), style = MaterialTheme.typography.bodyLarge)
        }
        BigButton(stringResource(R.string.start), onNext)
        SecondaryButton(stringResource(R.string.back), onBack)
    }

@Composable
fun ReceiverProfileScreen(
    initialName: String,
    initialLink: String,
    initialThanks: String,
    photo: File,
    photoVersion: Int,
    avatarSeed: Int,
    demo: Boolean,
    onToggleDemo: () -> Unit,
    onPickPhoto: () -> Unit,
    onRemovePhoto: () -> Unit,
    onTestLink: (String) -> Unit,
    onTerms: () -> Unit,
    onSave: (name: String, link: String, thanks: String) -> Unit,
    onBack: () -> Unit,
) = ScreenFrame(demo, onToggleDemo) {
    var name by rememberSaveable { mutableStateOf(initialName) }
    var link by rememberSaveable { mutableStateOf(initialLink) }
    var thanks by rememberSaveable { mutableStateOf(initialThanks.ifEmpty { "" }) }
    val linkOk = LydiaLink.looksValid(link)

    Text(stringResource(R.string.profile_title), style = MaterialTheme.typography.headlineMedium)

    Row(verticalAlignment = Alignment.CenterVertically) {
        // Toucher la photo ouvre directement le choix d'une nouvelle photo.
        ProfilePicture(
            photo, seed = avatarSeed, size = 110.dp, version = photoVersion,
            modifier = Modifier
                .clip(androidx.compose.foundation.shape.CircleShape)
                .clickable(onClickLabel = stringResource(R.string.home_change_photo)) { onPickPhoto() },
        )
        Spacer(Modifier.width(16.dp))
        Column {
            TextButton(onClick = onPickPhoto) {
                Text(stringResource(R.string.profile_photo_pick), style = MaterialTheme.typography.bodyLarge)
            }
            if (photo.exists()) TextButton(onClick = onRemovePhoto) {
                Text(stringResource(R.string.profile_photo_remove), style = MaterialTheme.typography.bodyMedium)
            }
            Text(stringResource(R.string.profile_photo_optional), style = MaterialTheme.typography.bodyMedium)
        }
    }

    OutlinedTextField(
        value = name, onValueChange = { name = it.take(30) },
        label = { Text(stringResource(R.string.profile_name)) },
        singleLine = true, textStyle = MaterialTheme.typography.bodyLarge,
        modifier = Modifier.fillMaxWidth(),
    )
    OutlinedTextField(
        value = link, onValueChange = { link = it.trim() },
        label = { Text(stringResource(R.string.profile_link)) },
        placeholder = { Text("https://pay.lydia.me/l?t=…") },
        singleLine = true, textStyle = MaterialTheme.typography.bodyMedium,
        isError = link.isNotEmpty() && !linkOk,
        supportingText = {
            Text(stringResource(if (link.isNotEmpty() && !linkOk) R.string.profile_link_invalid else R.string.profile_link_help))
        },
        modifier = Modifier.fillMaxWidth(),
    )
    if (linkOk) SecondaryButton(stringResource(R.string.profile_link_test), { onTestLink(link) })
    OutlinedTextField(
        value = thanks, onValueChange = { thanks = it.take(140) },
        label = { Text(stringResource(R.string.profile_thanks)) },
        placeholder = { Text(stringResource(R.string.profile_thanks_placeholder)) },
        textStyle = MaterialTheme.typography.bodyLarge, minLines = 2,
        modifier = Modifier.fillMaxWidth(),
    )
    // Rappel court : les mots « respecter les règles d'AirGive » sont le lien vers les conditions.
    val rulesBefore = stringResource(R.string.profile_rules_before)
    val rulesLink = stringResource(R.string.profile_rules_link)
    val linkColor = MaterialTheme.colorScheme.primary
    Text(
        buildAnnotatedString {
            append(rulesBefore)
            withLink(
                LinkAnnotation.Clickable(
                    "conditions",
                    TextLinkStyles(SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline)),
                ) { onTerms() },
            ) { append(rulesLink) }
            append(".")
        },
        style = MaterialTheme.typography.bodyMedium,
    )
    BigButton(
        stringResource(R.string.save),
        { onSave(name.trim(), link.trim(), thanks.trim()) },
        enabled = name.isNotBlank() && linkOk,
    )
    SecondaryButton(stringResource(R.string.back), onBack)
}

/** Accueil du receveur : chaque écran explique une autorisation, et son bouton la demande aussitôt. */
@Composable
fun ReceiverPermissionScreen(
    index: Int,
    demo: Boolean,
    onToggleDemo: () -> Unit,
    onNext: () -> Unit,
    onSkip: () -> Unit,
    onBack: () -> Unit,
) = ScreenFrame(demo, onToggleDemo) {
    val (title, body) = when (index) {
        0 -> R.string.perm_visible_title to R.string.perm_visible_body
        1 -> R.string.perm_bt_title to R.string.perm_bt_body
        else -> R.string.perm_notif_title to R.string.perm_notif_body
    }
    Text(stringResource(R.string.perm_step, index + 1, 3), style = MaterialTheme.typography.bodyMedium)
    Text(stringResource(title), style = MaterialTheme.typography.headlineMedium)
    Text(stringResource(body), style = MaterialTheme.typography.bodyLarge)
    BigButton(stringResource(if (index == 2) R.string.ask_open_settings else R.string.ask_allow), onNext)
    if (index == 2) {
        // Seule étape facultative, et la seule qui passe par les réglages du téléphone.
        Text(stringResource(R.string.ask_lydia_restricted), style = MaterialTheme.typography.bodyMedium)
        SecondaryButton(stringResource(R.string.ask_later), onSkip)
    }
    SecondaryButton(stringResource(R.string.back), onBack)
}

@Composable
fun ReceiverHomeScreen(
    name: String,
    photo: File,
    photoVersion: Int,
    avatarSeed: Int,
    visible: Boolean,
    problem: Boolean,
    beaconMessage: Int,
    receivedToday: app.airgive.data.Store.Today,
    receivedLabel: Int,
    lydiaAccess: Boolean,
    demo: Boolean,
    onToggleDemo: () -> Unit,
    onToggleVisible: () -> Unit,
    onSimulateDonation: () -> Unit,
    onHistory: () -> Unit,
    onProfile: () -> Unit,
    onEnableLydia: () -> Unit,
    onSettings: () -> Unit,
    onFaq: () -> Unit,
) = ScreenFrame(demo, onToggleDemo) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        ProfilePicture(photo, seed = avatarSeed, size = 72.dp, version = photoVersion)
        Spacer(Modifier.width(16.dp))
        Text(stringResource(R.string.home_hello, name), style = MaterialTheme.typography.headlineMedium)
    }

    // Gros interrupteur Visible / Invisible : toute la zone est cliquable.
    // Visible voulu mais impossible (Bluetooth coupé…) : bloc rouge, on dit clairement « invisible ».
    val blocked = visible && problem
    val bg = when {
        blocked -> colorResource(R.color.error)
        visible -> colorResource(R.color.success)
        else -> colorResource(R.color.invisible)
    }
    Column(
        Modifier
            .fillMaxWidth()
            .background(bg, RoundedCornerShape(24.dp))
            .clickable { onToggleVisible() }
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            stringResource(if (blocked) R.string.home_problem else if (visible) R.string.home_visible else R.string.home_invisible),
            style = MaterialTheme.typography.displaySmall, color = Color.White,
        )
        Switch(checked = visible, onCheckedChange = { onToggleVisible() })
        if (!blocked) Text(
            stringResource(if (visible) R.string.home_visible_hint else R.string.home_invisible_hint),
            style = MaterialTheme.typography.bodyLarge, color = Color.White, textAlign = TextAlign.Center,
        )
        Text(
            stringResource(beaconMessage),
            style = if (blocked) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium,
            color = Color.White, textAlign = TextAlign.Center,
        )
    }

    Column(
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(20.dp))
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(stringResource(receivedLabel), style = MaterialTheme.typography.titleLarge)
        Text("${receivedToday.count}", style = MaterialTheme.typography.displaySmall)
        if (receivedToday.cents > 0) {
            Text(stringResource(R.string.home_total, euros(receivedToday.cents)), style = MaterialTheme.typography.bodyLarge)
        }
        if (lydiaAccess) {
            Text(
                stringResource(R.string.home_confirm_on),
                style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center,
            )
        } else {
            // Alerte bien visible : sans cet accès, ni compteur ni confirmation pour les donneurs.
            Text(
                stringResource(R.string.home_confirm_off),
                style = MaterialTheme.typography.titleMedium, color = Color.Black, textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colorResource(R.color.demo), RoundedCornerShape(16.dp))
                    .padding(16.dp),
            )
            BigButton(stringResource(R.string.home_enable_lydia), onEnableLydia)
        }
        if (demo) TextButton(onClick = onSimulateDonation) {
            Text(stringResource(R.string.home_simulate_donation), style = MaterialTheme.typography.bodyMedium)
        }
    }

    SecondaryButton(stringResource(R.string.history_received_title), onHistory)
    // Profil, paramètres et questions fréquentes sont dans le menu du bandeau.
}
