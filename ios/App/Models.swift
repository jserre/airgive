import Foundation
import AirGiveCore

/// Une personne visible à proximité, telle qu'affichée au donneur.
struct NearbyReceiver: Identifiable, Equatable {
    let id: String
    var name: String
    var proximity: Proximity
    var thanks: String
    var lydiaLink: String
    /// Force du signal en dBm (Bluetooth réel uniquement).
    var rssi: Int? = nil
    /// Numéro et montant du dernier don reçu, émis par le receveur.
    var donationSeq: Int? = nil
    var lastDonationCents: Int? = nil
    /// Le téléphone du receveur peut confirmer les dons (nil = inconnu, mode démo).
    var confirms: Bool? = nil
    /// Photo du receveur téléchargée sur ce téléphone, si disponible.
    var photoURL: URL? = nil
    /// Le receveur annonce une photo : elle est en cours de téléchargement si `photoURL` est encore vide.
    var photoExpected: Bool = false
    /// Empreinte de la photo annoncée (vide sans photo) : sert à la retrouver pour les favoris et les croisés.
    var photoTag: String = ""
    /// Le receveur accepte d'apparaître dans les listes « croisés récemment » des donneurs (vrai par défaut).
    var listed: Bool = true
    /// Personne qui n'est plus à proximité (favori, croisé) : texte affiché à la place de la distance.
    var subtitle: String? = nil

    /// Lien Lydia sans espaces autour : c'est la clé des favoris et des croisés.
    var key: String { lydiaLink.trimmingCharacters(in: .whitespacesAndNewlines) }
    /// Texte sous le prénom : la distance, ou « Près de vous ce matin » pour une personne qui n'est plus là.
    var placeText: String { subtitle ?? proximity.label }

    /// Choix stable de l'avatar dessiné, tant qu'il n'y a pas de photo : le même que sur Android.
    var avatarSeed: Int { Avatar.index(forId: id) }
}

extension Proximity {
    var label: String {
        switch self {
        case .veryClose: return "Très proche · moins de 3 m"
        case .close: return "Proche · 3 à 10 m"
        case .far: return "Plus loin · plus de 10 m"
        }
    }
}

/// Pourquoi la recherche ne tourne pas, quand c'est le cas.
enum ScanProblem: Equatable {
    /// L'autorisation Bluetooth n'a pas encore été demandée.
    case needPermission
    /// L'autorisation a été refusée : seul l'utilisateur peut la rétablir, dans Réglages.
    case denied
    case bluetoothOff
    /// Pas de Bluetooth basse consommation (cas du simulateur).
    case unsupported
}

/// Un don fait depuis ce téléphone. Reste sur ce téléphone.
struct Given: Codable, Identifiable, Equatable {
    enum Status: String, Codable { case waiting, confirmed, declared, cancelled }

    /// Date du don, en millisecondes : sert aussi d'identifiant.
    let id: Int64
    let receiverId: String
    let name: String
    let cents: Int
    let fees: Bool
    var status: Status
    /// Numéro du dernier don du receveur au moment du don (-1 si inconnu).
    let seq: Int

    var date: Date { Date(timeIntervalSince1970: Double(id) / 1000) }
    var counts: Bool { status == .confirmed || status == .declared }
}

enum Screen: Equatable {
    /// Conditions d'utilisation, à accepter au premier lancement.
    case terms
    case list
    /// Fiche d'une personne. `from` : liste d'origine, nil pour « Près de vous ».
    case detail(NearbyReceiver, from: PeopleList?)
    /// « Croisés récemment » ou « Mes favoris ».
    case people(PeopleList)
    case thanks(receiver: NearbyReceiver, cents: Int, givenId: Int64)
    case history
    case settings
    case faq
    case diagnostic
}

extension Screen: Hashable {
    func hash(into hasher: inout Hasher) {
        hasher.combine(String(describing: self))
    }

    /// Écrans empilés au-dessus de la liste « Près de vous » : le geste de retour d'iOS remonte d'un cran,
    /// vers le même écran que le bouton « Retour » (et que le retour d'Android, `parentOf`).
    var navigationPath: [Screen] {
        switch self {
        case .terms, .list: return []
        case .detail(_, let from): return from.map { [.people($0), self] } ?? [self]
        case .diagnostic: return [.settings, .diagnostic]
        default: return [self]
        }
    }
}

enum PeopleList: Equatable {
    case crossed, favorites
}

/// « Démo / Tester un don » (demande de Jérôme, 15 déc. 2026) : un profil affiché comme une personne à proximité
/// pour montrer les écrans d'un don. Depuis le 29 déc. 2026, il s'appelle Malik et porte l'avatar dessiné de Malik
/// du mode démo (plus la photo de Jérôme). Même contenu que `Trial.kt` (Android).
///
/// Contrairement au mode démo (personnes fictives, aucun paiement), le lien Lydia est réel (celui de Jérôme) :
/// un don validé jusqu'au bout chez Lydia est un vrai don, définitif. La fenêtre d'entrée le dit.
/// Le profil est traité comme les autres : il reste dans « Croisés récemment » et peut être mis en favori.
enum Trial {
    static let id = "essai-jerome"
    static let link = "https://pay.lydia.me/l?t=jeromes0a6x"
    static let receiver = NearbyReceiver(
        id: id, name: "Malik", proximity: .veryClose,
        thanks: "Merci d'avoir essayé AirGive ! Vous savez maintenant comment donner à une personne près de vous.",
        lydiaLink: link
    )
    static func isTrial(_ id: String) -> Bool { id == Trial.id }
}

/// Personnes fictives du mode démo : aucun Bluetooth, aucun paiement réel.
enum DemoData {
    static let receivers: [NearbyReceiver] = [
        NearbyReceiver(id: "demo-1", name: "Malik", proximity: .veryClose,
                       thanks: "Merci, ça m'aide vraiment pour ce soir. Bonne journée à vous !", lydiaLink: "#demo-1"),
        NearbyReceiver(id: "demo-2", name: "Sandrine", proximity: .close,
                       thanks: "Merci beaucoup, votre geste me touche.", lydiaLink: "#demo-2"),
        NearbyReceiver(id: "demo-3", name: "Jo", proximity: .close,
                       thanks: "Merci l'ami, prenez soin de vous.", lydiaLink: "#demo-3"),
        NearbyReceiver(id: "demo-4", name: "Pierre", proximity: .far,
                       thanks: "Mille mercis, et bonne route !", lydiaLink: "#demo-4"),
    ]
}
