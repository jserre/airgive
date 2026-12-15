package app.airgive.lydia

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.NotificationManagerCompat

/**
 * Tout ce qui touche aux notifications Lydia est ici.
 * Règle n° 4 : seules les notifications de Lydia sont lues ; tout se passe sur le téléphone.
 */
object LydiaNotifications {
    /** Identifiants de l'app Lydia vus sur le Pixel (deux paquets installés). */
    val PACKAGES = setOf("com.lydia", "com.lydia.app")

    /** Incrémenté à chaque don repéré, pour rafraîchir l'écran. */
    var version by mutableIntStateOf(0)
        private set

    fun bump() {
        version++
    }

    /**
     * Règle de repérage écrite à partir de la notification observée le 24/11/2026 :
     * titre « + 1,10 € de Lydia », texte « sur votre compte Lydia ».
     * Retourne le montant en centimes, ou null si ce n'est pas un paiement reçu.
     */
    private val RECEIVED = Regex("""^\s*\+\s*(\d{1,4})(?:[.,](\d{1,2}))?\s*€""")

    fun parseReceivedCents(title: String?, text: String?): Int? {
        for (candidate in listOf(title, text)) {
            val m = RECEIVED.find(candidate ?: continue) ?: continue
            val euros = m.groupValues[1].toInt()
            val cents = m.groupValues[2].let { if (it.isEmpty()) 0 else it.padEnd(2, '0').toInt() }
            return euros * 100 + cents
        }
        return null
    }

    fun accessGranted(context: Context): Boolean =
        NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)
}
