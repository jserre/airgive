package app.airgive

import android.content.ActivityNotFoundException
import android.content.Intent
import android.provider.Settings
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.browser.customtabs.CustomTabColorSchemeParams
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.airgive.lydia.DonationNotifier
import app.airgive.data.BleCheck
import app.airgive.beacon.BeaconPermissions
import app.airgive.beacon.BeaconStatus
import app.airgive.beacon.BleReceiverSource
import app.airgive.beacon.ReceiverBeaconService
import app.airgive.data.DemoReceiverSource
import app.airgive.data.DonorMemory
import app.airgive.data.TrialReceiverSource
import app.airgive.ui.TrialIntroDialog
import app.airgive.beacon.PhotoFetcher
import app.airgive.ui.DonorPeopleScreen
import app.airgive.data.LydiaLink
import app.airgive.data.NearbyReceiver
import app.airgive.data.ReceiverSource
import app.airgive.data.Store
import app.airgive.ui.AirGiveTheme
import app.airgive.ui.DEFAULT_AMOUNT_CENTS
import app.airgive.ui.DonorDetailScreen
import app.airgive.ui.DonorListScreen
import app.airgive.ui.ModeChoiceScreen
import app.airgive.ui.ReceiverHomeScreen
import app.airgive.ui.ReceiverIntroScreen
import app.airgive.ui.ReceiverPermissionScreen
import app.airgive.ui.ReceiverProfileScreen
import app.airgive.ui.ThanksScreen
import app.airgive.ui.TermsScreen
import app.airgive.ui.HistoryLine
import app.airgive.ui.HistoryMonth
import app.airgive.ui.HistoryScreen
import app.airgive.ui.euros
import android.Manifest
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import app.airgive.ui.PermissionAskScreen
import app.airgive.ui.PermissionKind
import app.airgive.ui.LydiaLogScreen
import app.airgive.ui.DiagnosticScreen
import app.airgive.ui.SettingsScreen
import app.airgive.ui.FaqScreen
import app.airgive.data.Periods
import app.airgive.beacon.PhotoShare
import app.airgive.data.EventLog
import app.airgive.lydia.LydiaListenerService
import app.airgive.lydia.LydiaNotifications
import android.content.ComponentName
import android.os.Build

/** Les écrans de l'app. Navigation volontairement simple : un état, pas de bibliothèque. */
sealed interface Screen {
    data object Terms : Screen
    data object ModeChoice : Screen
    data object DonorList : Screen
    data class DonorDetail(val receiver: NearbyReceiver, val back: Screen = DonorList) : Screen
    /** « Croisés récemment » ([favorites] faux) ou « Mes favoris » ([favorites] vrai). */
    data class DonorPeople(val favorites: Boolean) : Screen
    data class Thanks(val receiver: NearbyReceiver, val amountCents: Int, val givenId: Long) : Screen
    data object DonorHistory : Screen
    data object ReceiverHistory : Screen
    data object ReceiverIntro : Screen
    data class ReceiverProfile(val onboarding: Boolean) : Screen
    data class ReceiverPermission(val index: Int) : Screen
    data object ReceiverHome : Screen
    data class PermissionAsk(val kind: PermissionKind) : Screen
    data object LydiaLog : Screen
    data class Settings(val back: Screen) : Screen
    data class Faq(val back: Screen) : Screen
    data class Diagnostic(val back: Screen) : Screen
}

class MainActivity : ComponentActivity() {

    private lateinit var store: Store
    private lateinit var memory: DonorMemory
    private var source: ReceiverSource? = null

    private var screen by mutableStateOf<Screen>(Screen.ModeChoice)
    private var demo by mutableStateOf(false)
    /** « Démo / Tester un don » : profil réel de Jérôme affiché à proximité (voir Trial). Non gardé à la fermeture. */
    private var trial by mutableStateOf(false)
    /** Fenêtre d'explication affichée avant d'entrer dans la démo. */
    private var trialIntro by mutableStateOf(false)
    /** Flèche animée « Touchez le profil », montrée à la première démo seulement. */
    private var trialHintSeen by mutableStateOf(false)
    /** « Partager AirGive » : écran de démarrage et QR code pour installer l'app. Un toucher le referme. */
    private var shareShown by mutableStateOf(false)
    private var receivers by mutableStateOf<List<NearbyReceiver>>(emptyList())
    private var sourceProblem by mutableStateOf<Int?>(null)
    private var amountCents by mutableIntStateOf(DEFAULT_AMOUNT_CENTS)
    private var donorPaysFees by mutableStateOf(true)
    private var feesChosen by mutableStateOf(false)
    private var donorEmail by mutableStateOf("")
    private var receivedToday by mutableStateOf(Store.Today(0, 0))
    private var receivedLabel by mutableIntStateOf(R.string.home_received_today)
    private var lydiaAccess by mutableStateOf(false)
    private var lydiaLog by mutableStateOf<List<String>>(emptyList())
    private var journal by mutableStateOf("")
    private var bleStatus by mutableIntStateOf(R.string.ble_unknown)
    private var photoVersion by mutableIntStateOf(0)
    private var history by mutableStateOf<List<HistoryMonth>>(emptyList())
    private var photoCount by mutableIntStateOf(0)
    private var hidden by mutableStateOf<Set<String>>(emptySet())
    /** Favoris et personnes croisées (sur ce téléphone uniquement, voir DonorMemory). */
    private var favorites by mutableStateOf<List<DonorMemory.Known>>(emptyList())
    private var crossed by mutableStateOf<List<DonorMemory.Known>>(emptyList())
    private var keepCrossed by mutableStateOf(true)
    private var listedInCrossed by mutableStateOf(true)
    private var coinsWhenSilent by mutableStateOf(true)
    private var coinsSound by mutableStateOf(true)

    /** Don en attente de confirmation par le téléphone du receveur (Bluetooth). */
    private var awaiting: Store.Given? = null
    private var confirmedGivenId by mutableStateOf<Long?>(null)


    /** Demande d'autorisations système, lancée après l'écran d'explication. */
    private var afterPermissions: (() -> Unit)? = null
    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            afterPermissions?.invoke()
            afterPermissions = null
        }

    /** Don en cours : on attend le retour du navigateur pour afficher « Merci ». */
    private var pendingThanks: Screen.Thanks? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Icônes de la barre d'état en blanc : elles sont posées sur le bandeau bleu.
        enableEdgeToEdge(statusBarStyle = androidx.activity.SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        store = Store(this)
        memory = DonorMemory(this)
        // Sécurité : on n'est visible qu'en mode receveur. Quitter ce mode coupe toujours la diffusion.
        if (store.mode != MODE_RECEIVE && store.visible) goInvisible()
        // À l'inverse : un receveur qui était visible le redevient à l'ouverture de l'app
        // quand la diffusion a été coupée sans qu'il le demande (mise à jour de l'app, par exemple).
        if (store.mode == MODE_RECEIVE && store.visible && !BeaconStatus.active && BeaconPermissions.canAdvertise(this)) {
            EventLog.log(this, "Receveur : diffusion relancée à l'ouverture de l'app")
            ReceiverBeaconService.start(this)
        }
        // MODE DÉMO caché : coupé par défaut, accessible depuis les Paramètres (7 touches sur la version, puis un code).
        demo = DEMO_AVAILABLE && store.demo
        donorEmail = store.donorEmail
        donorPaysFees = store.donorPaysFees
        feesChosen = store.feesChosen
        PhotoShare.purgeOld(this)
        // Reprend le dernier don non confirmé s'il est récent (app fermée entre-temps).
        awaiting = store.givenHistory().firstOrNull()?.takeIf {
            (it.status == Store.GIVEN_WAITING || it.status == Store.GIVEN_DECLARED) &&
                System.currentTimeMillis() - it.id < CONFIRM_WINDOW_MS
        }
        hidden = store.hiddenReceivers
        keepCrossed = memory.keepCrossed
        trialHintSeen = store.trialHintSeen
        listedInCrossed = store.listedInCrossed
        coinsWhenSilent = store.coinsWhenSilent
        coinsSound = store.coinsSound
        refreshMemory()
        // Les conditions d'utilisation doivent être acceptées avant tout autre écran.
        screen = if (store.termsAccepted < TERMS_VERSION) Screen.Terms else startScreen()
        setContent { AirGiveTheme { App() } }
    }

    private fun startScreen(): Screen = when (store.mode) {
        MODE_GIVE -> Screen.DonorList
        MODE_RECEIVE -> if (store.receiverOnboarded) Screen.ReceiverHome else Screen.ReceiverIntro
        else -> Screen.ModeChoice
    }

    /**
     * Relit favoris et croisés. Les personnes masquées n'y figurent pas, et les personnes fictives
     * du mode démo (identifiants « demo-… ») n'apparaissent qu'en mode démo.
     */
    private fun refreshMemory() {
        fun ok(k: DonorMemory.Known) = k.id !in hidden && k.id.startsWith("demo-") == demo
        favorites = memory.favorites.filter(::ok)
        crossed = memory.crossed.filter(::ok)
    }

    /** Fiche d'une personne gardée en mémoire : la version en direct si elle est à côté, sinon la version gardée. */
    private fun receiverOf(k: DonorMemory.Known, subtitle: String): NearbyReceiver =
        receivers.firstOrNull { it.lydiaLink.trim() == k.link }
            ?: k.toReceiver(
                subtitle,
                k.photoTag.takeIf { it.isNotBlank() }?.let { PhotoFetcher.cached(this, k.id, it)?.path },
            )

    private fun toggleFavorite(r: NearbyReceiver) {
        if (memory.isFavorite(r.lydiaLink)) {
            memory.removeFavorite(r.lydiaLink)
            Toast.makeText(this, getString(R.string.favorite_removed, r.name), Toast.LENGTH_SHORT).show()
            EventLog.log(this, "Donneur : favori retiré (${r.id})")
        } else {
            // Favori ajouté depuis une fiche gardée en mémoire : on garde l'empreinte de photo déjà connue.
            val tag = r.photoTag.ifBlank {
                (memory.favorites + memory.crossed).firstOrNull { it.link == r.lydiaLink.trim() }?.photoTag.orEmpty()
            }
            memory.addFavorite(r, tag)
            Toast.makeText(this, getString(R.string.favorite_added, r.name), Toast.LENGTH_SHORT).show()
            EventLog.log(this, "Donneur : favori ajouté (${r.id})")
        }
        refreshMemory()
    }

    /** Masquer une personne : elle n'apparaît plus dans la liste de ce téléphone. */
    private fun hide(receiver: NearbyReceiver) {
        hidden = hidden + receiver.id
        store.hiddenReceivers = hidden
        // Elle disparaît aussi des favoris et des croisés.
        memory.forget(receiver.id, receiver.lydiaLink)
        refreshMemory()
        EventLog.log(this, "Donneur : personne masquée (${receiver.id})")
    }

    /** Menu « Contact » : ouvre un e-mail vers l'éditeur, dans l'application d'e-mail du téléphone. */
    private fun contact() {
        val mail = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$REPORT_EMAIL"))
            .putExtra(Intent.EXTRA_EMAIL, arrayOf(REPORT_EMAIL))
            .putExtra(Intent.EXTRA_SUBJECT, getString(R.string.contact_mail_subject))
        try {
            startActivity(mail)
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(this, getString(R.string.report_no_mail, REPORT_EMAIL), Toast.LENGTH_LONG).show()
        }
    }

    /** Signaler : ouvre un e-mail déjà rempli vers l'éditeur, et masque la personne. */
    private fun report(receiver: NearbyReceiver) {
        val day = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.FRANCE).format(Date())
        val mail = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:"))
            .putExtra(Intent.EXTRA_EMAIL, arrayOf(REPORT_EMAIL))
            .putExtra(Intent.EXTRA_SUBJECT, getString(R.string.report_mail_subject))
            .putExtra(Intent.EXTRA_TEXT, getString(R.string.report_mail_body, receiver.name, receiver.id, day))
        try {
            startActivity(mail)
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(this, getString(R.string.report_no_mail, REPORT_EMAIL), Toast.LENGTH_LONG).show()
        }
        hide(receiver)
        EventLog.log(this, "Donneur : personne signalée (${receiver.id})")
    }

    override fun onResume() {
        super.onResume()
        restartSource()
        refreshReceiverInfo()
        // La liste des croisés s'efface d'elle-même après 48 h : on la relit au retour dans l'app.
        refreshMemory()
        bleStatus = BleCheck.advertisingStatus(this)
        requestConnectIfNeeded()
        pendingThanks?.let {
            screen = it
            pendingThanks = null
        }
    }

    override fun onPause() {
        super.onPause()
        source?.stop()
    }

    /** Le balayage Bluetooth ne tourne qu'en mode donneur, app ouverte. */
    private fun restartSource() {
        source?.stop()
        source = null
        receivers = emptyList()
        sourceProblem = null
        if (store.mode != MODE_GIVE) return
        source = when {
            trial -> TrialReceiverSource()
            demo -> DemoReceiverSource(getString(R.string.demo_lydia_link))
            else -> BleReceiverSource(this)
        }
        source?.start({
            receivers = it
            checkConfirmation(it)
            // Personnes croisées et favoris recroisés : gardés sur ce téléphone (voir DonorMemory).
            if (memory.noteSeen(it.filter { r -> r.id !in hidden })) refreshMemory()
        }, { sourceProblem = it })
    }

    /**
     * Sans serveur : le receveur émet en Bluetooth le numéro et le montant de son dernier don reçu.
     * Si ce numéro change et que le montant correspond, le don en attente est confirmé.
     */
    private fun checkConfirmation(list: List<NearbyReceiver>) {
        val g = awaiting ?: return
        if (System.currentTimeMillis() - g.id > CONFIRM_WINDOW_MS) { awaiting = null; return }
        val r = list.firstOrNull { it.id == g.receiverId } ?: return
        val seq = r.donationSeq ?: return
        val last = r.lastDonationCents ?: return
        if (g.seq < 0 || seq == g.seq) return
        // Lydia annonce le montant avec ou sans les frais (2,5 %, 0,10 € minimum) : on tolère cet écart.
        val margin = maxOf(10, g.cents * 3 / 100) + 1
        if (last < g.cents - margin || last > g.cents + margin) return
        awaiting = null
        store.updateGiven(g.id, Store.GIVEN_CONFIRMED)
        confirmedGivenId = g.id
        EventLog.log(this, "Donneur : don de ${g.cents} centimes à « ${g.name} » confirmé par son téléphone")
        notifyConfirmed(g)
    }

    private fun notifyConfirmed(g: Store.Given) {
        val text = getString(R.string.confirm_notif_text, euros(g.cents), g.name)
        Toast.makeText(this, text, Toast.LENGTH_LONG).show()
        DonationNotifier.notifyConfirmed(this, (g.id % 100_000).toInt() + 10, text)
    }

    private fun monthsOf(times: List<Long>): List<Pair<String, List<Int>>> {
        val fmt = SimpleDateFormat("MMMM yyyy", Locale.FRANCE)
        return times.withIndex().groupBy({ fmt.format(Date(it.value)) }, { it.index }).toList()
    }

    private fun showDonorHistory() {
        val all = store.givenHistory()
        val day = SimpleDateFormat("dd/MM HH:mm", Locale.FRANCE)
        history = monthsOf(all.map { it.id }).map { (label, idx) ->
            val items = idx.map { all[it] }
            val done = items.filter { it.status == Store.GIVEN_CONFIRMED || it.status == Store.GIVEN_DECLARED }
            HistoryMonth(
                label,
                getString(R.string.history_month_summary, done.size, euros(done.sumOf { it.cents })),
                items.map {
                    val status = getString(
                        when (it.status) {
                            Store.GIVEN_CONFIRMED -> R.string.history_confirmed
                            Store.GIVEN_DECLARED -> R.string.history_declared
                            Store.GIVEN_CANCELLED -> R.string.history_cancelled
                            else -> R.string.history_waiting
                        },
                    )
                    // Un don abandonné n'a rien coûté : on affiche 0 €, pas le montant choisi.
                    val shown = if (it.status == Store.GIVEN_CANCELLED) 0 else it.cents
                    HistoryLine("${day.format(Date(it.id))} · ${it.name}", euros(shown), status)
                },
            )
        }
        screen = Screen.DonorHistory
    }

    private fun showReceiverHistory() {
        val all = store.receivedHistory()
        val day = SimpleDateFormat("dd/MM HH:mm", Locale.FRANCE)
        history = monthsOf(all.map { it.time }).map { (label, idx) ->
            val items = idx.map { all[it] }
            HistoryMonth(
                label,
                getString(R.string.history_month_summary, items.size, euros(items.sumOf { it.cents })),
                items.map { HistoryLine(day.format(Date(it.time)), euros(it.cents), "") },
            )
        }
        screen = Screen.ReceiverHistory
    }

    /**
     * La photo du receveur passe par une courte connexion Bluetooth. Android range cette autorisation
     * dans le même groupe « Appareils à proximité » : si le groupe est déjà accordé, aucune fenêtre ne s'affiche.
     */
    private var askedConnect = false
    private fun requestConnectIfNeeded() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || askedConnect) return
        fun granted(p: String) = ContextCompat.checkSelfPermission(this, p) == PackageManager.PERMISSION_GRANTED
        if (granted(Manifest.permission.BLUETOOTH_CONNECT)) return
        if (!granted(Manifest.permission.BLUETOOTH_SCAN) && !granted(Manifest.permission.BLUETOOTH_ADVERTISE)) return
        askedConnect = true
        afterPermissions = { ReceiverBeaconService.refresh(this) }
        permissionLauncher.launch(arrayOf(Manifest.permission.BLUETOOTH_CONNECT))
    }

    private fun goVisible() {
        if (!BeaconPermissions.canAdvertise(this)) {
            // Écran d'explication d'abord, puis demande système (Bluetooth + notification).
            screen = Screen.PermissionAsk(PermissionKind.ADVERTISE)
            return
        }
        store.visible = true
        EventLog.log(this, "Receveur : devient visible (bouton)")
        ReceiverBeaconService.start(this)
    }

    private fun refreshReceiverInfo() {
        // Rien aujourd'hui : on montre la semaine, sinon le mois, sinon le mois dernier (jamais plus loin).
        val p = Periods()
        val all = store.receivedHistory()
        val steps = listOf(
            p.today to R.string.home_received_today,
            p.week to R.string.home_received_week,
            p.month to R.string.home_received_month,
        )
        var label = R.string.home_received_today
        var shown = store.receivedToday()
        if (shown.count == 0) {
            val hit = steps.drop(1).firstOrNull { (start, _) -> all.any { it.time >= start } }
            if (hit != null) {
                val items = all.filter { it.time >= hit.first }
                label = hit.second
                shown = Store.Today(items.size, items.sumOf { it.cents })
            } else {
                val items = all.filter { it.time >= p.lastMonth && it.time < p.month }
                if (items.isNotEmpty()) {
                    label = R.string.home_received_last_month
                    shown = Store.Today(items.size, items.sumOf { it.cents })
                }
            }
        }
        receivedLabel = label
        receivedToday = shown
        val access = LydiaNotifications.accessGranted(this)
        // L'accès vient de changer : le signal Bluetooth doit le dire aux donneurs.
        if (access != lydiaAccess) ReceiverBeaconService.refresh(this)
        lydiaAccess = access
        lydiaLog = store.lydiaRawLog()
    }

    private fun openNotificationAccessSettings() {
        val component = ComponentName(this, LydiaListenerService::class.java)
        val detail = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, component.flattenToString())
        } else null
        try {
            startActivity(detail ?: Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        } catch (e: ActivityNotFoundException) {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }
    }

    private fun openSettings(back: Screen) {
        photoCount = PhotoShare.cachedCount(this)
        refreshReceiverInfo()
        screen = Screen.Settings(back)
    }

    /** Choix « qui paie les frais Lydia » : demandé au premier don, mémorisé, modifiable dans les Paramètres. */
    private fun setFees(donorPays: Boolean) {
        donorPaysFees = donorPays
        feesChosen = true
        store.donorPaysFees = donorPays
        store.feesChosen = true
    }

    /** Accueil du receveur : chaque écran demande son autorisation, puis passe au suivant quelle que soit la réponse. */
    private fun onboardingStep(index: Int) {
        if (index >= 2) {
            // Accès aux notifications (pour Lydia) : se règle dans les réglages du téléphone. Au retour, on est sur l'accueil.
            store.receiverOnboarded = true
            screen = Screen.ReceiverHome
            openNotificationAccessSettings()
            return
        }
        val wanted = if (index == 0) {
            if (Build.VERSION.SDK_INT >= 33) listOf(Manifest.permission.POST_NOTIFICATIONS) else emptyList()
        } else {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                listOf(Manifest.permission.BLUETOOTH_ADVERTISE, Manifest.permission.BLUETOOTH_CONNECT)
            } else emptyList()
        }
        val missing = wanted.filter { ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED }
        val next = { screen = Screen.ReceiverPermission(index + 1) }
        if (missing.isEmpty()) next() else {
            afterPermissions = next
            permissionLauncher.launch(missing.toTypedArray())
        }
    }

    /** Phrase courte en haut de l'accueil donneur. Seuls les dons confirmés ou déclarés comptent. Null si jamais donné. */
    private fun donorSummary(): String? {
        val done = store.givenHistory().filter { it.status == Store.GIVEN_CONFIRMED || it.status == Store.GIVEN_DECLARED }
        val last = done.maxOfOrNull { it.id } ?: return null
        val p = Periods()
        fun sum(from: Long, to: Long = Long.MAX_VALUE) = euros(done.filter { it.id >= from && it.id < to }.sumOf { it.cents })
        val ago = p.monthsAgo(last)
        return when {
            last >= p.today -> getString(R.string.donor_sum_today, sum(p.today))
            last >= p.week -> getString(R.string.donor_sum_week, sum(p.week))
            last >= p.month -> getString(R.string.donor_sum_month, sum(p.month))
            last >= p.lastMonth -> getString(R.string.donor_sum_last_month, sum(p.lastMonth, p.month))
            ago <= 3 -> getString(
                R.string.donor_sum_months_ago,
                euros(done.filter { p.monthsAgo(it.id) == ago }.sumOf { it.cents }), ago,
            )
            ago < 18 -> getString(R.string.donor_sum_last_months, ago)
            else -> getString(R.string.donor_sum_last_years, (ago + 11) / 12)
        }
    }

    private fun goInvisible() {
        store.visible = false
        ReceiverBeaconService.stop(this)
    }

    private fun requestPermissions(kind: PermissionKind) {
        if (kind == PermissionKind.LYDIA_NOTIFICATIONS) {
            screen = Screen.ReceiverHome
            openNotificationAccessSettings()
            return
        }
        val perms = when (kind) {
            PermissionKind.ADVERTISE -> BeaconPermissions.missingForAdvertising(this)
            PermissionKind.SCAN -> {
                // En une fois : recherche Bluetooth, photo des personnes, et notification « don confirmé ».
                val extra = mutableListOf<String>()
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) extra += Manifest.permission.BLUETOOTH_CONNECT
                if (Build.VERSION.SDK_INT >= 33) extra += Manifest.permission.POST_NOTIFICATIONS
                store.askedDonorNotifications = true
                BleReceiverSource.requiredPermissions(this) +
                    extra.filter { ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED }
            }
            PermissionKind.LYDIA_NOTIFICATIONS -> emptyList()
        }
        afterPermissions = {
            when (kind) {
                PermissionKind.ADVERTISE -> {
                    screen = Screen.ReceiverHome
                    if (BeaconPermissions.canAdvertise(this)) goVisible()
                    else Toast.makeText(this, R.string.beacon_need_permission, Toast.LENGTH_LONG).show()
                }
                PermissionKind.SCAN -> {
                    screen = Screen.DonorList
                    restartSource()
                    // Refus définitif : le téléphone n'affiche plus sa fenêtre, on ouvre la fiche de l'app dans ses réglages.
                    val missing = BleReceiverSource.requiredPermissions(this)
                    if (missing.isNotEmpty() && missing.none { shouldShowRequestPermissionRationale(it) }) {
                        Toast.makeText(this, R.string.scan_open_settings, Toast.LENGTH_LONG).show()
                        runCatching {
                            startActivity(
                                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")),
                            )
                        }
                    }
                }
                PermissionKind.LYDIA_NOTIFICATIONS -> Unit
            }
        }
        if (perms.isEmpty()) {
            afterPermissions?.invoke(); afterPermissions = null
        } else {
            permissionLauncher.launch(perms.toTypedArray())
        }
    }

    /** Entrée dans « Démo / Tester un don », après la fenêtre d'explication. */
    private fun startTrial() {
        trialIntro = false
        store.trialSeen = true
        trial = true
        screen = Screen.DonorList
        restartSource()
        EventLog.log(this, "Donneur : démo « Tester un don » lancée")
    }

    /** Sortie de la démo (bandeau, croix ou menu). L'écran en cours reste affiché : un don commencé peut se terminer. */
    private fun stopTrial() {
        if (!trial) return
        trial = false
        restartSource()
        Toast.makeText(this, R.string.trial_ended, Toast.LENGTH_SHORT).show()
        EventLog.log(this, "Donneur : démo « Tester un don » quittée")
    }

    private fun toggleDemo() {
        if (!DEMO_AVAILABLE) return
        trial = false
        demo = !demo
        store.demo = demo
        restartSource()
        refreshMemory()
        Toast.makeText(this, if (demo) R.string.demo_on else R.string.demo_off, Toast.LENGTH_SHORT).show()
    }

    private fun openInCustomTab(url: String): Boolean = try {
        // Page ouverte PAR-DESSUS AirGive (onglet intégré du navigateur), en volet qui laisse voir l'app
        // derrière : le donneur ne quitte pas AirGive. Les navigateurs qui ne gèrent pas le volet
        // l'ouvrent en plein écran, toujours par-dessus l'app.
        val height = (resources.displayMetrics.heightPixels * 0.92f).toInt()
        CustomTabsIntent.Builder()
            .setShowTitle(true)
            .setDefaultColorSchemeParams(
                CustomTabColorSchemeParams.Builder()
                    .setToolbarColor(ContextCompat.getColor(this, R.color.brand))
                    .build(),
            )
            .setInitialActivityHeightPx(height, CustomTabsIntent.ACTIVITY_HEIGHT_FIXED)
            .setShareState(CustomTabsIntent.SHARE_STATE_OFF)
            .build()
            .intent
            .setData(Uri.parse(url))
            // Le volet n'est accordé par le navigateur que si la page est lancée « pour résultat ».
            .let { @Suppress("DEPRECATION") startActivityForResult(it, 41) }
        true
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(this, R.string.no_browser, Toast.LENGTH_LONG).show()
        false
    }

    private fun give(receiver: NearbyReceiver) {
        // Mode démo : personnes fictives, donc aucun paiement. On n'ouvre pas Lydia, rien n'est
        // enregistré dans l'historique, et l'écran de remerciement s'affiche comme si le don était confirmé.
        if (demo) {
            Toast.makeText(this, R.string.demo_no_payment, Toast.LENGTH_LONG).show()
            screen = Screen.Thanks(receiver, amountCents, DEMO_GIVEN_ID)
            return
        }
        // Première fois : on demande le droit d'afficher la notification « don confirmé », puis on continue.
        if (Build.VERSION.SDK_INT >= 33 && !store.askedDonorNotifications &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            store.askedDonorNotifications = true
            afterPermissions = { give(receiver) }
            permissionLauncher.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
            return
        }
        val url = LydiaLink.build(
            receiver.lydiaLink, amountCents, donorPaysFees,
            payerEmail = donorEmail.ifBlank { null },
        )
        store.logDonationIntent(receiver.name, amountCents, donorPaysFees)
        if (openInCustomTab(url)) {
            // Numéro du dernier don du receveur, relevé maintenant : s'il change ensuite, c'est confirmé.
            val seq = receivers.firstOrNull { it.id == receiver.id }?.donationSeq ?: receiver.donationSeq ?: -1
            val g = store.addGiven(receiver.id, receiver.name, amountCents, donorPaysFees, seq)
            awaiting = g
            pendingThanks = Screen.Thanks(receiver, amountCents, g.id)
        }
    }

    private fun parentOf(s: Screen): Screen? = when (s) {
        Screen.Terms, Screen.ModeChoice, Screen.DonorList, Screen.ReceiverHome -> null
        is Screen.DonorDetail -> s.back
        is Screen.Thanks, Screen.DonorHistory, is Screen.DonorPeople -> Screen.DonorList
        Screen.ReceiverHistory -> Screen.ReceiverHome
        Screen.ReceiverIntro -> Screen.ModeChoice
        is Screen.ReceiverProfile -> if (s.onboarding) Screen.ReceiverIntro else Screen.ReceiverHome
        is Screen.ReceiverPermission ->
            if (s.index == 0) Screen.ReceiverProfile(onboarding = true) else Screen.ReceiverPermission(s.index - 1)
        is Screen.PermissionAsk -> if (s.kind == PermissionKind.SCAN) Screen.DonorList else Screen.ReceiverHome
        Screen.LydiaLog -> Screen.Settings(Screen.ReceiverHome)
        is Screen.Settings -> s.back
        is Screen.Faq -> s.back
        is Screen.Diagnostic -> s.back
    }

    @Composable
    private fun App() {
        // Un don repéré dans une notification Lydia rafraîchit le compteur sans quitter l'écran.
        val lydiaVersion = LydiaNotifications.version
        androidx.compose.runtime.LaunchedEffect(lydiaVersion) { refreshReceiverInfo() }
        val pickPhoto = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            if (uri != null && store.savePhoto(uri)) {
                photoVersion++
                // La nouvelle photo doit partir dans le signal sans attendre l'enregistrement du profil.
                ReceiverBeaconService.refresh(this)
            }
        }
        val parent = parentOf(screen)
        BackHandler(enabled = parent != null && !shareShown) { parent?.let { screen = it } }
        BackHandler(enabled = shareShown) { shareShown = false }

        // Un appui sur le logo ramène à l'accueil du mode en cours (sans effet pendant l'accueil du receveur).
        val goHome: () -> Unit = {
            if (screen != Screen.Terms) when (store.mode) {
                MODE_GIVE -> screen = Screen.DonorList
                MODE_RECEIVE -> if (store.receiverOnboarded) screen = Screen.ReceiverHome
                else -> screen = Screen.ModeChoice
            }
        }
        // Menu du bandeau : seulement une fois l'accueil terminé, et pas pendant un don ou une demande d'autorisation.
        val home: Screen? = when {
            store.mode == MODE_GIVE -> Screen.DonorList
            store.mode == MODE_RECEIVE && store.receiverOnboarded -> Screen.ReceiverHome
            else -> null
        }
        val menuAllowed = when (val s = screen) {
            Screen.DonorList, Screen.DonorHistory, Screen.ReceiverHistory, Screen.ReceiverHome, is Screen.DonorPeople,
            is Screen.Settings, is Screen.Faq -> true
            is Screen.ReceiverProfile -> !s.onboarding
            else -> false
        }
        val menu: List<Pair<String, () -> Unit>> = if (home == null || !menuAllowed) emptyList() else buildList {
            if (home == Screen.ReceiverHome) add(getString(R.string.home_profile) to { screen = Screen.ReceiverProfile(onboarding = false) })
            add(getString(R.string.settings_title) to { openSettings(home) })
            add(getString(R.string.faq_title) to { screen = Screen.Faq(home) })
            add(getString(R.string.menu_privacy) to { openInCustomTab(PRIVACY_URL) })
            add(getString(R.string.menu_contact) to { contact() })
            add(getString(R.string.share_menu) to { shareShown = true })
            // Donneur : la démo « Tester un don » reste accessible ici (pas pendant le mode démo caché).
            if (home == Screen.DonorList && !demo) {
                if (trial) add(getString(R.string.trial_menu_quit) to { stopTrial() })
                else add(getString(R.string.trial_menu) to { trialIntro = true })
            }
        }
        androidx.compose.runtime.CompositionLocalProvider(
            app.airgive.ui.LocalGoHome provides goHome,
            app.airgive.ui.LocalMenu provides menu,
            app.airgive.ui.LocalTrialExit provides (if (trial) ({ stopTrial() }) else null),
        ) {
        // Démo « Tester un don » : liseré de couleur tout autour de l'écran, par-dessus le contenu.
        app.airgive.ui.WithOverlay(show = trial, overlay = { app.airgive.ui.TrialBorder() }) {
        // Lambda sans receveur : à l'intérieur, « this » reste l'activité.
        app.airgive.ui.WithOverlay(
            show = shareShown,
            overlay = { app.airgive.ui.ShareAirGiveOverlay(onClose = { shareShown = false }) },
        ) {
        when (val s = screen) {
            Screen.Terms -> TermsScreen(
                demo, ::toggleDemo,
                onReadFull = { openInCustomTab(TERMS_URL) },
                onAccept = { store.termsAccepted = TERMS_VERSION; screen = startScreen() },
            )

            Screen.ModeChoice -> ModeChoiceScreen(
                demo, ::toggleDemo,
                onGive = { goInvisible(); store.mode = MODE_GIVE; screen = Screen.DonorList; restartSource() },
                onReceive = {
                    store.mode = MODE_RECEIVE
                    restartSource()
                    screen = if (store.receiverOnboarded) Screen.ReceiverHome else Screen.ReceiverIntro
                },
            )

            Screen.DonorList -> DonorListScreen(
                receivers.filter { it.id !in hidden }, sourceProblem, demo, ::toggleDemo,
                summary = androidx.compose.runtime.remember(confirmedGivenId) { donorSummary() },
                onFixProblem = {
                    when (sourceProblem) {
                        // L'explication est déjà sur cet écran : on lance directement la demande du téléphone.
                        R.string.scan_need_permission -> requestPermissions(PermissionKind.SCAN)
                        R.string.scan_bt_off -> startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
                        else -> restartSource()
                    }
                },
                onSelect = {
                    if (trial && !trialHintSeen) { trialHintSeen = true; store.trialHintSeen = true }
                    amountCents = DEFAULT_AMOUNT_CENTS
                    screen = Screen.DonorDetail(it)
                },
                onRefresh = { EventLog.log(this, "Donneur : « Rechercher à nouveau » touché"); restartSource() },
                onSettings = { openSettings(Screen.DonorList) },
                onFaq = { screen = Screen.Faq(Screen.DonorList) },
                onHistory = ::showDonorHistory,
                favoriteLinks = favorites.map { it.link }.toSet(),
                // Les personnes à côté sont déjà dans la liste : on ne les compte pas deux fois.
                crossedCount = crossed.count { k -> receivers.none { it.lydiaLink.trim() == k.link } },
                favoritesCount = favorites.size,
                onCrossed = { refreshMemory(); screen = Screen.DonorPeople(favorites = false) },
                onFavorites = { refreshMemory(); screen = Screen.DonorPeople(favorites = true) },
                crossedPreview = crossed.filter { k -> receivers.none { it.lydiaLink.trim() == k.link } }
                    .take(2).map { receiverOf(it, "") },
                favoritesPreview = favorites.take(2).map { receiverOf(it, "") },
                trial = trial,
                tapHint = trial && !trialHintSeen,
                // Nouveau donneur (aucun don, démo jamais lancée) : bouton en bas de la liste.
                showTrialButton = !trial && !demo && !store.trialSeen &&
                    androidx.compose.runtime.remember(confirmedGivenId) { store.givenHistory().isEmpty() },
                onTrial = { trialIntro = true },
            )

            is Screen.DonorPeople -> {
                val people = if (s.favorites) {
                    favorites.sortedBy { it.name.lowercase() }.map { receiverOf(it, getString(R.string.favorite_subtitle)) }
                } else {
                    crossed.filter { k -> receivers.none { it.lydiaLink.trim() == k.link } }
                        .map { receiverOf(it, getString(MOMENTS[DonorMemory.momentOf(it.time)])) }
                }
                DonorPeopleScreen(
                    title = getString(if (s.favorites) R.string.favorites_title else R.string.crossed_title),
                    note = getString(if (s.favorites) R.string.favorites_note else R.string.crossed_note),
                    emptyText = getString(if (s.favorites) R.string.favorites_empty else R.string.crossed_empty),
                    people = people, demo = demo, onToggleDemo = ::toggleDemo,
                    onSelect = { amountCents = DEFAULT_AMOUNT_CENTS; screen = Screen.DonorDetail(it, back = s) },
                    onBack = { screen = Screen.DonorList },
                )
            }

            is Screen.DonorDetail -> DonorDetailScreen(
                s.receiver, amountCents, donorPaysFees, feesChosen, donorEmail, demo, ::toggleDemo,
                onChooseFees = { setFees(it) },
                onAmount = { amountCents = it },
                onEmail = { donorEmail = it; store.donorEmail = it },
                onGive = { give(s.receiver) },
                onHide = {
                    hide(s.receiver)
                    Toast.makeText(this, getString(R.string.hide_done, s.receiver.name), Toast.LENGTH_LONG).show()
                    screen = Screen.DonorList
                },
                onReport = {
                    report(s.receiver)
                    screen = Screen.DonorList
                },
                onBack = { screen = s.back },
                isFavorite = favorites.any { it.link == s.receiver.lydiaLink.trim() },
                onToggleFavorite = { toggleFavorite(s.receiver) },
            )

            is Screen.Thanks -> ThanksScreen(
                s.receiver, s.amountCents, demo, ::toggleDemo,
                autoConfirmed = s.givenId == DEMO_GIVEN_ID || confirmedGivenId == s.givenId,
                canAutoConfirm = !demo && s.receiver.confirms == true,
                onAnswer = { passed ->
                    store.logDonationAnswer(s.receiver.name, s.amountCents, passed)
                    store.updateGiven(s.givenId, if (passed) Store.GIVEN_DECLARED else Store.GIVEN_CANCELLED)
                    if (!passed) {
                        if (awaiting?.id == s.givenId) awaiting = null
                        Toast.makeText(this, R.string.thanks_not_passed, Toast.LENGTH_SHORT).show()
                        screen = Screen.DonorList
                    }
                },
                onDone = { screen = Screen.DonorList },
                isFavorite = favorites.any { it.link == s.receiver.lydiaLink.trim() },
                onAddFavorite = { toggleFavorite(s.receiver) },
            )

            Screen.ReceiverIntro -> ReceiverIntroScreen(
                demo, ::toggleDemo,
                onNext = { screen = Screen.ReceiverProfile(onboarding = true) },
                onBack = { goInvisible(); store.mode = null; screen = Screen.ModeChoice },
            )

            is Screen.ReceiverProfile -> ReceiverProfileScreen(
                initialName = store.profileName,
                initialLink = store.profileLink,
                // Message par défaut, déjà écrit dans le champ et modifiable.
                initialThanks = store.profileThanks.ifBlank { getString(R.string.default_thanks) },
                photo = store.photoFile,
                photoVersion = photoVersion,
                avatarSeed = store.receiverId.hashCode(),
                demo = demo, onToggleDemo = ::toggleDemo,
                onPickPhoto = {
                    pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                },
                onRemovePhoto = { store.deletePhoto(); photoVersion++ },
                onTestLink = { openInCustomTab(LydiaLink.build(it, DEFAULT_AMOUNT_CENTS)) },
                onTerms = { openInCustomTab(TERMS_URL) },
                onSave = { name, link, thanks ->
                    store.profileName = name
                    store.profileLink = link
                    store.profileThanks = thanks
                    ReceiverBeaconService.refresh(this)
                    screen = if (s.onboarding) Screen.ReceiverPermission(0) else Screen.ReceiverHome
                },
                onBack = { parentOf(s)?.let { screen = it } },
            )

            is Screen.ReceiverPermission -> ReceiverPermissionScreen(
                s.index, demo, ::toggleDemo,
                onNext = { onboardingStep(s.index) },
                onSkip = { store.receiverOnboarded = true; screen = Screen.ReceiverHome },
                onBack = { parentOf(s)?.let { screen = it } },
            )

            Screen.ReceiverHome -> ReceiverHomeScreen(
                name = store.profileName,
                photo = store.photoFile,
                photoVersion = photoVersion,
                avatarSeed = store.receiverId.hashCode(),
                visible = BeaconStatus.active,
                problem = BeaconStatus.state == BeaconStatus.State.PROBLEM,
                beaconMessage = BeaconStatus.message,
                receivedToday = receivedToday,
                receivedLabel = receivedLabel,
                lydiaAccess = lydiaAccess,
                demo = demo, onToggleDemo = ::toggleDemo,
                onToggleVisible = { if (BeaconStatus.active) goInvisible() else goVisible() },
                onSimulateDonation = {
                    store.addSimulatedDonation(); refreshReceiverInfo(); ReceiverBeaconService.refresh(this)
                    // Mode démo : même notification sonore que pour un vrai don, sans attendre Lydia.
                    DonationNotifier.notifyReceived(this, store.lastDonationCents, delayMs = 0)
                },
                onHistory = ::showReceiverHistory,
                onEnableLydia = { screen = Screen.PermissionAsk(PermissionKind.LYDIA_NOTIFICATIONS) },
                onSettings = { openSettings(Screen.ReceiverHome) },
                onFaq = { screen = Screen.Faq(Screen.ReceiverHome) },
                onProfile = { screen = Screen.ReceiverProfile(onboarding = false) },
            )

            is Screen.Faq -> FaqScreen(
                giver = store.mode == MODE_GIVE, introOpen = store.faqIntroOpen,
                demo = demo, onToggleDemo = ::toggleDemo,
                onIntroToggle = { store.faqIntroOpen = it },
                onBack = { screen = s.back },
            )

            is Screen.Settings -> SettingsScreen(
                giver = store.mode == MODE_GIVE,
                donorPaysFees = donorPaysFees,
                email = donorEmail,
                photoCount = photoCount,
                hiddenCount = hidden.size,
                onUnhideAll = {
                    hidden = emptySet()
                    store.hiddenReceivers = hidden
                    Toast.makeText(this, R.string.settings_hidden_cleared, Toast.LENGTH_SHORT).show()
                },
                onTerms = { openInCustomTab(TERMS_URL) },
                onPrivacy = { openInCustomTab(PRIVACY_URL) },
                lydiaAccess = lydiaAccess,
                bleStatus = bleStatus,
                version = runCatching { packageManager.getPackageInfo(packageName, 0).versionName }.getOrNull() ?: "?",
                demo = demo, onToggleDemo = ::toggleDemo,
                onToggleFees = { setFees(!donorPaysFees) },
                onEmail = { donorEmail = it; store.donorEmail = it },
                onClearPhotos = {
                    PhotoShare.clearCache(this)
                    photoCount = 0
                    restartSource()
                    Toast.makeText(this, R.string.settings_photos_cleared, Toast.LENGTH_SHORT).show()
                },
                onEnableLydia = { screen = Screen.PermissionAsk(PermissionKind.LYDIA_NOTIFICATIONS) },
                onShowLydiaLog = { refreshReceiverInfo(); screen = Screen.LydiaLog },
                onChangeMode = { goInvisible(); store.mode = null; restartSource(); screen = Screen.ModeChoice },
                onDiagnostic = { journal = EventLog.read(this); screen = Screen.Diagnostic(s) },
                onBack = { screen = s.back },
                keepCrossed = keepCrossed,
                crossedCount = crossed.size,
                favoritesCount = favorites.size,
                onToggleKeepCrossed = {
                    keepCrossed = !keepCrossed
                    memory.keepCrossed = keepCrossed
                    refreshMemory()
                },
                onClearCrossed = {
                    memory.clearCrossed(); refreshMemory()
                    Toast.makeText(this, R.string.settings_crossed_cleared, Toast.LENGTH_SHORT).show()
                },
                onClearFavorites = {
                    memory.clearFavorites(); refreshMemory()
                    Toast.makeText(this, R.string.settings_favorites_cleared, Toast.LENGTH_SHORT).show()
                },
                listedInCrossed = listedInCrossed,
                onToggleListed = {
                    listedInCrossed = !listedInCrossed
                    store.listedInCrossed = listedInCrossed
                    // Le choix part tout de suite dans le signal Bluetooth.
                    ReceiverBeaconService.refresh(this)
                    EventLog.log(this, "Receveur : listes « croisés » ${if (listedInCrossed) "acceptées" else "refusées"}")
                },
                coinsSound = coinsSound,
                onToggleCoinsSound = {
                    coinsSound = !coinsSound
                    store.coinsSound = coinsSound
                },
                onTestNotif = { cents ->
                    // Essai sans payer : même notification et même son qu'un vrai don, rien n'est compté.
                    if (!DonationNotifier.notifyReceived(this, cents, delayMs = 0, test = true)) {
                        Toast.makeText(this, R.string.settings_test_blocked, Toast.LENGTH_LONG).show()
                    }
                },
                coinsWhenSilent = coinsWhenSilent,
                onToggleCoins = {
                    coinsWhenSilent = !coinsWhenSilent
                    store.coinsWhenSilent = coinsWhenSilent
                },
            )

            is Screen.Diagnostic -> DiagnosticScreen(
                journal, demo, ::toggleDemo,
                onShare = {
                    val send = Intent(Intent.ACTION_SEND)
                        .setType("text/plain")
                        .putExtra(Intent.EXTRA_SUBJECT, "Journal AirGive")
                        .putExtra(Intent.EXTRA_TEXT, EventLog.read(this).takeLast(90_000))
                    startActivity(Intent.createChooser(send, getString(R.string.diag_share)))
                },
                onClear = { EventLog.clear(this); journal = "" },
                onBack = { screen = s.back },
            )

            Screen.DonorHistory -> HistoryScreen(
                getString(R.string.history_given_title), history,
                getString(R.string.history_given_empty), getString(R.string.history_given_note),
                demo, ::toggleDemo, onBack = { screen = Screen.DonorList },
            )

            Screen.ReceiverHistory -> HistoryScreen(
                getString(R.string.history_received_title), history,
                getString(R.string.history_received_empty), getString(R.string.history_received_note),
                demo, ::toggleDemo, onBack = { screen = Screen.ReceiverHome },
            )

            Screen.LydiaLog -> LydiaLogScreen(
                lydiaLog, demo, ::toggleDemo,
                onClear = { store.clearLydiaRawLog(); refreshReceiverInfo() },
                onBack = { screen = Screen.Settings(Screen.ReceiverHome) },
            )

            is Screen.PermissionAsk -> PermissionAskScreen(
                s.kind, demo, ::toggleDemo,
                onAllow = { requestPermissions(s.kind) },
                onLater = { parentOf(s)?.let { screen = it } },
            )
        }
        }
        }
        if (trialIntro) TrialIntroDialog(onStart = ::startTrial, onCancel = { trialIntro = false })
        }
    }

    companion object {
        /** Mode démo (personnes fictives) : caché, coupé par défaut, activable depuis les Paramètres (version + code). */
        const val DEMO_AVAILABLE = true
        /** Faux identifiant de don utilisé par l'écran de remerciement en mode démo. */
        const val DEMO_GIVEN_ID = -1L
        /** À augmenter quand les conditions d'utilisation changent : l'écran d'acceptation revient. */
        const val TERMS_VERSION = 1
        const val TERMS_URL = "https://airgive.fr/conditions.html"
        const val PRIVACY_URL = "https://airgive.fr/confidentialite.html"
        const val REPORT_EMAIL = "contact@airgive.fr"
        const val MODE_GIVE = "give"
        const val MODE_RECEIVE = "receive"
        /** Au-delà, un don non confirmé reste « non confirmé » dans l'historique. */
        const val CONFIRM_WINDOW_MS = 30 * 60_000L
        /** Textes « Près de vous ce matin »… dans l'ordre de DonorMemory.momentOf. */
        val MOMENTS = listOf(
            R.string.moment_0, R.string.moment_1, R.string.moment_2, R.string.moment_3,
            R.string.moment_4, R.string.moment_5, R.string.moment_6, R.string.moment_7,
        )
    }
}
