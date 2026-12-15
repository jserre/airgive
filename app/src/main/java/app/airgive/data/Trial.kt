package app.airgive.data

/**
 * « Démo / Tester un don » (demande de Jérôme, 15 déc. 2026) : un vrai profil AirGive, celui de Jérôme,
 * affiché comme une personne à proximité pour montrer les écrans d'un don.
 *
 * Contrairement au mode démo caché (personnes fictives, aucun paiement), le lien Lydia est réel :
 * un don validé jusqu'au bout chez Lydia est un vrai don, définitif. La fenêtre d'entrée le dit.
 * Le profil est traité comme les autres : il reste dans « Croisés récemment » et peut être mis en favori.
 */
object Trial {
    const val ID = "essai-jerome"
    const val LINK = "https://pay.lydia.me/l?t=jeromes0a6x"

    val receiver = NearbyReceiver(
        id = ID,
        name = "Jérôme",
        proximity = Proximity.VERY_CLOSE,
        thanks = "Merci d'avoir essayé AirGive ! Vous savez maintenant comment donner à une personne près de vous.",
        lydiaLink = LINK,
        avatarSeed = 0,
        listed = true,
    )

    fun isTrial(id: String) = id == ID
}

/** Source de la démo : une seule personne, toujours « très proche », sans Bluetooth. */
class TrialReceiverSource : ReceiverSource {
    override fun start(onUpdate: (List<NearbyReceiver>) -> Unit, onProblem: (Int?) -> Unit) {
        onProblem(null)
        onUpdate(listOf(Trial.receiver))
    }

    override fun stop() {}
}
