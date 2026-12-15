import Foundation

/// Distance affichée en trois niveaux : la mesure Bluetooth est trop imprécise pour afficher des mètres.
public enum Proximity: Int, Comparable {
    case veryClose = 0, close, far

    public static func < (a: Proximity, b: Proximity) -> Bool { a.rawValue < b.rawValue }

    /// Mêmes repères que l'application Android. À recalibrer avec des mesures sur iPhone.
    public static let rssiAt1m = -45.0
    public static let pathLoss = 2.5

    public static func approxMeters(rssi: Double) -> Double {
        pow(10.0, (rssiAt1m - rssi) / (10 * pathLoss))
    }

    public static func of(rssi: Double) -> Proximity {
        let m = approxMeters(rssi: rssi)
        if m < 3 { return .veryClose }
        if m < 10 { return .close }
        return .far
    }
}

public enum Money {
    public static let amountsCents = [100, 200, 500]
    public static let defaultAmountCents = 200

    /// « 2 € » ou « 1,10 € ».
    public static func euros(_ cents: Int) -> String {
        if cents % 100 == 0 { return "\(cents / 100) €" }
        let rest = abs(cents % 100)
        return "\(cents / 100),\(rest < 10 ? "0" : "")\(rest) €"
    }
}

/// Confirmation du don sans serveur : le receveur émet le numéro et le montant de son dernier don reçu.
/// Si ce numéro a changé depuis le don et que le montant correspond, le don est confirmé.
public enum Confirmation {
    /// Le donneur doit rester à portée, application ouverte, pendant ce délai au plus.
    public static let windowSeconds: Double = 30 * 60

    public static func isConfirmed(givenCents: Int, seqAtGift: Int, currentSeq: Int?, lastDonationCents: Int?) -> Bool {
        guard let seq = currentSeq, let last = lastDonationCents else { return false }
        if seqAtGift < 0 || seq == seqAtGift { return false }
        // Lydia annonce le montant avec ou sans les frais (2,5 %, 0,10 € minimum) : on tolère cet écart.
        let margin = max(10, givenCents * 3 / 100) + 1
        return last >= givenCents - margin && last <= givenCents + margin
    }
}

/// Avatar dessiné d'une personne sans photo.
public enum Avatar {
    public static let variants = 4

    /// Même calcul que l'application Android (`String.hashCode()` de Java, puis reste de la division) :
    /// une même personne a le même avatar dessiné sur Android et sur iPhone.
    public static func index(forId id: String) -> Int {
        var h: Int32 = 0
        for unit in id.utf16 { h = h &* 31 &+ Int32(truncatingIfNeeded: Int(unit)) }
        let m = Int(h) % variants
        return m < 0 ? m + variants : m
    }
}

/// Règles communes de modération.
public enum Moderation {
    /// Version des conditions d'utilisation : l'augmenter redemande l'accord au prochain lancement.
    public static let termsVersion = 1
    public static let termsURL = "https://airgive.fr/conditions.html"
    public static let privacyURL = "https://airgive.fr/confidentialite.html"
    public static let reportEmail = "contact@airgive.fr"

    /// Lien « mailto: » d'un signalement, déjà rempli.
    public static func reportMailto(name: String, id: String, date: String) -> String {
        let body = "Je signale ce profil AirGive.\n\nPrénom affiché : \(name)\nIdentifiant : \(id)\nDate : \(date)\n\nCe qui pose problème (prénom, photo, message) :\n"
        var allowed = CharacterSet.alphanumerics
        allowed.insert(charactersIn: "-._~")
        func enc(_ s: String) -> String { s.addingPercentEncoding(withAllowedCharacters: allowed) ?? "" }
        return "mailto:\(reportEmail)?subject=\(enc("Signalement AirGive"))&body=\(enc(body))"
    }
}
