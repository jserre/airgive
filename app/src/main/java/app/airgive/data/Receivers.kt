package app.airgive.data

import androidx.annotation.StringRes
import app.airgive.R

enum class Proximity(@StringRes val label: Int) {
    VERY_CLOSE(R.string.prox_very_close),
    CLOSE(R.string.prox_close),
    FAR(R.string.prox_far),
}

data class NearbyReceiver(
    val id: String,
    val name: String,
    val proximity: Proximity,
    val thanks: String,
    val lydiaLink: String,
    val avatarSeed: Int,
    /** Force du signal en dBm (Bluetooth réel uniquement). */
    val rssi: Int? = null,
    /** Numéro et montant du dernier don reçu, émis par le receveur (Bluetooth réel uniquement). */
    val donationSeq: Int? = null,
    val lastDonationCents: Int? = null,
    /** Le téléphone du receveur peut confirmer les dons (null = inconnu, mode démo). */
    val confirms: Boolean? = null,
    /** Photo du receveur téléchargée sur ce téléphone, si disponible. */
    val photoPath: String? = null,
    /** Le receveur annonce une photo : elle est en cours de téléchargement si [photoPath] est encore vide. */
    val photoExpected: Boolean = false,
    /** Empreinte de la photo annoncée (vide sans photo) : sert à la retrouver pour les favoris et les croisés. */
    val photoTag: String = "",
    /** Le receveur accepte d'apparaître dans les listes « croisés récemment » des donneurs (vrai par défaut). */
    val listed: Boolean = true,
    /** Personne qui n'est plus à proximité (favori, croisé) : texte affiché à la place de la distance. */
    val subtitle: String? = null,
)

/**
 * « Source des receveurs proches ». Deux implémentations interchangeables :
 * [DemoReceiverSource] (données simulées) et [app.airgive.beacon.BleReceiverSource] (Bluetooth réel).
 */
interface ReceiverSource {
    /** [onProblem] reçoit un texte (ressource) à afficher, ou null quand tout va bien. */
    fun start(onUpdate: (List<NearbyReceiver>) -> Unit, onProblem: (Int?) -> Unit)
    fun stop()
}

class DemoReceiverSource(private val lydiaLink: String) : ReceiverSource {
    override fun start(onUpdate: (List<NearbyReceiver>) -> Unit, onProblem: (Int?) -> Unit) {
        onProblem(null)
        onUpdate(
            listOf(
                NearbyReceiver("demo-1", "Malik", Proximity.VERY_CLOSE,
                    "Merci, ça m'aide vraiment pour ce soir. Bonne journée à vous !", "$lydiaLink#demo-1", 0),
                NearbyReceiver("demo-2", "Sandrine", Proximity.CLOSE,
                    "Merci beaucoup, votre geste me touche.", "$lydiaLink#demo-2", 1),
                NearbyReceiver("demo-3", "Jo", Proximity.CLOSE,
                    "Merci l'ami, prenez soin de vous.", "$lydiaLink#demo-3", 2),
                NearbyReceiver("demo-4", "Pierre", Proximity.FAR,
                    "Mille mercis, et bonne route !", "$lydiaLink#demo-4", 3),
            ).sortedBy { it.proximity.ordinal }
        )
    }

    override fun stop() {}
}
