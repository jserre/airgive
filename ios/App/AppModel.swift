import Foundation
import SwiftUI
import UIKit
import AirGiveCore

struct WebPage: Identifiable {
    let id = UUID()
    let url: URL
}

/// État de l'application : écran affiché, personnes proches, réglages et don en attente de confirmation.
final class AppModel: ObservableObject {
    @Published var screen: Screen = .list
    /// « Partager AirGive » : écran de démarrage et QR code pour installer l'app. Un toucher le referme.
    @Published var shareShown = false
    @Published var receivers: [NearbyReceiver] = []
    @Published var problem: ScanProblem?
    @Published var demo: Bool
    /// « Démo / Tester un don » : profil réel de Jérôme affiché à proximité (voir `Trial`). Non gardé à la fermeture.
    @Published var trial = false
    /// Fenêtre d'explication affichée avant d'entrer dans la démo.
    @Published var trialIntro = false
    /// Flèche animée « Touchez le profil », montrée à la première démo seulement.
    @Published var trialHintSeen = false
    /// « Rechercher à nouveau » : l'indicateur de recherche reste au moins une seconde, pour que l'appui se voie.
    @Published var searching = false
    @Published var email: String
    @Published var donorPaysFees: Bool
    @Published var feesChosen: Bool
    @Published var amountCents = Money.defaultAmountCents
    /// Dernier don confirmé par le téléphone du receveur.
    @Published var confirmedGivenId: Int64?
    /// Page Lydia ouverte par-dessus l'app.
    @Published var lydiaPage: WebPage?
    /// Page d'information (conditions, confidentialité) ouverte par-dessus l'app.
    @Published var infoPage: WebPage?
    /// Personnes masquées sur ce téléphone.
    @Published var hidden: Set<String> = []
    /// Court message affiché en bas de l'écran.
    @Published var notice: String?
    /// Favoris et personnes croisées depuis moins de 48 h, sans les personnes masquées.
    /// Les personnes fictives du mode démo n'y figurent qu'en mode démo.
    @Published var favorites: [KnownPerson] = []
    @Published var crossed: [KnownPerson] = []
    @Published var keepCrossed: Bool

    let store = Store.shared
    let scanner = BleScanner()

    /// Don en attente de confirmation par le téléphone du receveur (Bluetooth).
    private var awaiting: Given?
    /// Don pour lequel le donneur a déjà entendu les pièces (réponse « Oui ») : pas de second son à la confirmation.
    private var coinsHeardFor: Int64?
    private var pendingThanks: Screen?
    private var active = false

    init() {
        demo = store.demo
        email = store.donorEmail
        donorPaysFees = store.donorPaysFees
        feesChosen = store.feesChosen
        hidden = store.hiddenReceivers
        keepCrossed = store.keepCrossed
        trialHintSeen = store.trialHintSeen
        if store.termsAccepted < Moderation.termsVersion { screen = .terms }
        PhotoCache.purgeOld()
        // Reprend le dernier don non confirmé s'il est récent (app fermée entre-temps).
        if let last = store.givenHistory().first,
           last.status == .waiting || last.status == .declared,
           Date().timeIntervalSince(last.date) < Confirmation.windowSeconds {
            awaiting = last
        }
        scanner.onUpdate = { [weak self] list in
            guard let self = self, !self.demo, !self.trial else { return }
            self.receivers = list
            self.checkConfirmation(list)
            self.noteSeen(list)
        }
        scanner.onProblem = { [weak self] p in
            guard let self = self, !self.demo, !self.trial else { return }
            self.problem = p
        }
        refreshMemory()
        openStartScreenIfAsked()
    }

    // MARK: Recherche

    func resume() {
        active = true
        // La liste des croisés s'efface d'elle-même après 48 h : on la relit au retour dans l'app.
        refreshMemory()
        startSource()
    }

    func pause() {
        active = false
        scanner.stop()
    }

    private func startSource() {
        guard active else { return }
        if trial {
            scanner.stop()
            problem = nil
            receivers = [Trial.receiver]
            noteSeen(receivers)
        } else if demo {
            scanner.stop()
            problem = nil
            receivers = DemoData.receivers
            noteSeen(receivers)
        } else {
            scanner.start()
        }
    }

    func refresh() {
        guard !demo, !trial else { return }
        searching = true
        scanner.stop()
        receivers = []
        scanner.start()
        DispatchQueue.main.asyncAfter(deadline: .now() + 1.0) { [weak self] in self?.searching = false }
    }

    // MARK: Démo « Tester un don »

    /// Nouveau donneur (aucun don, démo jamais lancée) : la démo est proposée en bas de la liste.
    var showTrialButton: Bool {
        !trial && !demo && !store.trialSeen && store.givenHistory().isEmpty
    }

    /// Entrée dans la démo, après la fenêtre d'explication.
    func startTrial() {
        trialIntro = false
        store.trialSeen = true
        trial = true
        receivers = []
        screen = .list
        startSource()
        EventLog.shared.log("Démo « Tester un don » lancée")
    }

    /// Sortie de la démo (bandeau, croix ou menu). L'écran en cours reste affiché : un don commencé peut se terminer.
    func stopTrial() {
        guard trial else { return }
        trial = false
        receivers = []
        startSource()
        notice = "Mode démo terminé"
        EventLog.shared.log("Démo « Tester un don » quittée")
    }

    /// Bouton affiché avec un problème : demander l'autorisation, ou ouvrir les Réglages du téléphone.
    func fixProblem() {
        switch problem {
        case .needPermission:
            scanner.requestPermission()
        case .denied:
            if let url = URL(string: UIApplication.openSettingsURLString) { UIApplication.shared.open(url) }
        default:
            refresh()
        }
    }

    func setDemo(_ on: Bool) {
        trial = false
        demo = on
        store.demo = on
        receivers = []
        problem = nil
        refreshMemory()
        startSource()
    }

    // MARK: Réglages du donneur

    func setEmail(_ value: String) {
        email = String(value.trimmingCharacters(in: .whitespacesAndNewlines).prefix(120))
        store.donorEmail = email
    }

    func chooseFees(_ donorPays: Bool) {
        donorPaysFees = donorPays
        feesChosen = true
        store.donorPaysFees = donorPays
        store.feesChosen = true
    }

    // MARK: Conditions d'utilisation et modération

    /// Les personnes proches, sans celles que l'utilisateur a masquées.
    var visibleReceivers: [NearbyReceiver] { receivers.filter { !hidden.contains($0.id) } }

    func acceptTerms() {
        store.termsAccepted = Moderation.termsVersion
        screen = .list
    }

    func openInfo(_ address: String) {
        if let url = URL(string: address) { infoPage = WebPage(url: url) }
    }

    /// Masquer une personne : elle n'apparaît plus dans la liste de ce téléphone.
    func hide(_ receiver: NearbyReceiver, announce: Bool = true) {
        hidden.insert(receiver.id)
        store.hiddenReceivers = hidden
        // Elle disparaît aussi des favoris et des croisés.
        let link = receiver.key
        store.favorites = store.favorites.filter { $0.id != receiver.id && $0.link != link }
        store.crossed = store.crossed.filter { $0.id != receiver.id && $0.link != link }
        refreshMemory()
        EventLog.shared.log("Personne masquée")
        screen = .list
        if announce { notice = "\(receiver.name) est masqué. Annulable dans les Paramètres." }
    }

    /// Signaler : ouvre un e-mail déjà rempli vers l'éditeur, et masque la personne.
    func report(_ receiver: NearbyReceiver) {
        let format = DateFormatter()
        format.locale = Locale(identifier: "fr_FR")
        format.dateFormat = "dd/MM/yyyy HH:mm"
        let link = Moderation.reportMailto(name: receiver.name, id: receiver.id, date: format.string(from: Date()))
        hide(receiver, announce: false)
        EventLog.shared.log("Signalement préparé")
        guard let url = URL(string: link) else { return }
        UIApplication.shared.open(url, options: [:]) { [weak self] opened in
            if !opened {
                self?.notice = "Aucune application d'e-mail sur ce téléphone. Écrivez à \(Moderation.reportEmail)."
            }
        }
    }

    func clearHidden() {
        hidden = []
        store.hiddenReceivers = []
        notice = "Plus personne n'est masqué"
    }

    // MARK: Don

    /// La version la plus récente d'une personne affichée (sa photo peut être arrivée entre-temps).
    /// Une personne croisée ou favorite qui est de nouveau à côté reprend sa version en direct.
    func live(_ receiver: NearbyReceiver) -> NearbyReceiver {
        receivers.first { $0.id == receiver.id || (!receiver.key.isEmpty && $0.key == receiver.key) } ?? receiver
    }

    // MARK: Favoris et personnes croisées

    /// Relit favoris et croisés, et efface les croisés de plus de 48 h.
    func refreshMemory() {
        let all = store.crossed
        let kept = PeopleMemory.fresh(all, now: Date().timeIntervalSince1970)
        if kept.count != all.count { store.crossed = kept }
        let demo = self.demo
        let hidden = self.hidden
        func ok(_ k: KnownPerson) -> Bool { !hidden.contains(k.id) && k.id.hasPrefix("demo-") == demo }
        favorites = store.favorites.filter(ok)
        crossed = kept.filter(ok)
    }

    /// Appelé à chaque mise à jour de « Près de vous ». N'écrit que si quelque chose change.
    /// Seules comptent les personnes à moins de 10 m environ qui n'ont pas refusé la liste.
    private func noteSeen(_ list: [NearbyReceiver]) {
        let people = list.filter { !hidden.contains($0.id) }.map {
            SeenPerson(link: $0.key, id: $0.id, name: $0.name, thanks: $0.thanks, photoTag: $0.photoTag,
                       listed: $0.listed, near: $0.proximity != .far)
        }
        guard !people.isEmpty else { return }
        var changed = false
        if store.keepCrossed,
           let next = PeopleMemory.noteCrossed(store.crossed, seen: people, now: Date().timeIntervalSince1970) {
            store.crossed = next
            changed = true
        }
        if let next = PeopleMemory.refreshFavorites(store.favorites, seen: people) {
            store.favorites = next
            changed = true
        }
        if changed { refreshMemory() }
    }

    func isFavorite(_ r: NearbyReceiver) -> Bool {
        !r.key.isEmpty && favorites.contains { $0.link == r.key }
    }

    func toggleFavorite(_ r: NearbyReceiver) {
        let link = r.key
        guard !link.isEmpty else { return }
        var favs = store.favorites
        if favs.contains(where: { $0.link == link }) {
            favs.removeAll { $0.link == link }
            notice = "\(r.name) n'est plus dans vos favoris"
            EventLog.shared.log("Favori retiré")
        } else {
            // Favori ajouté depuis une fiche gardée en mémoire : on garde l'empreinte de photo déjà connue.
            let tag = r.photoTag.isEmpty
                ? ((store.favorites + store.crossed).first { $0.link == link }?.photoTag ?? "")
                : r.photoTag
            favs.append(KnownPerson(link: link, id: r.id, name: r.name, thanks: r.thanks, photoTag: tag,
                                    time: Date().timeIntervalSince1970))
            notice = "\(r.name) est dans vos favoris"
            EventLog.shared.log("Favori ajouté")
        }
        store.favorites = favs
        refreshMemory()
    }

    /// Fiche d'une personne gardée en mémoire : la version en direct si elle est à côté, sinon la version gardée.
    func person(_ k: KnownPerson, subtitle: String) -> NearbyReceiver {
        if let near = receivers.first(where: { $0.key == k.link }) { return near }
        return NearbyReceiver(
            id: k.id, name: k.name, proximity: .far, thanks: k.thanks, lydiaLink: k.link,
            photoURL: k.photoTag.isEmpty ? nil : PhotoCache.cached(id: k.id, tag: k.photoTag),
            photoTag: k.photoTag, subtitle: subtitle
        )
    }

    /// Les croisés qui ne sont plus à côté : les autres sont déjà dans « Près de vous ».
    var crossedAway: [KnownPerson] {
        crossed.filter { k in !receivers.contains { $0.key == k.link } }
    }

    func people(_ list: PeopleList) -> [NearbyReceiver] {
        switch list {
        case .favorites:
            return favorites
                .sorted { $0.name.lowercased() < $1.name.lowercased() }
                .map { person($0, subtitle: "Dans vos favoris") }
        case .crossed:
            return crossedAway.map {
                person($0, subtitle: PeopleMemory.momentLabels[PeopleMemory.moment(of: Date(timeIntervalSince1970: $0.time))])
            }
        }
    }

    func setKeepCrossed(_ on: Bool) {
        keepCrossed = on
        store.keepCrossed = on
        refreshMemory()
    }

    func clearCrossed() {
        store.crossed = []
        refreshMemory()
        notice = "Liste des personnes croisées effacée"
    }

    func clearFavorites() {
        store.favorites = []
        refreshMemory()
        notice = "Favoris effacés"
    }

    func give(to receiver: NearbyReceiver) {
        let r = live(receiver)
        if demo {
            // Mode démo : aucune page Lydia, aucun paiement. La confirmation est simulée.
            // Rien n'est écrit dans « Mes dons ».
            let fakeId = Int64(Date().timeIntervalSince1970 * 1000)
            let cents = amountCents
            screen = .thanks(receiver: r, cents: amountCents, givenId: fakeId)
            DispatchQueue.main.asyncAfter(deadline: .now() + 2.5) { [weak self] in
                guard let self = self, self.demo else { return }
                self.confirmedGivenId = fakeId
                CoinSound.play(cents: cents)
            }
            return
        }
        guard LydiaLink.looksValid(r.lydiaLink),
              let link = LydiaLink.build(base: r.lydiaLink, amountCents: amountCents, donorPaysFees: donorPaysFees, payerEmail: email),
              let url = URL(string: link)
        else {
            notice = "Le lien de paiement de \(r.name) n'est pas un lien Lydia valide."
            return
        }
        // Numéro du dernier don du receveur, relevé maintenant : s'il change ensuite, c'est confirmé.
        let g = store.addGiven(receiverId: r.id, name: r.name, cents: amountCents, fees: donorPaysFees, seq: r.donationSeq ?? -1)
        awaiting = g
        pendingThanks = .thanks(receiver: r, cents: amountCents, givenId: g.id)
        EventLog.shared.log("Page Lydia ouverte pour un don de \(Money.euros(amountCents))")
        lydiaPage = WebPage(url: url)
    }

    /// La page Lydia vient d'être refermée : on demande si le don est passé.
    func lydiaPageClosed() {
        if let next = pendingThanks {
            pendingThanks = nil
            screen = next
        }
    }

    func answer(givenId: Int64, cents: Int, passed: Bool) {
        guard !demo else {
            if !passed { screen = .list }
            return
        }
        store.updateGiven(id: givenId, status: passed ? .declared : .cancelled)
        if passed {
            // Le donneur entend les pièces tomber dès qu'il dit que le don est passé.
            coinsHeardFor = givenId
            CoinSound.play(cents: cents)
        }
        if !passed {
            if awaiting?.id == givenId { awaiting = nil }
            notice = "C'est noté : aucun don n'a été fait."
            screen = .list
        }
    }

    private func checkConfirmation(_ list: [NearbyReceiver]) {
        guard let g = awaiting else { return }
        if Date().timeIntervalSince(g.date) > Confirmation.windowSeconds { awaiting = nil; return }
        guard let r = list.first(where: { $0.id == g.receiverId }) else { return }
        guard Confirmation.isConfirmed(
            givenCents: g.cents, seqAtGift: g.seq, currentSeq: r.donationSeq, lastDonationCents: r.lastDonationCents
        ) else { return }
        awaiting = nil
        store.updateGiven(id: g.id, status: .confirmed)
        confirmedGivenId = g.id
        EventLog.shared.log("Don de \(Money.euros(g.cents)) confirmé par le téléphone de la personne")
        notice = "Votre don de \(Money.euros(g.cents)) à \(g.name) est bien arrivé."
        if coinsHeardFor != g.id { CoinSound.play(cents: g.cents) }
    }

    // MARK: Phrase d'accueil

    /// Phrase courte en haut de l'accueil. Seuls les dons confirmés ou déclarés comptent. nil si jamais donné.
    func donorSummary(now: Date = Date()) -> String? {
        let done = store.givenHistory().filter { $0.counts }
        guard let last = done.map({ $0.date }).max() else { return nil }
        var cal = Calendar(identifier: .gregorian)
        cal.locale = Locale(identifier: "fr_FR")
        cal.firstWeekday = 2
        let today = cal.startOfDay(for: now)
        let week = cal.dateInterval(of: .weekOfYear, for: now)?.start ?? today
        let month = cal.dateInterval(of: .month, for: now)?.start ?? today
        let lastMonth = cal.date(byAdding: .month, value: -1, to: month) ?? month
        func sum(from: Date, to: Date = .distantFuture) -> String {
            Money.euros(done.filter { $0.date >= from && $0.date < to }.reduce(0) { $0 + $1.cents })
        }
        if last >= today { return "Vous avez donné \(sum(from: today)) aujourd'hui ! ❤️ 🙏" }
        if last >= week { return "Vous avez donné \(sum(from: week)) cette semaine ! ❤️ 🙏" }
        if last >= month { return "Vous avez donné \(sum(from: month)) ce mois-ci ! ❤️ 🙏" }
        if last >= lastMonth { return "Vous avez donné \(sum(from: lastMonth, to: month)) le mois dernier ! ❤️ 🙏" }
        let months = cal.dateComponents([.month], from: last, to: now).month ?? 2
        if months < 24 { return "Vous avez donné pour la dernière fois il y a \(max(2, months)) mois." }
        return "Vous avez donné pour la dernière fois il y a \(months / 12) ans."
    }

    // MARK: Captures d'écran automatiques

    /// `-startScreen detail` au lancement ouvre directement un écran, avec les personnes fictives.
    /// Sert uniquement aux captures prises par l'outil de compilation.
    private func openStartScreenIfAsked() {
        guard demo, let wanted = UserDefaults.standard.string(forKey: "startScreen") else { return }
        let malik = DemoData.receivers[0]
        switch wanted {
        case "terms": screen = .terms
        case "list": screen = .list
        case "detail": screen = .detail(malik, from: nil)
        case "thanks":
            screen = .thanks(receiver: malik, cents: 200, givenId: 1)
            confirmedGivenId = 1
        case "question": screen = .thanks(receiver: malik, cents: 200, givenId: 1)
        case "history": screen = .history
        case "settings": screen = .settings
        case "faq": screen = .faq
        case "diagnostic": screen = .diagnostic
        default: break
        }
    }
}
