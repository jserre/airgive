import Foundation

/// Seul endroit qui connaît le format des liens Lydia. Doit rester identique à `LydiaLink.kt`.
///
/// Les paramètres `a` (montant en centimes), `f` (frais à la charge du payeur) et `e` (email)
/// ne sont PAS documentés par Lydia : s'ils changent, c'est ici qu'on corrige.
public enum LydiaLink {

    public static func build(base: String, amountCents: Int, donorPaysFees: Bool = true, payerEmail: String? = nil) -> String? {
        guard var parts = URLComponents(string: base.trimmingCharacters(in: .whitespacesAndNewlines)) else { return nil }
        var items = (parts.queryItems ?? []).filter { !["a", "f", "e"].contains($0.name) }
        items.append(URLQueryItem(name: "a", value: String(amountCents)))
        if donorPaysFees { items.append(URLQueryItem(name: "f", value: "1")) }
        if let email = payerEmail, looksLikeEmail(email) {
            items.append(URLQueryItem(name: "e", value: email.trimmingCharacters(in: .whitespacesAndNewlines)))
        }
        parts.queryItems = items
        // Un « + » dans un email serait lu comme une espace par la page : on le protège, comme Android.
        if let query = parts.percentEncodedQuery {
            parts.percentEncodedQuery = query
                .replacingOccurrences(of: "+", with: "%2B")
                .replacingOccurrences(of: "@", with: "%40")
        }
        return parts.string
    }

    public static func looksLikeEmail(_ s: String) -> Bool {
        let t = s.trimmingCharacters(in: .whitespacesAndNewlines)
        return t.range(of: "^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$", options: .regularExpression) != nil
    }

    /// Vérification volontairement souple : un lien https sur un domaine lydia.me.
    public static func looksValid(_ link: String) -> Bool {
        guard let parts = URLComponents(string: link.trimmingCharacters(in: .whitespacesAndNewlines)),
              parts.scheme == "https", let host = parts.host?.lowercased()
        else { return false }
        return host == "lydia.me" || host.hasSuffix(".lydia.me")
    }
}
