package app.airgive.beacon

/**
 * Contenu du message Bluetooth émis par le receveur.
 *
 * Données « fabricant » avec l'identifiant 0xFFFF (réservé aux tests par le Bluetooth SIG),
 * puis : "AG" + version + champs UTF-8 séparés par 0x1F : identifiant, lien Lydia, prénom, message,
 * et « numéro,montant,confirme,photo,aperçu,hors-liste » : dernier don reçu (pour confirmer le don au donneur,
 * sans aucune identité), puis 1 si le receveur refuse d'apparaître dans les listes « croisés » des donneurs.
 * Le lien pay.lydia.me/l?t=XXX est compacté en "~XXX". La photo ne passe pas.
 */
object BeaconPayload {
    const val COMPANY_ID = 0xFFFF
    private const val SEP: Byte = 0x1F
    private val MAGIC = byteArrayOf(0x41, 0x47) // "AG"
    private const val VERSION: Byte = 1
    private const val LYDIA_PREFIX = "https://pay.lydia.me/l?t="

    data class Decoded(
        val id: String, val link: String, val name: String, val thanks: String,
        val donationSeq: Int? = null, val lastDonationCents: Int? = null,
        /** Le receveur compte ses dons automatiquement (accès aux notifications Lydia accordé). */
        val confirms: Boolean = false,
        /** Empreinte de la photo à télécharger, vide s'il n'y en a pas. */
        val photoTag: String = "",
        /** Aperçu flou 4 × 4 de la photo (48 caractères), vide s'il n'y en a pas. */
        val preview: String = "",
        /** Le receveur refuse d'apparaître dans les listes « croisés récemment » des donneurs. */
        val unlisted: Boolean = false,
    )

    fun encode(
        id: String, link: String, name: String, thanks: String, maxBytes: Int,
        donationSeq: Int = 0, lastDonationCents: Int = 0, confirms: Boolean = false,
        photoTag: String = "",
        preview: String = "",
        unlisted: Boolean = false,
    ): ByteArray {
        val compactLink = if (link.startsWith(LYDIA_PREFIX) && !link.substring(LYDIA_PREFIX.length).contains('&')) {
            "~" + link.substring(LYDIA_PREFIX.length)
        } else link
        val header = MAGIC + VERSION
        var fixed = header.size + id.toByteArray().size + 1 + compactLink.toByteArray().size + 1 + 1
        // Dernier don : ajouté seulement s'il reste de la place (pas en diffusion réduite).
        val last = "$donationSeq,$lastDonationCents,${if (confirms) 1 else 0},$photoTag,$preview,${if (unlisted) 1 else 0}"
        val withLast = maxBytes - fixed - (last.length + 1) >= 8
        if (withLast) fixed += last.length + 1
        var budget = maxBytes - fixed
        val n = fit(name, budget)
        budget -= n.toByteArray().size
        val t = fit(thanks, budget)
        val fields = (listOf(id, compactLink, n, t) + if (withLast) listOf(last) else emptyList())
            .map { it.toByteArray(Charsets.UTF_8) }
        var out = header
        fields.forEachIndexed { i, f ->
            if (i > 0) out += SEP
            out += f
        }
        return out
    }

    /**
     * « Signal court » (voir docs/signal-court.md) : 7 octets émis dans un message classique, que tout appareil lit.
     * "AG", version 2, puis l'empreinte CRC-32 du profil complet (poids fort en tête).
     * Les donneurs Android l'ignorent : [decode] n'accepte que la version 1.
     */
    fun encodeShort(profile: ByteArray): ByteArray {
        val crc = java.util.zip.CRC32().apply { update(profile) }.value
        return MAGIC + byteArrayOf(
            SHORT_VERSION, (crc ushr 24).toByte(), (crc ushr 16).toByte(), (crc ushr 8).toByte(), crc.toByte(),
        )
    }

    private const val SHORT_VERSION: Byte = 2

    fun decode(bytes: ByteArray?): Decoded? {
        if (bytes == null || bytes.size < 4) return null
        if (bytes[0] != MAGIC[0] || bytes[1] != MAGIC[1] || bytes[2] != VERSION) return null
        val parts = mutableListOf<String>()
        var start = 3
        for (i in 3..bytes.size) {
            if (i == bytes.size || bytes[i] == SEP) {
                parts += String(bytes, start, i - start, Charsets.UTF_8)
                start = i + 1
            }
        }
        if (parts.size < 2 || parts[0].isBlank() || parts[1].isBlank()) return null
        val link = parts[1].let { if (it.startsWith("~")) LYDIA_PREFIX + it.substring(1) else it }
        val last = parts.getOrNull(4)?.split(",")
        return Decoded(
            parts[0], link, parts.getOrElse(2) { "" }, parts.getOrElse(3) { "" },
            donationSeq = last?.getOrNull(0)?.toIntOrNull(),
            lastDonationCents = last?.getOrNull(1)?.toIntOrNull(),
            confirms = last?.getOrNull(2) == "1",
            photoTag = last?.getOrNull(3).orEmpty(),
            preview = last?.getOrNull(4).orEmpty(),
            // Champ absent (diffusion réduite, ancienne version) : la personne apparaît, comme par défaut.
            unlisted = last?.getOrNull(5) == "1",
        )
    }

    /** Tronque un texte pour qu'il tienne en [budget] octets UTF-8, sans couper un caractère. */
    private fun fit(text: String, budget: Int): String {
        if (budget <= 0) return ""
        if (text.toByteArray().size <= budget) return text
        var end = text.length
        while (end > 0 && text.substring(0, end).toByteArray().size > budget) end--
        return text.substring(0, end)
    }
}
