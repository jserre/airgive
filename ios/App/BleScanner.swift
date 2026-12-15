import CoreBluetooth
import Foundation
import UIKit
import AirGiveCore

/// Recherche Bluetooth côté donneur, uniquement quand l'app est à l'écran.
///
/// Écoute le signal émis par l'application Android (voir `ReceiverBeaconService.kt`), trie les personnes
/// par force du signal et les retire après 15 s sans signal. Télécharge leur photo par une courte connexion.
final class BleScanner: NSObject, CBCentralManagerDelegate, CBPeripheralDelegate {

    /// Mêmes identifiants que `PhotoShare.kt`.
    static let photoService = CBUUID(string: "7A1E0001-5C2B-4C8E-9A6F-0A1B2C3D4E5F")
    static let photoCharacteristic = CBUUID(string: "7A1E0002-5C2B-4C8E-9A6F-0A1B2C3D4E5F")
    /// Profil complet, lu par connexion quand seul le « signal court » est reçu (voir `docs/signal-court.md`).
    static let profileCharacteristic = CBUUID(string: "7A1E0003-5C2B-4C8E-9A6F-0A1B2C3D4E5F")

    private static let lostAfter: TimeInterval = 15
    private static let photoTimeout: TimeInterval = 20
    private static let connectTimeout: TimeInterval = 8
    /// Attente avant un nouvel essai de photo, comptée à partir de la fin de l'essai raté : courte d'abord,
    /// puis plus longue (comme Android 0.9.17). Une connexion qui vient d'échouer a besoin d'un court répit.
    private static let photoRetryDelays: [TimeInterval] = [2, 5, 10, 30]
    private static let profileRetryAfter: TimeInterval = 6
    private static let photoMaxBytes = 60_000

    var onUpdate: (([NearbyReceiver]) -> Void)?
    var onProblem: ((ScanProblem?) -> Void)?

    private struct Seen {
        var profile: BeaconProfile
        var rssi: Double
        var lastSeen: Date
        var connectable: Bool
        var payloadBytes: Int
    }

    private var central: CBCentralManager?
    private var seen: [String: Seen] = [:]
    /// Profils déjà connus, par empreinte : un signal court dont l'empreinte est connue se passe de connexion.
    private var known: [UInt32: BeaconProfile] = [:]
    /// Dernière personne reconnue derrière chaque émetteur, pour ne pas la perdre pendant une relecture du profil.
    private var owner: [UUID: String] = [:]
    private var timer: Timer?
    private var wantScan = false
    private var scanning = false

    // Compteurs affichés dans l'écran Diagnostic.
    private(set) var signalsHeard = 0
    private(set) var airGiveSignals = 0
    private(set) var unreadableSignals = 0
    private(set) var largestMessageBytes = 0
    private(set) var photosReceived = 0
    private(set) var shortSignals = 0
    private(set) var profilesRead = 0

    /// Le nom de cet appel a changé avec Xcode 26 : on accepte les deux pour pouvoir compiler partout.
    private static var extendedSupported: Bool {
        #if compiler(>=6.2)
        return CBCentralManager.supports(.extendedScanAndConnect)
        #else
        return CBCentralManager.supportsFeatures(.extendedScanAndConnect)
        #endif
    }

    // MARK: État, pour l'écran Diagnostic

    static var authorization: CBManagerAuthorization { CBCentralManager.authorization }

    static var authorizationLabel: String {
        switch authorization {
        case .allowedAlways: return "accordée"
        case .denied: return "refusée"
        case .restricted: return "bloquée par une restriction du téléphone"
        case .notDetermined: return "pas encore demandée"
        @unknown default: return "inconnue"
        }
    }

    var stateLabel: String {
        guard let central = central else { return "pas encore démarré" }
        switch central.state {
        case .poweredOn: return scanning ? "allumé, recherche en cours" : "allumé"
        case .poweredOff: return "éteint"
        case .unauthorized: return "non autorisé"
        case .unsupported: return "absent de cet appareil"
        case .resetting: return "en cours de redémarrage"
        case .unknown: return "en attente"
        @unknown default: return "inconnu"
        }
    }

    /// L'iPhone sait-il lire la « diffusion étendue » qu'émet l'application Android ? nil tant que le Bluetooth n'est pas prêt.
    var readsExtendedAdvertising: Bool? {
        guard let central = central, central.state == .poweredOn else { return nil }
        return BleScanner.extendedSupported
    }

    // MARK: Démarrage et arrêt

    func start() {
        wantScan = true
        switch BleScanner.authorization {
        case .notDetermined:
            // On explique d'abord, à l'écran, pourquoi le Bluetooth est nécessaire.
            if central == nil { onProblem?(.needPermission) } else { handleState() }
        case .denied, .restricted:
            onProblem?(.denied)
        default:
            ensureCentral()
        }
    }

    /// Fait apparaître la demande d'autorisation du téléphone.
    func requestPermission() {
        wantScan = true
        ensureCentral()
    }

    private func ensureCentral() {
        if central != nil {
            handleState()
        } else {
            central = CBCentralManager(delegate: self, queue: nil, options: [CBCentralManagerOptionShowPowerAlertKey: false])
        }
    }

    func stop() {
        wantScan = false
        if scanning { EventLog.shared.log("Recherche arrêtée") }
        endScan()
        cancelFetch()
        seen.removeAll()
        owner.removeAll()
    }

    private func endScan() {
        timer?.invalidate()
        timer = nil
        if let central = central, central.state == .poweredOn { central.stopScan() }
        scanning = false
    }

    func centralManagerDidUpdateState(_ central: CBCentralManager) {
        handleState()
    }

    private func handleState() {
        guard let central = central else { return }
        switch central.state {
        case .poweredOn:
            onProblem?(nil)
            beginScan()
        case .poweredOff:
            endScan()
            seen.removeAll()
            onUpdate?([])
            onProblem?(.bluetoothOff)
        case .unauthorized:
            endScan()
            onProblem?(.denied)
        case .unsupported:
            onProblem?(.unsupported)
        default:
            break
        }
    }

    private func beginScan() {
        guard wantScan, !scanning, let central = central, central.state == .poweredOn else { return }
        // Tous les signaux, avec répétitions : c'est ce qui permet de suivre la distance et la confirmation du don.
        central.scanForPeripherals(withServices: nil, options: [CBCentralManagerScanOptionAllowDuplicatesKey: true])
        scanning = true
        let extended = BleScanner.extendedSupported
        EventLog.shared.log("Recherche démarrée (lecture de la diffusion étendue : \(extended ? "oui" : "non"))")
        timer?.invalidate()
        timer = Timer.scheduledTimer(withTimeInterval: 1, repeats: true) { [weak self] _ in self?.publish() }
    }

    // MARK: Signaux reçus

    func centralManager(
        _ central: CBCentralManager, didDiscover peripheral: CBPeripheral,
        advertisementData: [String: Any], rssi RSSI: NSNumber
    ) {
        signalsHeard += 1
        guard let data = advertisementData[CBAdvertisementDataManufacturerDataKey] as? Data else { return }
        let bytes = [UInt8](data)
        let connectable = (advertisementData[CBAdvertisementDataIsConnectable] as? NSNumber)?.boolValue ?? false
        let measured = RSSI.doubleValue

        // Signal complet (diffusion étendue) : tout le profil est dans le message.
        if let profile = BeaconPayload.decode(manufacturerData: data) {
            airGiveSignals += 1
            largestMessageBytes = max(largestMessageBytes, bytes.count - 2)
            remember(profile, tag: ShortBeacon.tag(ofPayload: Array(bytes.dropFirst(2))))
            note(profile, peripheral: peripheral, measured: measured, connectable: connectable, payloadBytes: bytes.count - 2)
            return
        }

        // Signal court : seulement l'empreinte du profil. Profil déjà connu, ou à lire par une courte connexion.
        if let tag = ShortBeacon.decode(manufacturerData: data) {
            shortSignals += 1
            if let profile = known[tag] {
                note(profile, peripheral: peripheral, measured: measured, connectable: connectable, payloadBytes: bytes.count - 2)
            } else {
                // Le profil vient de changer (un don, par exemple) : on garde la personne à l'écran le temps de le relire.
                if let id = owner[peripheral.identifier], var s = seen[id] {
                    s.lastSeen = Date()
                    seen[id] = s
                }
                if connectable { maybeFetchProfile(peripheral, tag: tag, measured: measured) }
            }
            return
        }

        // Signal marqué 0xFFFF mais illisible : utile pour comprendre un message tronqué par l'iPhone.
        if bytes.count >= 2, bytes[0] == 0xFF, bytes[1] == 0xFF { unreadableSignals += 1 }
    }

    private func remember(_ profile: BeaconProfile, tag: UInt32) {
        if known.count > 200 { known.removeAll() }
        known[tag] = profile
    }

    /// Enregistre un signal reçu pour une personne dont le profil est connu.
    private func note(
        _ profile: BeaconProfile, peripheral: CBPeripheral, measured: Double, connectable: Bool, payloadBytes: Int
    ) {
        owner[peripheral.identifier] = profile.id
        let valid = measured < 0 // 127 : mesure indisponible
        if var s = seen[profile.id] {
            // Lissage du signal pour éviter que la liste saute à chaque mesure.
            if valid { s.rssi = s.rssi * 0.7 + measured * 0.3 }
            s.profile = profile
            s.lastSeen = Date()
            s.connectable = connectable
            s.payloadBytes = payloadBytes
            seen[profile.id] = s
        } else {
            EventLog.shared.log("Personne détectée, signal \(Int(measured)) dBm, message de \(payloadBytes) octets")
            seen[profile.id] = Seen(
                profile: profile, rssi: valid ? measured : -90, lastSeen: Date(),
                connectable: connectable, payloadBytes: payloadBytes
            )
        }
        if !profile.photoTag.isEmpty, connectable, PhotoCache.cached(id: profile.id, tag: profile.photoTag) == nil {
            maybeFetch(peripheral, id: profile.id, tag: profile.photoTag)
        }
    }

    private func publish() {
        let now = Date()
        for (id, s) in seen where now.timeIntervalSince(s.lastSeen) > BleScanner.lostAfter {
            EventLog.shared.log("Personne perdue (15 s sans signal, dernier \(Int(s.rssi)) dBm)")
            seen[id] = nil
        }
        let list = seen.values.sorted { $0.rssi > $1.rssi }.map { s -> NearbyReceiver in
            let photo = s.profile.photoTag.isEmpty ? nil : PhotoCache.cached(id: s.profile.id, tag: s.profile.photoTag)
            return NearbyReceiver(
                id: s.profile.id,
                name: s.profile.name.trimmingCharacters(in: .whitespaces).isEmpty ? "?" : s.profile.name,
                proximity: Proximity.of(rssi: s.rssi),
                thanks: s.profile.thanks,
                lydiaLink: s.profile.link,
                rssi: Int(s.rssi),
                donationSeq: s.profile.donationSeq,
                lastDonationCents: s.profile.lastDonationCents,
                confirms: s.profile.confirms,
                photoURL: photo,
                photoExpected: !s.profile.photoTag.isEmpty && s.connectable,
                photoTag: s.profile.photoTag,
                listed: !s.profile.unlisted
            )
        }
        onUpdate?(list)
    }

    // MARK: Profil et photo
    //
    // Signal court : on se connecte pour lire le profil, puis, dans la même connexion, la photo s'il y en a une.
    //
    // Le signal est trop petit pour une photo : on se connecte brièvement au téléphone de la personne.
    // On annonce la taille de paquet possible, on s'abonne, et le téléphone pousse la photo :
    // d'abord 4 octets (la taille totale), puis les données. Une seule photo à la fois.

    private struct Fetch {
        let key: String
        /// Personne et empreinte de la photo attendue (vides tant que le profil n'est pas lu).
        var id: String
        var tag: String
        let peripheral: CBPeripheral
        /// Empreinte du profil à lire d'abord (signal court), nil quand il ne reste que la photo à recevoir.
        var profileTag: UInt32? = nil
        var measured: Double = -90
        let startedAt = Date()
        var buffer = Data()
        var expected = -1
    }

    private var fetch: Fetch?
    private var retryAfter: [String: Date] = [:]
    /// Essais de photo ratés d'affilée, par personne et empreinte.
    private var photoFailures: [String: Int] = [:]
    private var timeouts: [DispatchWorkItem] = []

    private func maybeFetch(_ peripheral: CBPeripheral, id: String, tag: String) {
        // L'attente avant le prochain essai est fixée à la fin de celui-ci (finishFetch).
        begin(Fetch(key: id + "/" + tag, id: id, tag: tag, peripheral: peripheral), retryAfter: BleScanner.photoTimeout)
    }

    private func maybeFetchProfile(_ peripheral: CBPeripheral, tag: UInt32, measured: Double) {
        begin(
            Fetch(key: "profil/\(tag)", id: "", tag: "", peripheral: peripheral, profileTag: tag, measured: measured),
            retryAfter: BleScanner.profileRetryAfter
        )
    }

    private func begin(_ f: Fetch, retryAfter delay: TimeInterval) {
        guard fetch == nil, let central = central, central.state == .poweredOn else { return }
        let key = f.key
        if let until = retryAfter[key], until > Date() { return }
        retryAfter[key] = Date().addingTimeInterval(delay)
        fetch = f
        f.peripheral.delegate = self
        central.connect(f.peripheral, options: nil)
        after(BleScanner.connectTimeout, key: key) { [weak self] in
            guard let self = self, self.fetch?.peripheral.state != .connected else { return }
            self.finishFetch(problem: "pas de connexion en 8 s")
        }
        after(BleScanner.photoTimeout, key: key) { [weak self] in self?.finishFetch(problem: "délai dépassé") }
    }

    private func after(_ delay: TimeInterval, key: String, _ action: @escaping () -> Void) {
        let item = DispatchWorkItem { [weak self] in
            guard self?.fetch?.key == key else { return }
            action()
        }
        timeouts.append(item)
        DispatchQueue.main.asyncAfter(deadline: .now() + delay, execute: item)
    }

    private func isCurrent(_ peripheral: CBPeripheral) -> Bool {
        fetch?.peripheral.identifier == peripheral.identifier
    }

    private func cancelFetch() {
        guard fetch != nil else { return }
        finishFetch(problem: "recherche arrêtée")
    }

    /// `quiet` : fin normale sans photo à recevoir (profil lu, pas de photo ou photo déjà en mémoire).
    private func finishFetch(problem: String?, quiet: Bool = false) {
        guard let f = fetch else { return }
        fetch = nil
        timeouts.forEach { $0.cancel() }
        timeouts.removeAll()
        let ms = Int(Date().timeIntervalSince(f.startedAt) * 1000)
        // Photo : essai suivant après 2, 5, 10 puis 30 s ; rien à attendre après une réussite.
        if !quiet, f.profileTag == nil, !f.tag.isEmpty {
            let photoKey = f.id + "/" + f.tag
            if problem == nil, !f.buffer.isEmpty, UIImage(data: f.buffer) != nil {
                photoFailures[photoKey] = nil
                retryAfter[photoKey] = nil
            } else {
                let n = photoFailures[photoKey] ?? 0
                photoFailures[photoKey] = n + 1
                let delays = BleScanner.photoRetryDelays
                retryAfter[photoKey] = Date().addingTimeInterval(delays[min(n, delays.count - 1)])
            }
        }
        if quiet {
            // Rien à noter : la lecture du profil a déjà été journalisée.
        } else if f.profileTag != nil {
            EventLog.shared.log("Profil non lu après \(ms) ms (\(problem ?? "raison inconnue"))")
        } else if problem == nil, !f.buffer.isEmpty, UIImage(data: f.buffer) != nil {
            PhotoCache.save(f.buffer, id: f.id, tag: f.tag)
            ReceiverPicture.forget(PhotoCache.file(id: f.id, tag: f.tag))
            photosReceived += 1
            EventLog.shared.log("Photo reçue (\(f.buffer.count) octets en \(ms) ms)")
        } else {
            EventLog.shared.log("Photo non reçue après \(ms) ms (\(problem ?? "image illisible"), \(f.buffer.count) octets reçus)")
        }
        central?.cancelPeripheralConnection(f.peripheral)
    }

    func centralManager(_ central: CBCentralManager, didConnect peripheral: CBPeripheral) {
        guard isCurrent(peripheral) else { central.cancelPeripheralConnection(peripheral); return }
        peripheral.delegate = self
        peripheral.discoverServices([BleScanner.photoService])
    }

    func centralManager(_ central: CBCentralManager, didFailToConnect peripheral: CBPeripheral, error: Error?) {
        if isCurrent(peripheral) { finishFetch(problem: "connexion refusée") }
    }

    func centralManager(_ central: CBCentralManager, didDisconnectPeripheral peripheral: CBPeripheral, error: Error?) {
        if isCurrent(peripheral) { finishFetch(problem: "connexion coupée") }
    }

    func peripheral(_ peripheral: CBPeripheral, didDiscoverServices error: Error?) {
        guard isCurrent(peripheral) else { return }
        guard let service = peripheral.services?.first(where: { $0.uuid == BleScanner.photoService }) else {
            finishFetch(problem: "service AirGive absent"); return
        }
        peripheral.discoverCharacteristics([BleScanner.photoCharacteristic, BleScanner.profileCharacteristic], for: service)
    }

    func peripheral(_ peripheral: CBPeripheral, didDiscoverCharacteristicsFor service: CBService, error: Error?) {
        guard isCurrent(peripheral), let f = fetch else { return }
        if f.profileTag != nil {
            guard let ch = service.characteristics?.first(where: { $0.uuid == BleScanner.profileCharacteristic }) else {
                finishFetch(problem: "profil absent : application Android trop ancienne"); return
            }
            peripheral.readValue(for: ch)
            return
        }
        startPhoto(peripheral, service: service)
    }

    private func startPhoto(_ peripheral: CBPeripheral, service: CBService) {
        guard let ch = service.characteristics?.first(where: { $0.uuid == BleScanner.photoCharacteristic }) else {
            finishFetch(problem: "service photo absent"); return
        }
        if ch.properties.contains(.write) {
            // On annonce la taille de paquet que cette connexion accepte : la photo arrive plus vite.
            let packet = max(20, min(509, peripheral.maximumWriteValueLength(for: .withoutResponse)))
            peripheral.writeValue(Data([UInt8(packet >> 8), UInt8(packet & 0xFF)]), for: ch, type: .withResponse)
        } else {
            peripheral.setNotifyValue(true, for: ch)
        }
    }

    func peripheral(_ peripheral: CBPeripheral, didWriteValueFor characteristic: CBCharacteristic, error: Error?) {
        guard isCurrent(peripheral) else { return }
        // Même si l'annonce a échoué, on s'abonne : la photo arrivera par petits paquets.
        peripheral.setNotifyValue(true, for: characteristic)
    }

    func peripheral(_ peripheral: CBPeripheral, didUpdateNotificationStateFor characteristic: CBCharacteristic, error: Error?) {
        guard isCurrent(peripheral) else { return }
        if error != nil { finishFetch(problem: "abonnement refusé") }
    }

    func peripheral(_ peripheral: CBPeripheral, didUpdateValueFor characteristic: CBCharacteristic, error: Error?) {
        guard isCurrent(peripheral), var f = fetch else { return }
        if characteristic.uuid == BleScanner.profileCharacteristic {
            guard let advertised = f.profileTag else { return }
            guard error == nil, let raw = characteristic.value,
                  let profile = BeaconPayload.decode(payload: [UInt8](raw))
            else { finishFetch(problem: "profil illisible"); return }
            let ms = Int(Date().timeIntervalSince(f.startedAt) * 1000)
            profilesRead += 1
            EventLog.shared.log("Profil lu par connexion (\(raw.count) octets en \(ms) ms)")
            // Sous l'empreinte annoncée et sous l'empreinte réelle : elles diffèrent si le profil a changé entre-temps.
            remember(profile, tag: advertised)
            remember(profile, tag: ShortBeacon.tag(ofPayload: [UInt8](raw)))
            f.profileTag = nil
            let needsPhoto = !profile.photoTag.isEmpty && PhotoCache.cached(id: profile.id, tag: profile.photoTag) == nil
            let photoService = peripheral.services?.first(where: { $0.uuid == BleScanner.photoService })
            if needsPhoto, let service = photoService {
                // Même connexion : on enchaîne sur la photo.
                f.id = profile.id
                f.tag = profile.photoTag
                fetch = f
                note(profile, peripheral: peripheral, measured: f.measured, connectable: true, payloadBytes: raw.count)
                startPhoto(peripheral, service: service)
            } else {
                fetch = f
                note(profile, peripheral: peripheral, measured: f.measured, connectable: true, payloadBytes: raw.count)
                finishFetch(problem: nil, quiet: true)
            }
            return
        }
        guard let value = characteristic.value else { return }
        var body = value
        if f.expected < 0 {
            guard value.count >= 4 else { return }
            let b = [UInt8](value.prefix(4))
            f.expected = Int(b[0]) << 24 | Int(b[1]) << 16 | Int(b[2]) << 8 | Int(b[3])
            if f.expected <= 0 || f.expected > BleScanner.photoMaxBytes {
                finishFetch(problem: "taille annoncée invalide (\(f.expected))"); return
            }
            body = value.dropFirst(4)
        }
        f.buffer.append(body)
        fetch = f
        if f.buffer.count >= f.expected { finishFetch(problem: nil) }
    }
}
