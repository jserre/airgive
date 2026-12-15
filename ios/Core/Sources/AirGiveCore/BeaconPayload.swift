import Foundation

/// Profil d'un receveur, tel qu'il est émis en Bluetooth par l'application Android.
public struct BeaconProfile: Equatable {
    public var id: String
    public var link: String
    public var name: String
    public var thanks: String
    /// Numéro et montant du dernier don reçu (absents en diffusion réduite).
    public var donationSeq: Int?
    public var lastDonationCents: Int?
    /// Le receveur compte ses dons automatiquement : il pourra confirmer le don.
    public var confirms: Bool
    /// Empreinte de la photo à télécharger, vide s'il n'y en a pas.
    public var photoTag: String
    /// Le receveur refuse d'apparaître dans les listes « croisés récemment » des donneurs (6e champ).
    public var unlisted: Bool

    public init(
        id: String, link: String, name: String, thanks: String,
        donationSeq: Int? = nil, lastDonationCents: Int? = nil,
        confirms: Bool = false, photoTag: String = "", unlisted: Bool = false
    ) {
        self.id = id
        self.link = link
        self.name = name
        self.thanks = thanks
        self.donationSeq = donationSeq
        self.lastDonationCents = lastDonationCents
        self.confirms = confirms
        self.photoTag = photoTag
        self.unlisted = unlisted
    }
}

/// Format du message Bluetooth. Doit rester identique à `BeaconPayload.kt` (application Android).
///
/// Données « fabricant » avec l'identifiant 0xFFFF, puis : "AG" + version + champs UTF-8 séparés
/// par 0x1F : identifiant, lien Lydia, prénom, message, et « numéro,montant,confirme,photo,aperçu,hors-liste ».
/// Le lien `https://pay.lydia.me/l?t=XXX` est compacté en `~XXX`.
public enum BeaconPayload {
    public static let companyId: UInt16 = 0xFFFF
    static let separator: UInt8 = 0x1F
    static let magic: [UInt8] = [0x41, 0x47] // "AG"
    static let version: UInt8 = 1
    static let lydiaPrefix = "https://pay.lydia.me/l?t="

    /// Décode les données « fabricant » telles que l'iPhone les fournit :
    /// les deux premiers octets sont l'identifiant du fabricant (0xFFFF), le message suit.
    public static func decode(manufacturerData: Data) -> BeaconProfile? {
        let bytes = [UInt8](manufacturerData)
        guard bytes.count >= 2, bytes[0] == 0xFF, bytes[1] == 0xFF else { return nil }
        return decode(payload: Array(bytes.dropFirst(2)))
    }

    /// Décode le message seul, sans l'identifiant du fabricant.
    public static func decode(payload bytes: [UInt8]) -> BeaconProfile? {
        guard bytes.count >= 4, bytes[0] == magic[0], bytes[1] == magic[1], bytes[2] == version else { return nil }
        let parts = bytes[3...]
            .split(separator: separator, omittingEmptySubsequences: false)
            .map { String(decoding: $0, as: UTF8.self) }
        guard parts.count >= 2,
              !parts[0].trimmingCharacters(in: .whitespacesAndNewlines).isEmpty,
              !parts[1].trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
        else { return nil }
        let link = parts[1].hasPrefix("~") ? lydiaPrefix + parts[1].dropFirst() : parts[1]
        let last: [String]? = parts.count > 4
            ? parts[4].split(separator: ",", omittingEmptySubsequences: false).map(String.init)
            : nil
        func field(_ i: Int) -> String? {
            guard let last = last, i < last.count else { return nil }
            return last[i]
        }
        return BeaconProfile(
            id: parts[0],
            link: link,
            name: parts.count > 2 ? parts[2] : "",
            thanks: parts.count > 3 ? parts[3] : "",
            donationSeq: field(0).flatMap { Int($0) },
            lastDonationCents: field(1).flatMap { Int($0) },
            confirms: field(2) == "1",
            photoTag: field(3) ?? "",
            // Champ absent (diffusion réduite, ancienne version) : la personne apparaît, comme par défaut.
            unlisted: field(5) == "1"
        )
    }

    /// Fabrique un message au format Android. Sert aux tests : l'iPhone n'émet pas.
    public static func encode(_ p: BeaconProfile, withLast: Bool = true) -> [UInt8] {
        let link = p.link.hasPrefix(lydiaPrefix) && !p.link.dropFirst(lydiaPrefix.count).contains("&")
            ? "~" + p.link.dropFirst(lydiaPrefix.count)
            : p.link
        var fields = [p.id, link, p.name, p.thanks]
        if withLast {
            fields.append("\(p.donationSeq ?? 0),\(p.lastDonationCents ?? 0),\(p.confirms ? 1 : 0),\(p.photoTag),,\(p.unlisted ? 1 : 0)")
        }
        var out = magic + [version]
        for (i, f) in fields.enumerated() {
            if i > 0 { out.append(separator) }
            out += Array(f.utf8)
        }
        return out
    }
}

/// « Signal court » émis en plus par l'application Android, pour les appareils Apple qui ne lisent pas
/// la diffusion étendue (voir `docs/signal-court.md`).
///
/// Données « fabricant » 0xFFFF, puis : "AG" + version 2 + 4 octets, l'empreinte CRC-32 (poids fort en tête)
/// du profil complet. L'iPhone se connecte au téléphone du receveur pour lire ce profil, une seule fois
/// par empreinte : l'empreinte change dès que le profil change (nouveau don, nouveau prénom...).
public enum ShortBeacon {
    static let version: UInt8 = 2

    /// Empreinte annoncée par un signal court, ou nil si ce n'en est pas un.
    public static func decode(manufacturerData: Data) -> UInt32? {
        let b = [UInt8](manufacturerData)
        guard b.count >= 9, b[0] == 0xFF, b[1] == 0xFF,
              b[2] == BeaconPayload.magic[0], b[3] == BeaconPayload.magic[1], b[4] == version
        else { return nil }
        return UInt32(b[5]) << 24 | UInt32(b[6]) << 16 | UInt32(b[7]) << 8 | UInt32(b[8])
    }

    /// Empreinte d'un profil : CRC-32 (celui de `java.util.zip.CRC32`) du message complet, "AG" compris.
    public static func tag(ofPayload bytes: [UInt8]) -> UInt32 {
        var crc: UInt32 = 0xFFFF_FFFF
        for byte in bytes {
            crc ^= UInt32(byte)
            for _ in 0..<8 {
                crc = (crc & 1) == 1 ? (crc >> 1) ^ 0xEDB8_8320 : crc >> 1
            }
        }
        return crc ^ 0xFFFF_FFFF
    }

    /// Fabrique un signal court (sans l'identifiant du fabricant). Sert aux tests : l'iPhone n'émet pas.
    public static func encode(tag: UInt32) -> [UInt8] {
        BeaconPayload.magic + [version, UInt8(tag >> 24), UInt8((tag >> 16) & 0xFF), UInt8((tag >> 8) & 0xFF), UInt8(tag & 0xFF)]
    }
}
