import Foundation

/// Une personne dont le donneur se souvient, sur son téléphone uniquement : un favori ou une personne croisée.
///
/// Clé : le lien Lydia. L'identifiant Bluetooth peut changer un jour, le lien Lydia est ce qui reçoit l'argent :
/// deux annonces avec le même lien sont la même personne. L'identifiant est gardé à côté, pour la photo et « Masquer ».
/// Même contenu que `DonorMemory.kt` (application Android).
public struct KnownPerson: Codable, Equatable {
    public var link: String
    public var id: String
    public var name: String
    public var thanks: String
    public var photoTag: String
    /// Favoris : date d'ajout. Croisés : dernier passage, arrondi à l'heure. En secondes depuis 1970.
    public var time: Double

    public init(link: String, id: String, name: String, thanks: String, photoTag: String, time: Double) {
        self.link = link
        self.id = id
        self.name = name
        self.thanks = thanks
        self.photoTag = photoTag
        self.time = time
    }
}

/// Ce que la recherche Bluetooth sait d'une personne vue à l'instant.
public struct SeenPerson: Equatable {
    public var link: String
    public var id: String
    public var name: String
    public var thanks: String
    public var photoTag: String
    /// Le receveur accepte d'apparaître dans les listes « croisés récemment » (6e champ du signal).
    public var listed: Bool
    /// À moins de 10 m environ (« Très proche » ou « Proche »).
    public var near: Bool

    public init(link: String, id: String, name: String, thanks: String, photoTag: String, listed: Bool, near: Bool) {
        self.link = link
        self.id = id
        self.name = name
        self.thanks = thanks
        self.photoTag = photoTag
        self.listed = listed
        self.near = near
    }
}

/// Règles des favoris et de la liste « Croisés récemment ».
///
/// Garde-fous (décision de Jérôme, 12 décembre 2026) : aucune position, aucune heure précise
/// (heure arrondie, affichage « ce matin », « hier soir »…), effacement au bout de 48 h (24 h jusqu'au 15 déc. 2026), rien au-delà de 10 m,
/// aucune notification, et un receveur peut refuser d'apparaître dans ces listes.
public enum PeopleMemory {
    /// 48 heures, choix de Jérôme (15 déc. 2026, d'abord 24 h). Garde-fou : jamais plus.
    public static let crossedKeepSeconds: Double = 48 * 3600

    public static func roundToHour(_ t: Double) -> Double {
        (t / 3600).rounded(.down) * 3600
    }

    /// Les croisés de moins de 48 h, le plus récent en tête.
    public static func fresh(_ crossed: [KnownPerson], now: Double) -> [KnownPerson] {
        crossed.filter { $0.time >= now - crossedKeepSeconds }.sorted { $0.time > $1.time }
    }

    /// Met à jour les croisés avec les personnes vues à l'instant. Renvoie nil si rien ne change.
    /// Une personne qui a refusé la liste en est retirée ; au-delà de 10 m, elle n'est pas ajoutée.
    public static func noteCrossed(_ crossed: [KnownPerson], seen: [SeenPerson], now: Double) -> [KnownPerson]? {
        let hour = roundToHour(now)
        var list = crossed
        var changed = false
        for p in seen {
            let link = p.link.trimmingCharacters(in: .whitespacesAndNewlines)
            if link.isEmpty { continue }
            let index = list.firstIndex { $0.link == link }
            if !p.listed {
                if let i = index { list.remove(at: i); changed = true }
                continue
            }
            if !p.near { continue }
            let next = KnownPerson(link: link, id: p.id, name: p.name, thanks: p.thanks, photoTag: p.photoTag, time: hour)
            if let i = index {
                if list[i] != next { list[i] = next; changed = true }
            } else {
                list.append(next)
                changed = true
            }
        }
        return changed ? list : nil
    }

    /// Prénom, message et photo des favoris recroisés, tels qu'ils sont aujourd'hui. Renvoie nil si rien ne change.
    public static func refreshFavorites(_ favorites: [KnownPerson], seen: [SeenPerson]) -> [KnownPerson]? {
        var changed = false
        let updated = favorites.map { f -> KnownPerson in
            guard let p = seen.first(where: { $0.link.trimmingCharacters(in: .whitespacesAndNewlines) == f.link }) else { return f }
            var next = f
            next.id = p.id
            next.name = p.name
            next.thanks = p.thanks
            if !p.photoTag.isEmpty { next.photoTag = p.photoTag }
            if next != f { changed = true }
            return next
        }
        return changed ? updated : nil
    }

    /// Textes du moment de passage, volontairement flous, dans l'ordre de `moment(of:now:calendar:)`.
    public static let momentLabels = [
        "Près de vous cette nuit", "Près de vous ce matin", "Près de vous cet après-midi", "Près de vous ce soir",
        "Près de vous hier soir", "Près de vous hier après-midi", "Près de vous hier matin",
        "Près de vous avant-hier",
    ]

    /// 0 cette nuit, 1 ce matin, 2 cet après-midi, 3 ce soir, 4 hier soir, 5 hier après-midi, 6 hier matin,
    /// 7 avant-hier (la liste garde 48 h).
    public static func moment(of time: Date, now: Date = Date(), calendar: Calendar = .current) -> Int {
        let h = calendar.component(.hour, from: time)
        if calendar.isDate(time, inSameDayAs: now) {
            if h < 6 { return 0 }
            if h < 12 { return 1 }
            if h < 18 { return 2 }
            return 3
        }
        let yesterday = calendar.date(byAdding: .day, value: -1, to: now).map { calendar.isDate(time, inSameDayAs: $0) } ?? true
        if !yesterday { return 7 }
        if h >= 18 { return 4 }
        if h >= 12 { return 5 }
        return 6
    }
}
