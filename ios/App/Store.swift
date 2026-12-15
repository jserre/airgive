import Foundation
import AirGiveCore

/// Stockage local uniquement. Rien ne quitte le téléphone.
final class Store {
    static let shared = Store()
    private let defaults = UserDefaults.standard

    /// Email du donneur : demandé au premier don, reste sur ce téléphone, n'est transmis qu'à Lydia.
    var donorEmail: String {
        get { defaults.string(forKey: "donor_email") ?? "" }
        set { defaults.set(newValue, forKey: "donor_email") }
    }

    /// Le donneur paie les frais Lydia (par défaut) ou ils sont retirés du don.
    var donorPaysFees: Bool {
        get { defaults.object(forKey: "donor_pays_fees") == nil ? true : defaults.bool(forKey: "donor_pays_fees") }
        set { defaults.set(newValue, forKey: "donor_pays_fees") }
    }

    /// Le donneur a déjà répondu à la question « qui paie les frais Lydia ? » (posée au premier don).
    var feesChosen: Bool {
        get { defaults.bool(forKey: "fees_chosen") }
        set { defaults.set(newValue, forKey: "fees_chosen") }
    }

    /// Mode démo : personnes fictives. Activé d'office dans le simulateur, qui n'a pas de Bluetooth.
    var demo: Bool {
        get {
            if defaults.object(forKey: "demo") != nil { return defaults.bool(forKey: "demo") }
            #if targetEnvironment(simulator)
            return true
            #else
            return false
            #endif
        }
        set { defaults.set(newValue, forKey: "demo") }
    }

    /// Le donneur a déjà lancé « Démo / Tester un don » : le bouton de la liste n'est plus proposé (le menu le garde).
    var trialSeen: Bool {
        get { defaults.bool(forKey: "trial_seen") }
        set { defaults.set(newValue, forKey: "trial_seen") }
    }

    /// La flèche « Touchez le profil » de la démo a servi : on ne la montre qu'une fois.
    var trialHintSeen: Bool {
        get { defaults.bool(forKey: "trial_hint_seen") }
        set { defaults.set(newValue, forKey: "trial_hint_seen") }
    }

    /// Version des conditions d'utilisation acceptée sur ce téléphone (0 = jamais).
    var termsAccepted: Int {
        get { defaults.integer(forKey: "terms_accepted") }
        set { defaults.set(newValue, forKey: "terms_accepted") }
    }

    /// Identifiants des personnes masquées sur ce téléphone.
    var hiddenReceivers: Set<String> {
        get { Set(defaults.stringArray(forKey: "hidden_receivers") ?? []) }
        set { defaults.set(Array(newValue).sorted(), forKey: "hidden_receivers") }
    }

    // MARK: Favoris et personnes croisées (voir PeopleMemory, dans AirGiveCore)

    /// Favoris, choisis par le donneur, gardés jusqu'à ce qu'il les retire.
    var favorites: [KnownPerson] {
        get { people("favoris") }
        set { setPeople(newValue, "favoris") }
    }

    /// Personnes croisées, telles qu'enregistrées : l'effacement après 48 h se fait à la lecture (AppModel).
    var crossed: [KnownPerson] {
        get { people("croises") }
        set { setPeople(newValue, "croises") }
    }

    /// Le donneur peut couper la liste des croisés (activée par défaut). La couper l'efface.
    var keepCrossed: Bool {
        get { defaults.object(forKey: "keep_crossed") == nil ? true : defaults.bool(forKey: "keep_crossed") }
        set {
            defaults.set(newValue, forKey: "keep_crossed")
            if !newValue { crossed = [] }
        }
    }

    private func people(_ key: String) -> [KnownPerson] {
        guard let data = defaults.data(forKey: key),
              let list = try? JSONDecoder().decode([KnownPerson].self, from: data)
        else { return [] }
        return list
    }

    private func setPeople(_ list: [KnownPerson], _ key: String) {
        if list.isEmpty { defaults.removeObject(forKey: key); return }
        if let data = try? JSONEncoder().encode(list) { defaults.set(data, forKey: key) }
    }

    // MARK: Dossiers

    private static func folder(_ name: String) -> URL {
        let base = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask).first
            ?? FileManager.default.temporaryDirectory
        let dir = base.appendingPathComponent(name, isDirectory: true)
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        return dir
    }

    static let dataFolder = folder("airgive")
    static let photoFolder = folder("photos")

    // MARK: Historique des dons

    private var givenFile: URL { Store.dataFolder.appendingPathComponent("dons.json") }

    /// Du plus récent au plus ancien.
    func givenHistory() -> [Given] {
        guard let data = try? Data(contentsOf: givenFile),
              let all = try? JSONDecoder().decode([Given].self, from: data)
        else { return [] }
        return all.sorted { $0.id > $1.id }
    }

    private func saveGiven(_ all: [Given]) {
        guard let data = try? JSONEncoder().encode(all) else { return }
        try? data.write(to: givenFile, options: .atomic)
    }

    func addGiven(receiverId: String, name: String, cents: Int, fees: Bool, seq: Int) -> Given {
        let g = Given(
            id: Int64(Date().timeIntervalSince1970 * 1000), receiverId: receiverId, name: name,
            cents: cents, fees: fees, status: .waiting, seq: seq
        )
        saveGiven(givenHistory() + [g])
        return g
    }

    func updateGiven(id: Int64, status: Given.Status) {
        var all = givenHistory()
        guard let i = all.firstIndex(where: { $0.id == id }) else { return }
        all[i].status = status
        saveGiven(all)
    }
}

/// Journal technique, gardé sur le téléphone pour comprendre un problème Bluetooth.
/// Il ne contient jamais le prénom, le lien ni la photo des personnes détectées.
final class EventLog {
    static let shared = EventLog()
    private static let maxLines = 300
    private var file: URL { Store.dataFolder.appendingPathComponent("journal.txt") }
    private(set) var lines: [String] = []
    private let stamp: DateFormatter = {
        let f = DateFormatter()
        f.locale = Locale(identifier: "fr_FR")
        f.dateFormat = "dd/MM HH:mm:ss"
        return f
    }()

    private init() {
        if let text = try? String(contentsOf: file, encoding: .utf8) {
            lines = text.split(separator: "\n").map(String.init)
        }
    }

    func log(_ message: String) {
        lines.append("\(stamp.string(from: Date())) · \(message)")
        if lines.count > EventLog.maxLines { lines.removeFirst(lines.count - EventLog.maxLines) }
        try? lines.joined(separator: "\n").write(to: file, atomically: true, encoding: .utf8)
    }

    func clear() {
        lines = []
        try? FileManager.default.removeItem(at: file)
    }
}

/// Photos des personnes croisées, gardées sur le téléphone du donneur.
enum PhotoCache {
    private static let keepSeconds: Double = 365 * 24 * 3600

    static func file(id: String, tag: String) -> URL {
        let safe = (id + "_" + tag).filter { $0.isLetter || $0.isNumber || $0 == "_" || $0 == "-" }
        return Store.photoFolder.appendingPathComponent(safe + ".img")
    }

    /// La photo déjà téléchargée, si elle existe. Repousse l'échéance des 12 mois (une fois par jour au plus).
    static func cached(id: String, tag: String) -> URL? {
        let url = file(id: id, tag: tag)
        guard let attrs = try? FileManager.default.attributesOfItem(atPath: url.path),
              let size = attrs[.size] as? NSNumber, size.intValue > 0
        else { return nil }
        if let modified = attrs[.modificationDate] as? Date, Date().timeIntervalSince(modified) > 24 * 3600 {
            try? FileManager.default.setAttributes([.modificationDate: Date()], ofItemAtPath: url.path)
        }
        return url
    }

    /// Une seule photo gardée par personne.
    static func save(_ data: Data, id: String, tag: String) {
        let prefix = file(id: id, tag: "").deletingPathExtension().lastPathComponent
        for url in all() where url.lastPathComponent.hasPrefix(prefix) {
            try? FileManager.default.removeItem(at: url)
        }
        try? data.write(to: file(id: id, tag: tag), options: .atomic)
    }

    private static func all() -> [URL] {
        (try? FileManager.default.contentsOfDirectory(
            at: Store.photoFolder, includingPropertiesForKeys: [.contentModificationDateKey]
        )) ?? []
    }

    static var count: Int { all().count }

    static func clear() {
        all().forEach { try? FileManager.default.removeItem(at: $0) }
    }

    /// Efface les photos des personnes pas recroisées depuis 12 mois.
    static func purgeOld() {
        let limit = Date().addingTimeInterval(-keepSeconds)
        for url in all() {
            let modified = (try? url.resourceValues(forKeys: [.contentModificationDateKey]))?.contentModificationDate
            if let modified = modified, modified < limit { try? FileManager.default.removeItem(at: url) }
        }
    }
}
