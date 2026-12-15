package app.airgive.data

import android.content.Context
import android.net.Uri
import androidx.core.content.edit
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Stockage local uniquement. Rien ne quitte le téléphone. */
class Store(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("airgive", Context.MODE_PRIVATE)

    var mode: String?
        get() = prefs.getString("mode", null)
        set(v) = prefs.edit { putString("mode", v) }

    var demo: Boolean
        // Clé « demo_cache » (et non l'ancienne « demo », vraie par défaut) : coupé tant qu'on ne l'active pas.
        get() = prefs.getBoolean("demo_cache", false)
        set(v) = prefs.edit { putBoolean("demo_cache", v) }

    /** Version des conditions d'utilisation acceptée sur ce téléphone (0 = jamais acceptées). */
    var termsAccepted: Int
        get() = prefs.getInt("terms_accepted", 0)
        set(v) = prefs.edit { putInt("terms_accepted", v) }

    /** Personnes masquées par le donneur (identifiants Bluetooth). Reste sur ce téléphone. */
    var hiddenReceivers: Set<String>
        get() = prefs.getStringSet("hidden_receivers", emptySet())?.toSet() ?: emptySet()
        set(v) = prefs.edit { putStringSet("hidden_receivers", v) }

    /** Réglage du receveur : apparaître dans les listes « croisés récemment » des donneurs (oui par défaut). */
    var listedInCrossed: Boolean
        get() = prefs.getBoolean("listed_in_crossed", true)
        set(v) = prefs.edit { putBoolean("listed_in_crossed", v) }

    /** Réglage du receveur : son de pièces (oui par défaut) ou son de notification habituel du téléphone. */
    var coinsSound: Boolean
        get() = prefs.getBoolean("coins_sound", true)
        set(v) = prefs.edit { putBoolean("coins_sound", v) }

    /** Réglage du receveur : pièces audibles même en vibreur ou silencieux (oui par défaut ; jamais en « Ne pas déranger »). */
    var coinsWhenSilent: Boolean
        get() = prefs.getBoolean("coins_when_silent", true)
        set(v) = prefs.edit { putBoolean("coins_when_silent", v) }

    var receiverOnboarded: Boolean
        get() = prefs.getBoolean("receiver_onboarded", false)
        set(v) = prefs.edit { putBoolean("receiver_onboarded", v) }

    var visible: Boolean
        get() = prefs.getBoolean("visible", false)
        set(v) = prefs.edit { putBoolean("visible", v) }

    /** Email du donneur : demandé au premier don, reste sur ce téléphone, n'est envoyé qu'à Lydia. */
    var donorEmail: String
        get() = prefs.getString("donor_email", "") ?: ""
        set(v) = prefs.edit { putString("donor_email", v) }

    /** Réglage du donneur : il paie les frais Lydia (par défaut) ou ils sont retirés du don. */
    var donorPaysFees: Boolean
        get() = prefs.getBoolean("donor_pays_fees", true)
        set(v) = prefs.edit { putBoolean("donor_pays_fees", v) }

    /** Le donneur a déjà répondu à la question « qui paie les frais Lydia ? » (posée au premier don). */
    var feesChosen: Boolean
        get() = prefs.getBoolean("fees_chosen", false)
        set(v) = prefs.edit { putBoolean("fees_chosen", v) }

    /** FAQ : la première question reste dépliée tant que l'utilisateur ne l'a pas repliée lui-même. */
    var faqIntroOpen: Boolean
        get() = prefs.getBoolean("faq_intro_open", true)
        set(v) = prefs.edit { putBoolean("faq_intro_open", v) }

    /** Option « mémoriser mon email » : activée par défaut (champ vide), décochable. */
    var rememberEmail: Boolean
        get() = prefs.getBoolean("remember_email", true)
        set(v) = prefs.edit { putBoolean("remember_email", v) }

    /** Identifiant court et stable du receveur, émis en Bluetooth. */
    val receiverId: String
        get() = prefs.getString("receiver_id", null) ?: run {
            val alphabet = "abcdefghijkmnpqrstuvwxyz23456789"
            val id = (1..6).map { alphabet.random() }.joinToString("")
            prefs.edit { putString("receiver_id", id) }
            id
        }

    var profileName: String
        get() = prefs.getString("profile_name", "") ?: ""
        set(v) = prefs.edit { putString("profile_name", v) }

    var profileLink: String
        get() = prefs.getString("profile_link", "") ?: ""
        set(v) = prefs.edit { putString("profile_link", v) }

    var profileThanks: String
        get() = prefs.getString("profile_thanks", "") ?: ""
        set(v) = prefs.edit { putString("profile_thanks", v) }

    val photoFile: File get() = File(appContext.filesDir, "profile_photo.jpg")

    fun savePhoto(uri: Uri): Boolean = runCatching {
        appContext.contentResolver.openInputStream(uri)?.use { input ->
            photoFile.outputStream().use { input.copyTo(it) }
        } != null
    }.getOrDefault(false)

    fun deletePhoto() {
        photoFile.delete()
    }

    // Compteur « Dons reçus aujourd'hui » : dons repérés dans les notifications Lydia
    // (+ dons simulés en mode démo). Montants tels qu'affichés par Lydia (frais du donneur compris).
    data class Today(val count: Int, val cents: Int)

    fun receivedToday(): Today {
        val today = dayKey()
        if (prefs.getString("received_day", null) != today) return Today(0, 0)
        return Today(prefs.getInt("received_count", 0), prefs.getInt("received_cents", 0))
    }

    fun addReceivedDonation(cents: Int) {
        val t = receivedToday()
        prefs.edit {
            putString("received_day", dayKey())
            putInt("received_count", t.count + 1)
            putInt("received_cents", t.cents + cents)
            // Numéro du dernier don (1 à 999, tourne en boucle) : émis en Bluetooth pour prévenir le donneur.
            putInt("donation_seq", donationSeq % 999 + 1)
            putInt("donation_last_cents", cents)
        }
        appendFile("dons_recus.txt", "$cents")
    }

    /** Numéro du dernier don reçu (0 = aucun) et son montant, émis en Bluetooth. Aucune identité. */
    val donationSeq: Int get() = prefs.getInt("donation_seq", 0)
    val lastDonationCents: Int get() = prefs.getInt("donation_last_cents", 0)

    data class Received(val time: Long, val cents: Int)

    /** Historique des dons reçus (date et montant uniquement : le receveur ne sait jamais qui donne). */
    fun receivedHistory(): List<Received> {
        val f = File(appContext.filesDir, "dons_recus.txt")
        if (!f.exists()) return emptyList()
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.FRANCE)
        return f.readLines().mapNotNull { line ->
            val parts = line.split(";")
            val time = runCatching { fmt.parse(parts[0])?.time }.getOrNull() ?: return@mapNotNull null
            val cents = parts.getOrNull(1)?.toIntOrNull() ?: return@mapNotNull null
            Received(time, cents)
        }.sortedByDescending { it.time }
    }

    // Historique du donneur : reste sur ce téléphone.
    data class Given(
        val id: Long,
        val receiverId: String,
        val name: String,
        val cents: Int,
        val fees: Boolean,
        /** [GIVEN_WAITING], [GIVEN_CONFIRMED], [GIVEN_DECLARED] ou [GIVEN_CANCELLED]. */
        val status: String,
        /** Numéro du dernier don du receveur au moment du don (-1 si inconnu). */
        val seq: Int,
    )

    fun addGiven(receiverId: String, name: String, cents: Int, fees: Boolean, seq: Int): Given {
        val g = Given(System.currentTimeMillis(), receiverId, name.replace(";", ",").replace("\n", " "), cents, fees, GIVEN_WAITING, seq)
        File(appContext.filesDir, GIVEN_FILE).appendText(givenLine(g) + "\n")
        return g
    }

    fun updateGiven(id: Long, status: String) {
        val f = File(appContext.filesDir, GIVEN_FILE)
        if (!f.exists()) return
        val all = givenHistory().map { if (it.id == id) it.copy(status = status) else it }.sortedBy { it.id }
        f.writeText(all.joinToString("") { givenLine(it) + "\n" })
    }

    fun givenHistory(): List<Given> {
        val f = File(appContext.filesDir, GIVEN_FILE)
        if (!f.exists()) return emptyList()
        return f.readLines().mapNotNull { line ->
            val p = line.split(";")
            if (p.size < 7) return@mapNotNull null
            Given(
                p[0].toLongOrNull() ?: return@mapNotNull null, p[1], p[2],
                p[3].toIntOrNull() ?: return@mapNotNull null, p[4] == "1", p[5], p[6].toIntOrNull() ?: -1,
            )
        }.sortedByDescending { it.id }
    }

    private fun givenLine(g: Given) =
        "${g.id};${g.receiverId};${g.name};${g.cents};${if (g.fees) 1 else 0};${g.status};${g.seq}"

    /** On ne demande l'autorisation de notifier le donneur qu'une seule fois. */
    /** Le donneur a déjà lancé « Démo / Tester un don » : le bouton de la liste n'est plus proposé (le menu le garde). */
    var trialSeen: Boolean
        get() = prefs.getBoolean("trial_seen", false)
        set(v) = prefs.edit { putBoolean("trial_seen", v) }

    /** La flèche « Touchez le profil » de la démo a servi : on ne la montre qu'une fois. */
    var trialHintSeen: Boolean
        get() = prefs.getBoolean("trial_hint_seen", false)
        set(v) = prefs.edit { putBoolean("trial_hint_seen", v) }

    var askedDonorNotifications: Boolean
        get() = prefs.getBoolean("asked_donor_notifications", false)
        set(v) = prefs.edit { putBoolean("asked_donor_notifications", v) }

    fun addSimulatedDonation() = addReceivedDonation(200)

    /** Évite de compter deux fois une notification republiée. Retourne false si déjà vue. */
    fun markLydiaSeen(key: String): Boolean {
        val seen = prefs.getStringSet("lydia_seen", emptySet()) ?: emptySet()
        if (key in seen) return false
        val next = (seen + key).toList().takeLast(50).toSet()
        prefs.edit { putStringSet("lydia_seen", next) }
        return true
    }

    /** Étape de découverte : texte brut des notifications LYDIA uniquement, 30 dernières. */
    fun logLydiaRaw(pkg: String, title: String?, text: String?) {
        val f = File(appContext.filesDir, LYDIA_LOG)
        val stamp = SimpleDateFormat("dd/MM HH:mm:ss", Locale.FRANCE).format(Date())
        val line = "$stamp · $pkg\n${title.orEmpty()}\n${text.orEmpty()}".replace("\u001E", " ")
        val lines = (if (f.exists()) f.readText().split("\u001E").filter { it.isNotBlank() } else emptyList()) + line
        f.writeText(lines.takeLast(30).joinToString("\u001E"))
    }

    fun lydiaRawLog(): List<String> {
        val f = File(appContext.filesDir, LYDIA_LOG)
        return if (f.exists()) f.readText().split("\u001E").filter { it.isNotBlank() }.reversed() else emptyList()
    }

    fun clearLydiaRawLog() {
        File(appContext.filesDir, LYDIA_LOG).delete()
    }

    private fun appendFile(name: String, line: String) {
        val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.FRANCE).format(Date())
        File(appContext.filesDir, name).appendText("$stamp;$line\n")
    }

    /** Journal local des « intentions de don » côté donneur. */
    fun logDonationIntent(receiverName: String, amountCents: Int, donorPaysFees: Boolean) =
        appendLog("intention;$receiverName;$amountCents;frais_donneur=${if (donorPaysFees) "oui" else "non"}")

    fun logDonationAnswer(receiverName: String, amountCents: Int, passed: Boolean) =
        appendLog("reponse;$receiverName;$amountCents;${if (passed) "oui" else "non"}")

    private fun appendLog(line: String) {
        val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.FRANCE).format(Date())
        File(appContext.filesDir, "dons.txt").appendText("$stamp;$line\n")
    }

    companion object {
        private const val LYDIA_LOG = "lydia_notifications.txt"
        private const val GIVEN_FILE = "dons_donnes.txt"
        const val GIVEN_WAITING = "attente"
        const val GIVEN_CONFIRMED = "confirme"
        const val GIVEN_DECLARED = "declare"
        const val GIVEN_CANCELLED = "annule"
    }

    private fun dayKey() = SimpleDateFormat("yyyy-MM-dd", Locale.FRANCE).format(Date())
}
