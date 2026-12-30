package app.airgive.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.offset
import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.colorResource
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.OutlinedTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import app.airgive.data.LydiaLink
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.airgive.R
import app.airgive.data.NearbyReceiver

val AMOUNTS_CENTS = listOf(100, 200, 500)
/** Durée minimale de l'indicateur de recherche après « Rechercher à nouveau ». */
const val SEARCH_FEEDBACK_MS = 1000L
const val DEFAULT_AMOUNT_CENTS = 200

fun euros(cents: Int): String =
    if (cents % 100 == 0) "${cents / 100} €" else String.format(java.util.Locale.FRANCE, "%.2f €", cents / 100.0)

@Composable
fun DonorListScreen(
    receivers: List<NearbyReceiver>,
    problem: Int?,
    demo: Boolean,
    onToggleDemo: () -> Unit,
    summary: String?,
    onFixProblem: () -> Unit,
    onSelect: (NearbyReceiver) -> Unit,
    onRefresh: () -> Unit,
    onSettings: () -> Unit,
    onFaq: () -> Unit,
    onHistory: () -> Unit,
    favoriteLinks: Set<String> = emptySet(),
    crossedCount: Int = 0,
    favoritesCount: Int = 0,
    onCrossed: () -> Unit = {},
    onFavorites: () -> Unit = {},
    crossedPreview: List<NearbyReceiver> = emptyList(),
    favoritesPreview: List<NearbyReceiver> = emptyList(),
    trial: Boolean = false,
    tapHint: Boolean = false,
    showTrialButton: Boolean = false,
    onTrial: () -> Unit = {},
) = ScreenFrame(demo, onToggleDemo) {
    // « Rechercher à nouveau » : la recherche s'affiche au moins une seconde, pour que l'appui se voie.
    var searching by remember { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(searching) {
        if (searching) {
            kotlinx.coroutines.delay(SEARCH_FEEDBACK_MS)
            searching = false
        }
    }
    val search = { if (!searching) { searching = true; onRefresh() } }
    val canSearch = !demo && !trial
    if (summary != null) {
        Text(
            summary,
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(16.dp))
                .padding(14.dp),
        )
    }
    Text(stringResource(R.string.donor_list_title), style = MaterialTheme.typography.headlineMedium)
    if (problem != null) {
        Text(stringResource(problem), style = MaterialTheme.typography.bodyLarge)
        if (problem == R.string.scan_need_permission) {
            Text(stringResource(R.string.scan_need_permission_detail), style = MaterialTheme.typography.bodyMedium)
        }
        if (problem == R.string.scan_need_permission || problem == R.string.scan_bt_off ||
            problem == R.string.scan_failed || problem == R.string.scan_too_often
        ) {
            BigButton(
                stringResource(
                    when (problem) {
                        R.string.scan_need_permission -> R.string.ask_allow
                        R.string.scan_bt_off -> R.string.scan_open_bt
                        else -> R.string.scan_retry
                    }
                ),
                onFixProblem,
            )
        }
    }
    // Sans l'autorisation Bluetooth, l'app ne peut pas chercher : on n'affiche que la demande d'autorisation.
    val blocked = problem == R.string.scan_need_permission
    if (blocked) {
        return@ScreenFrame
    }
    if (searching) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(vertical = 40.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            androidx.compose.material3.CircularProgressIndicator(
                modifier = Modifier.size(48.dp),
                color = MaterialTheme.colorScheme.primary,
                strokeWidth = 5.dp,
            )
            Text(stringResource(R.string.donor_searching), style = MaterialTheme.typography.titleLarge)
        }
        if (canSearch) BigButton(stringResource(R.string.donor_refresh), {}, enabled = false)
    } else if (receivers.isEmpty()) {
        Text(
            stringResource(R.string.donor_empty),
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 48.dp),
        )
        if (canSearch) BigButton(stringResource(R.string.donor_refresh), search)
    } else {
        receivers.forEach { r ->
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .pressClickable { onSelect(r) },
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            ) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    PersonPicture(r, 120.dp)
                    Spacer(Modifier.width(20.dp))
                    Column {
                        Text(
                            if (r.lydiaLink.trim() in favoriteLinks) stringResource(R.string.favorite_mark, r.name) else r.name,
                            style = MaterialTheme.typography.headlineMedium,
                        )
                        Text(stringResource(r.proximity.label), style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        }
    }
    // Première démo : flèche qui bouge sous le profil, pour montrer qu'il faut le toucher.
    if (tapHint && !searching && receivers.isNotEmpty()) TapHint()
    if (canSearch && !searching && receivers.isNotEmpty()) SecondaryButton(stringResource(R.string.donor_refresh), search)
    // Donner après coup : boutons discrets, affichés seulement s'il y a quelqu'un, avec leurs miniatures.
    if (crossedCount > 0) PeopleButton(stringResource(R.string.crossed_button, crossedCount), crossedPreview, onCrossed)
    if (favoritesCount > 0) PeopleButton(stringResource(R.string.favorites_button, favoritesCount), favoritesPreview, onFavorites)
    SecondaryButton(stringResource(R.string.history_given_title), onHistory)
    // Nouveau donneur : la démo est proposée en bas de la liste. Elle reste ensuite dans le menu.
    if (showTrialButton) {
        val press = rememberPress()
        OutlinedButton(
            onClick = onTrial,
            interactionSource = press,
            modifier = Modifier
                .pressScale(press)
                .fillMaxWidth()
                .heightIn(min = 60.dp),
            shape = RoundedCornerShape(16.dp),
            border = androidx.compose.foundation.BorderStroke(2.dp, colorResource(R.color.trial)),
        ) {
            Text(
                stringResource(R.string.trial_button), style = MaterialTheme.typography.bodyLarge,
                color = colorResource(R.color.trial), textAlign = TextAlign.Center,
            )
        }
    }
    // Paramètres et questions fréquentes sont dans le menu du bandeau.
}

/** Liste de personnes qui ne sont plus forcément à côté : « Croisés récemment » ou « Mes favoris ». */
@Composable
fun DonorPeopleScreen(
    title: String,
    note: String,
    emptyText: String,
    people: List<NearbyReceiver>,
    demo: Boolean,
    onToggleDemo: () -> Unit,
    onSelect: (NearbyReceiver) -> Unit,
    onBack: () -> Unit,
) = ScreenFrame(demo, onToggleDemo) {
    Text(title, style = MaterialTheme.typography.headlineMedium)
    if (people.isEmpty()) Text(emptyText, style = MaterialTheme.typography.bodyLarge)
    people.forEach { r ->
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .pressClickable { onSelect(r) },
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        ) {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                PersonPicture(r, 88.dp)
                Spacer(Modifier.width(20.dp))
                Column {
                    Text(r.name, style = MaterialTheme.typography.headlineSmall)
                    Text(r.subtitle ?: stringResource(r.proximity.label), style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
    }
    Text(note, style = MaterialTheme.typography.bodyMedium)
    SecondaryButton(stringResource(R.string.back), onBack)
}

@Composable
fun DonorDetailScreen(
    receiver: NearbyReceiver,
    amountCents: Int,
    donorPaysFees: Boolean,
    feesChosen: Boolean,
    email: String,
    demo: Boolean,
    onToggleDemo: () -> Unit,
    onAmount: (Int) -> Unit,
    onChooseFees: (Boolean) -> Unit,
    onEmail: (String) -> Unit,
    onGive: () -> Unit,
    onHide: () -> Unit,
    onReport: () -> Unit,
    onBack: () -> Unit,
    isFavorite: Boolean = false,
    onToggleFavorite: () -> Unit = {},
) = ScreenFrame(demo, onToggleDemo) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        PersonPicture(receiver, 200.dp)
        Spacer(Modifier.padding(6.dp))
        Text(receiver.name, style = MaterialTheme.typography.displaySmall)
        Text(receiver.subtitle ?: stringResource(receiver.proximity.label), style = MaterialTheme.typography.bodyLarge)
        TextButton(onClick = onToggleFavorite) {
            Text(
                stringResource(if (isFavorite) R.string.favorite_remove else R.string.favorite_add),
                style = MaterialTheme.typography.bodyLarge,
            )
        }
    }
    Text(stringResource(R.string.donor_amount), style = MaterialTheme.typography.titleLarge)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        AMOUNTS_CENTS.forEach { cents ->
            val selected = cents == amountCents
            val press = rememberPress()
            val mod = Modifier
                .weight(1f)
                .pressScale(press)
                .heightIn(min = 72.dp)
            if (selected) {
                Button(
                    onClick = { onAmount(cents) }, modifier = mod, shape = RoundedCornerShape(16.dp), interactionSource = press,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                ) { Text(euros(cents), style = MaterialTheme.typography.headlineMedium) }
            } else {
                OutlinedButton(onClick = { onAmount(cents) }, modifier = mod, shape = RoundedCornerShape(16.dp), interactionSource = press) {
                    Text(euros(cents), style = MaterialTheme.typography.headlineMedium)
                }
            }
        }
    }
    if (LocalTrialExit.current != null && app.airgive.data.Trial.isTrial(receiver.id)) {
        // Démo : le lien Lydia est réel. On le redit juste avant le bouton « Donner ».
        Text(
            stringResource(R.string.trial_detail_warning),
            style = MaterialTheme.typography.titleMedium,
            color = Color.White,
            modifier = Modifier
                .fillMaxWidth()
                .background(colorResource(R.color.trial), RoundedCornerShape(16.dp))
                .padding(16.dp),
        )
    } else if (receiver.subtitle != null) {
        // Personne qui n'est plus à côté (croisée ou favorite) : pas de confirmation automatique possible.
        Text(stringResource(R.string.remote_give_note, receiver.name), style = MaterialTheme.typography.bodyLarge)
    } else if (receiver.confirms == false) {
        // Avant de donner : ce receveur ne pourra pas confirmer le don.
        Text(
            stringResource(R.string.donor_no_confirm, receiver.name),
            style = MaterialTheme.typography.titleMedium,
            color = Color.Black,
            modifier = Modifier
                .fillMaxWidth()
                .background(colorResource(R.color.demo), RoundedCornerShape(16.dp))
                .padding(16.dp),
        )
    }
    // Premier don : le bouton est toujours actif. S'il manque le choix des frais ou l'email,
    // un volet s'ouvre au moment de l'appui, pose ces questions puis enchaîne sur le don.
    var setup by remember { mutableStateOf(false) }
    val ready = feesChosen && LydiaLink.looksLikeEmail(email)
    BigButton(
        stringResource(R.string.donor_give, euros(amountCents)),
        { if (ready) onGive() else setup = true },
        color = MaterialTheme.colorScheme.secondary,
    )
    if (feesChosen) {
        Text(
            stringResource(if (donorPaysFees) R.string.donor_fees_on else R.string.donor_fees_off, receiver.name),
            style = MaterialTheme.typography.bodyMedium,
        )
    }
    if (setup) {
        FirstGiftSheet(
            receiverName = receiver.name,
            amountCents = amountCents,
            askFees = !feesChosen,
            initialPays = if (feesChosen) donorPaysFees else null,
            askEmail = !LydiaLink.looksLikeEmail(email),
            initialEmail = email,
            onDismiss = { setup = false },
            onConfirm = { pays, mail ->
                setup = false
                if (pays != null) onChooseFees(pays)
                if (mail != null) onEmail(mail)
                onGive()
            },
        )
    }
    Text(
        stringResource(R.string.donor_give_note, receiver.name),
        style = MaterialTheme.typography.bodyMedium,
    )
    Text(
        stringResource(R.string.donor_privacy_note, receiver.name),
        style = MaterialTheme.typography.bodyLarge,
    )
    SecondaryButton(stringResource(R.string.back), onBack)

    // Modération : chacun peut masquer une personne ou la signaler à l'éditeur.
    var confirm by remember { mutableStateOf<String?>(null) }
    HorizontalDivider()
    Text(stringResource(R.string.moderation_title), style = MaterialTheme.typography.titleMedium)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        val pressHide = rememberPress()
        OutlinedButton(onClick = { confirm = "hide" }, modifier = Modifier.weight(1f).pressScale(pressHide).heightIn(min = 56.dp), shape = RoundedCornerShape(16.dp), interactionSource = pressHide) {
            Text(stringResource(R.string.hide_button), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
        }
        val pressReport = rememberPress()
        OutlinedButton(onClick = { confirm = "report" }, modifier = Modifier.weight(1f).pressScale(pressReport).heightIn(min = 56.dp), shape = RoundedCornerShape(16.dp), interactionSource = pressReport) {
            Text(
                stringResource(R.string.report_button), style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center,
            )
        }
    }
    confirm?.let { what ->
        val report = what == "report"
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text(stringResource(if (report) R.string.report_confirm_title else R.string.hide_confirm_title, receiver.name)) },
            text = { Text(stringResource(if (report) R.string.report_confirm_body else R.string.hide_confirm_body, receiver.name)) },
            confirmButton = {
                TextButton(onClick = { confirm = null; if (report) onReport() else onHide() }) {
                    Text(stringResource(if (report) R.string.report_button_short else R.string.hide_button_short))
                }
            },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text(stringResource(R.string.back)) } },
        )
    }
}

@Composable
fun ThanksScreen(
    receiver: NearbyReceiver,
    amountCents: Int,
    demo: Boolean,
    onToggleDemo: () -> Unit,
    autoConfirmed: Boolean,
    canAutoConfirm: Boolean,
    onAnswer: (Boolean) -> Unit,
    onDone: () -> Unit,
    isFavorite: Boolean = true,
    onAddFavorite: () -> Unit = {},
) = ScreenFrame(demo, onToggleDemo) {
    // On ne remercie qu'après confirmation : par le téléphone du receveur, ou à défaut par un « Oui ».
    var declared by remember { mutableStateOf(false) }
    val confirmed = declared || autoConfirmed
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        PersonPicture(receiver, 160.dp)
        Spacer(Modifier.padding(6.dp))
        if (confirmed) {
            Text(stringResource(R.string.thanks_title), style = MaterialTheme.typography.displaySmall)
            Text(
                "« ${receiver.thanks.ifBlank { stringResource(R.string.default_thanks) }} »",
                style = MaterialTheme.typography.titleLarge,
                textAlign = TextAlign.Center,
            )
            Text("— ${receiver.name}", style = MaterialTheme.typography.bodyLarge)
        } else {
            Text(receiver.name, style = MaterialTheme.typography.headlineMedium)
        }
    }
    Spacer(Modifier.padding(8.dp))
    if (confirmed) {
        if (autoConfirmed) {
            Text(
                stringResource(R.string.thanks_auto_confirmed, receiver.name),
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        BigButton(stringResource(R.string.thanks_done), onDone)
        // Moment naturel pour proposer le favori : on vient de donner à cette personne.
        if (!isFavorite) SecondaryButton(stringResource(R.string.favorite_add_name, receiver.name), onAddFavorite)
    } else {
        if (canAutoConfirm) {
            Text(
                stringResource(R.string.thanks_waiting),
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Text(
            stringResource(R.string.thanks_question, euros(amountCents)),
            style = MaterialTheme.typography.headlineMedium,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            BigButton(stringResource(R.string.yes), { onAnswer(true); declared = true }, Modifier.weight(1f), color = MaterialTheme.colorScheme.secondary)
            BigButton(stringResource(R.string.no), { onAnswer(false) }, Modifier.weight(1f), color = MaterialTheme.colorScheme.error)
        }
    }
}

/**
 * Volet du premier don : ne pose que les questions qui manquent (frais, email), puis lance le don.
 * Rien n'est enregistré si on le ferme sans valider.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FirstGiftSheet(
    receiverName: String,
    amountCents: Int,
    askFees: Boolean,
    initialPays: Boolean?,
    askEmail: Boolean,
    initialEmail: String,
    onDismiss: () -> Unit,
    onConfirm: (pays: Boolean?, email: String?) -> Unit,
) {
    var pays by remember { mutableStateOf(initialPays) }
    var mail by remember { mutableStateOf(initialEmail) }
    val emailOk = LydiaLink.looksLikeEmail(mail)
    val both = askFees && askEmail
    // Deux réglages : présentés l'un après l'autre (choisir les frais passe à l'email), pour rester simple.
    var step by remember { mutableStateOf(if (askFees) 0 else 1) }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        contentWindowInsets = { WindowInsets(0) },
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                stringResource(if (both) R.string.first_gift_title_two else R.string.first_gift_title_one),
                style = MaterialTheme.typography.headlineSmall,
            )
            Text(
                stringResource(if (both) R.string.first_gift_once_two else R.string.first_gift_once),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.primary,
            )
            if (both) {
                Text(
                    stringResource(R.string.first_gift_step, step + 1),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (step == 0) {
                Text(stringResource(R.string.fees_question), style = MaterialTheme.typography.titleLarge)
                Text(stringResource(R.string.first_gift_fees_hint), style = MaterialTheme.typography.bodyMedium)
                listOf(
                    true to stringResource(R.string.first_gift_fees_me, receiverName, euros(amountCents)),
                    false to stringResource(R.string.fees_choice_deducted),
                ).forEach { (value, label) ->
                    val press = rememberPress()
                    val mod = Modifier
                        .pressScale(press)
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                    val choose = { pays = value; if (askEmail) step = 1 }
                    if (pays == value) {
                        Button(onClick = choose, modifier = mod, shape = RoundedCornerShape(16.dp), interactionSource = press) {
                            Text("✓ $label", style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
                        }
                    } else {
                        OutlinedButton(onClick = choose, modifier = mod, shape = RoundedCornerShape(16.dp), interactionSource = press) {
                            Text(label, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
                        }
                    }
                }
            } else {
                Text(stringResource(R.string.first_gift_email), style = MaterialTheme.typography.titleLarge)
                OutlinedTextField(
                    value = mail,
                    onValueChange = { mail = it.trim().take(120) },
                    label = { Text(stringResource(R.string.first_gift_email_label)) },
                    singleLine = true,
                    isError = mail.isNotEmpty() && !emailOk,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    textStyle = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(stringResource(R.string.first_gift_email_why, receiverName), style = MaterialTheme.typography.bodyMedium)
            }
            // Le don part depuis le dernier réglage (l'email s'il est demandé, sinon les frais).
            if (step == 1 || !askEmail) {
                val ok = (!askFees || pays != null) && (!askEmail || emailOk)
                BigButton(
                    stringResource(R.string.first_gift_go, euros(amountCents)),
                    { onConfirm(if (askFees) pays else null, if (askEmail) mail.trim() else null) },
                    enabled = ok,
                    color = MaterialTheme.colorScheme.secondary,
                )
            }
            if (both && step == 1) {
                TextButton(onClick = { step = 0 }) {
                    Text(stringResource(R.string.first_gift_back), style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
    }
}

/** Flèche animée qui monte et descend vers le profil, avec « Touchez le profil pour faire un don ». */
@Composable
private fun TapHint() {
    val bounce = androidx.compose.animation.core.rememberInfiniteTransition(label = "fleche")
    val offset by bounce.animateFloat(
        initialValue = 0f,
        targetValue = -14f,
        animationSpec = androidx.compose.animation.core.infiniteRepeatable(
            androidx.compose.animation.core.tween<Float>(500),
            androidx.compose.animation.core.RepeatMode.Reverse,
        ),
        label = "fleche",
    )
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            "👆",
            style = MaterialTheme.typography.displaySmall,
            modifier = Modifier.offset(y = offset.dp),
        )
        Text(
            stringResource(R.string.trial_tap_hint),
            style = MaterialTheme.typography.titleMedium,
            color = colorResource(R.color.trial),
            textAlign = TextAlign.Center,
        )
    }
}

/**
 * Fenêtre d'entrée de « Démo / Tester un don » : ce que fait la démo, et l'avertissement
 * qu'un paiement validé chez Lydia est un vrai don, définitif.
 */
@Composable
fun TrialIntroDialog(onStart: () -> Unit, onCancel: () -> Unit) {
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(stringResource(R.string.trial_intro_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.trial_intro_body), style = MaterialTheme.typography.bodyLarge)
                Text(
                    stringResource(R.string.trial_intro_warning),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        },
        confirmButton = { TextButton(onClick = onStart) { Text(stringResource(R.string.trial_intro_go)) } },
        dismissButton = { TextButton(onClick = onCancel) { Text(stringResource(R.string.trial_intro_cancel)) } },
    )
}
