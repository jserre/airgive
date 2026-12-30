package app.airgive.data

import android.net.Uri

/**
 * Seul endroit qui connaît le format des liens Lydia.
 *
 * Les paramètres `a` (montant en centimes) et `f` (frais à la charge du payeur)
 * ne sont PAS documentés par Lydia : s'ils changent, c'est ici qu'on corrige.
 */
object LydiaLink {

    fun build(base: String, amountCents: Int, donorPaysFees: Boolean = true, payerEmail: String? = null): String {
        val uri = Uri.parse(base.trim())
        val builder = uri.buildUpon().clearQuery()
        for (name in uri.queryParameterNames) {
            if (name == "a" || name == "f" || name == "e") continue
            for (value in uri.getQueryParameters(name)) builder.appendQueryParameter(name, value)
        }
        builder.appendQueryParameter("a", amountCents.toString())
        if (donorPaysFees) builder.appendQueryParameter("f", "1")
        // `e` : email du payeur pré-rempli par la page Lydia (paramètre relevé dans son code).
        if (payerEmail != null && looksLikeEmail(payerEmail)) builder.appendQueryParameter("e", payerEmail.trim())
        return builder.build().toString()
    }

    fun looksLikeEmail(s: String): Boolean = Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$").matches(s.trim())

    /** Vérification volontairement souple : un lien https sur un domaine lydia.me. */
    fun looksValid(link: String): Boolean {
        val uri = runCatching { Uri.parse(link.trim()) }.getOrNull() ?: return false
        val host = uri.host ?: return false
        return uri.scheme == "https" && (host == "lydia.me" || host.endsWith(".lydia.me"))
    }
}
