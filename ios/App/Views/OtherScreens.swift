import SwiftUI
import AirGiveCore

// MARK: Mes dons

struct HistoryScreen: View {
    @EnvironmentObject private var model: AppModel

    private struct Month: Identifiable {
        let id: String
        let summary: String
        let items: [Given]
    }

    private static let monthFormat: DateFormatter = {
        let f = DateFormatter()
        f.locale = Locale(identifier: "fr_FR")
        f.dateFormat = "LLLL yyyy"
        return f
    }()

    private static let dayFormat: DateFormatter = {
        let f = DateFormatter()
        f.locale = Locale(identifier: "fr_FR")
        f.dateFormat = "d MMM · HH:mm"
        return f
    }()

    private var months: [Month] {
        var out: [Month] = []
        var current: (label: String, items: [Given])?
        func close() {
            guard let c = current else { return }
            let done = c.items.filter { $0.counts }
            let total = Money.euros(done.reduce(0) { $0 + $1.cents })
            out.append(Month(id: c.label, summary: "\(done.count) don(s) · \(total)", items: c.items))
        }
        for g in model.store.givenHistory() {
            let label = HistoryScreen.monthFormat.string(from: g.date).capitalized(with: Locale(identifier: "fr_FR"))
            if current?.label != label {
                close()
                current = (label: label, items: [])
            }
            current?.items.append(g)
        }
        close()
        return out
    }

    private func statusLabel(_ status: Given.Status) -> String {
        switch status {
        case .confirmed: return "✅ Confirmé par son téléphone"
        case .declared: return "Déclaré passé par vous"
        case .cancelled: return "Abandonné"
        case .waiting: return "Non confirmé"
        }
    }

    var body: some View {
        let months = self.months
        ScreenFrame {
            Text("Mes dons").font(Theme.headline)
            if months.isEmpty {
                Text("Vous n'avez pas encore fait de don avec AirGive.").font(Theme.bodyLarge)
            }
            ForEach(months) { month in
                VStack(alignment: .leading, spacing: 10) {
                    Text(month.id).font(Theme.title)
                    Text(month.summary).font(Theme.bodyLarge)
                    ForEach(month.items) { g in
                        VStack(alignment: .leading, spacing: 2) {
                            HStack {
                                Text("\(HistoryScreen.dayFormat.string(from: g.date)) · \(g.name)").font(Theme.body)
                                Spacer()
                                // Un don abandonné n'a rien coûté : on affiche 0 €, pas le montant choisi.
                                Text(Money.euros(g.status == .cancelled ? 0 : g.cents)).font(Theme.titleMedium)
                            }
                            Text(statusLabel(g.status)).font(.system(size: 16)).foregroundColor(.secondary)
                        }
                        Divider()
                    }
                }
            }
            Text("Cet historique reste sur votre téléphone. Montants hors frais Lydia. Le total du mois compte les dons confirmés et ceux que vous avez déclarés passés.")
                .font(Theme.body)
            SecondaryButton(title: "Retour") { model.screen = .list }
        }
    }
}

// MARK: Paramètres

struct SettingsScreen: View {
    @EnvironmentObject private var model: AppModel
    @State private var emailDraft = ""
    @State private var photoCount = 0

    private var version: String {
        Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? "?"
    }

    var body: some View {
        ScreenFrame {
            Text("Paramètres").font(Theme.headline)

            Text("Mes dons").font(Theme.title)
            Toggle(isOn: Binding(get: { model.donorPaysFees }, set: { model.chooseFees($0) })) {
                Text("Je paie les frais Lydia").font(Theme.bodyLarge)
            }
            .tint(Theme.brand)
            Text(model.donorPaysFees ? "La personne reçoit le montant entier." : "Les frais sont retirés de ce que reçoit la personne.")
                .font(Theme.body)
            TextField("Mon email (pour le reçu Lydia)", text: $emailDraft)
                .font(Theme.bodyLarge)
                .keyboardType(.emailAddress)
                .textContentType(.emailAddress)
                .textInputAutocapitalization(.never)
                .autocorrectionDisabled()
                .padding(14)
                .overlay(RoundedRectangle(cornerRadius: 12).stroke(Theme.brand, lineWidth: 1.5))
                .onChange(of: emailDraft) { value in model.setEmail(value) }
            Text("Lydia le demande pour vous envoyer le reçu. Il est mémorisé sur ce téléphone pour ne pas le retaper à chaque don, et n'est transmis qu'à Lydia : la personne aidée n'y a jamais accès.")
                .font(Theme.body)

            Text("Photos enregistrées").font(Theme.title)
            Text("Photos de personnes croisées gardées sur ce téléphone : \(photoCount)").font(Theme.bodyLarge)
            Text("Elles servent à afficher la personne tout de suite quand vous la recroisez. Chaque photo est effacée automatiquement après 12 mois sans recroiser la personne.")
                .font(Theme.body)
            SecondaryButton(title: "Effacer les photos enregistrées") {
                PhotoCache.clear()
                photoCount = PhotoCache.count
                model.notice = "Photos effacées"
            }

            Text("Favoris et personnes croisées").font(Theme.title)
            Toggle(isOn: Binding(get: { model.keepCrossed }, set: { model.setKeepCrossed($0) })) {
                Text("Garder les personnes croisées").font(Theme.bodyLarge)
            }
            .tint(Theme.brand)
            Text("48 heures au plus, sur ce téléphone, pour donner après coup. Ni lieu ni heure précise.").font(Theme.body)
            if !model.crossed.isEmpty {
                SecondaryButton(title: "Effacer les personnes croisées") { model.clearCrossed() }
            }
            Text("\(model.favorites.count) favori(s) sur ce téléphone.").font(Theme.bodyLarge)
            if !model.favorites.isEmpty {
                SecondaryButton(title: "Effacer mes favoris") { model.clearFavorites() }
            }

            Text("Personnes masquées").font(Theme.title)
            Text("\(model.hidden.count) personne(s) masquée(s) sur ce téléphone.").font(Theme.bodyLarge)
            Text("Une personne masquée n'apparaît plus dans « Près de vous ».").font(Theme.body)
            if !model.hidden.isEmpty {
                SecondaryButton(title: "Ne plus masquer personne") { model.clearHidden() }
            }

            Text("Application").font(Theme.title)
            Toggle(isOn: Binding(get: { model.demo }, set: { model.setDemo($0) })) {
                Text("Mode démo").font(Theme.bodyLarge)
            }
            .tint(Theme.brand)
            Text("Personnes fictives, pour montrer l'app sans Bluetooth. Aucun paiement n'est fait.").font(Theme.body)
            SecondaryButton(title: "Conditions d'utilisation") { model.openInfo(Moderation.termsURL) }
            SecondaryButton(title: "Politique de confidentialité") { model.openInfo(Moderation.privacyURL) }
            SecondaryButton(title: "Diagnostic") { model.screen = .diagnostic }
            Text("AirGive version \(version)").font(Theme.body)
            Text("AirGive est un projet citoyen indépendant, sans lien avec la société Lydia.").font(Theme.body)
            SecondaryButton(title: "Retour") { model.screen = .list }
        }
        .onAppear {
            emailDraft = model.email
            photoCount = PhotoCache.count
        }
    }
}

// MARK: Questions fréquentes

struct FaqScreen: View {
    @EnvironmentObject private var model: AppModel
    @State private var open: Set<String> = ["À quoi sert AirGive ?"]

    private static let forAll: [(String, String)] = [
        ("À quoi sert AirGive ?", "À donner à une personne qui accepte les dons, quand on n'a pas de monnaie sur soi. La personne qui souhaite recevoir se rend visible avec son téléphone. Le passant qui a l'app la voit s'afficher à quelques mètres, choisit un montant et paie par carte sur la page Lydia de cette personne. L'argent lui arrive directement."),
        ("AirGive est-il payant ?", "Non. AirGive est 100 % gratuit, pour la personne qui donne comme pour celle qui reçoit : pas d'abonnement, pas de commission, pas de publicité. Seul Lydia, le service de paiement, prélève des frais de gestion sur chaque don (2,5 % du montant, 0,10 € au minimum, selon ses tarifs actuels). AirGive n'y touche pas et ne reçoit rien."),
        ("L'argent passe-t-il par AirGive ?", "Non, jamais. AirGive se contente d'ouvrir la page de paiement Lydia de la personne. L'argent va directement de la carte du donneur au compte Lydia de la personne aidée. Il n'y a ni cagnotte commune, ni association intermédiaire."),
        ("Où vont mes données ?", "Nulle part. AirGive n'a pas de serveur et pas de compte utilisateur. L'app n'envoie rien sur Internet : seule la page de paiement Lydia s'ouvre, dans le navigateur du téléphone. Votre historique et vos réglages restent sur votre téléphone."),
        ("Suis-je localisé ou suivi ?", "Non. AirGive n'utilise pas le GPS et n'enregistre aucune position. Le Bluetooth sert seulement à se repérer entre téléphones à quelques mètres, et uniquement quand l'app est ouverte."),
        ("D'où viennent les sons de pièces ?", "Ce sont les enregistrements « Clinking Coins 9 » et « Clinking Coins 10 » d'AleXZavesa, publiés sur freesound.org sous licence Creative Commons Attribution 4.0 (creativecommons.org/licenses/by/4.0)."),
        ("Puis-je recevoir des dons avec un iPhone ?", "Pas encore. Sur iPhone, AirGive permet de donner. Pour recevoir des dons, il faut aujourd'hui l'application AirGive pour Android."),
    ]

    private static let forDonors: [(String, String)] = [
        ("Comment être sûr que mon don arrive à la bonne personne ?", "Le prénom et la photo affichés viennent du téléphone de la personne, à quelques mètres de vous : vérifiez qu'ils correspondent à celle que vous avez en face. La page Lydia affiche ensuite le destinataire avant de payer. Quand son téléphone reçoit le don, AirGive vous le confirme. Limite à connaître : AirGive ne vérifie pas l'identité des personnes."),
        ("Que fera la personne de mon don ?", "Ce qu'elle veut, comme avec une pièce. AirGive ne contrôle pas et ne restreint pas l'usage de l'argent : c'est un choix, pour respecter la liberté de la personne."),
        ("Pourquoi me demande-t-on mon email ?", "C'est Lydia qui l'exige, pour vous envoyer le reçu du paiement. AirGive le mémorise sur votre téléphone pour vous éviter de le retaper à chaque don, et le transmet uniquement à Lydia. Lydia ne le communique pas à la personne qui reçoit votre don. Vous pouvez le modifier dans les Paramètres."),
        ("La personne saura-t-elle qui je suis ?", "AirGive ne lui transmet rien sur vous : ni nom, ni email, ni photo. Son téléphone sait seulement qu'un don d'un certain montant est arrivé. Attention : si vous avez un compte Lydia, Lydia peut vous reconnaître et lui montrer votre nom et votre photo de profil Lydia."),
        ("Dois-je créer un compte ou avoir Lydia ?", "Non. Pas de compte AirGive, et pas besoin de l'application Lydia : vous payez par carte bancaire ou Apple Pay sur la page Lydia de la personne."),
        ("Quelles autorisations l'app me demande-t-elle ?", "Une seule : le Bluetooth, pour repérer les personnes à quelques mètres et recevoir leur photo. Rien d'autre : ni contacts, ni position, ni appareil photo, ni notifications."),
        ("Que sont « Croisés récemment » et « Mes favoris » ?", "« Croisés récemment » garde les personnes passées à quelques mètres de vous pendant que l'app était ouverte, pour donner après coup sans vous arrêter. Ni lieu ni heure précise (seulement « ce matin », « hier soir »), et la liste s'efface d'elle-même au bout de 48 heures. Une personne peut refuser d'y apparaître. Les favoris, c'est vous qui les ajoutez depuis la fiche d'une personne. AirGive ne vous prévient jamais quand un favori est près de vous. Tout reste sur votre téléphone, et se coupe ou s'efface dans les Paramètres."),
        ("Pourquoi garder la photo des personnes croisées ?", "Pour l'afficher tout de suite si vous recroisez la personne. Ces photos restent sur votre téléphone, sont effacées automatiquement après 12 mois sans la recroiser, et vous pouvez les effacer à tout moment dans les Paramètres."),
    ]

    var body: some View {
        ScreenFrame {
            Text("Questions fréquentes").font(Theme.headline)
            section("Pour tous", FaqScreen.forAll)
            section("Si vous donnez", FaqScreen.forDonors)
            SecondaryButton(title: "Retour") { model.screen = .list }
        }
    }

    @ViewBuilder
    private func section(_ title: String, _ entries: [(String, String)]) -> some View {
        Text(title).font(Theme.title).padding(.top, 12)
        ForEach(entries, id: \.0) { entry in
            let isOpen = open.contains(entry.0)
            Button {
                if isOpen { open.remove(entry.0) } else { open.insert(entry.0) }
            } label: {
                VStack(alignment: .leading, spacing: 8) {
                    Text((isOpen ? "▾ " : "▸ ") + entry.0).font(Theme.titleMedium)
                    if isOpen { Text(entry.1).font(Theme.bodyLarge) }
                }
                .multilineTextAlignment(.leading)
                .foregroundColor(Theme.text)
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(.vertical, 6)
            }
            Divider()
        }
    }
}

// MARK: Diagnostic

/// Ce que le Bluetooth de l'iPhone entend réellement : sert au premier essai face à un téléphone Android.
struct DiagnosticScreen: View {
    @EnvironmentObject private var model: AppModel
    @State private var lines: [String] = []

    private func report(_ s: BleScanner) -> [String] {
        let extended: String
        switch s.readsExtendedAdvertising {
        case .some(true): extended = "oui"
        case .some(false): extended = "non"
        case .none: extended = "inconnu tant que le Bluetooth n'est pas prêt"
        }
        return [
            "Autorisation Bluetooth : \(BleScanner.authorizationLabel)",
            "Bluetooth : \(s.stateLabel)",
            "Lecture de la diffusion étendue : \(extended)",
            "Signaux Bluetooth entendus : \(s.signalsHeard)",
            "Signaux AirGive lus : \(s.airGiveSignals)",
            "Signaux AirGive illisibles : \(s.unreadableSignals)",
            "Plus long message AirGive reçu : \(s.largestMessageBytes) octets",
            "Signaux courts AirGive reçus : \(s.shortSignals)",
            "Profils lus par connexion : \(s.profilesRead)",
            "Photos reçues : \(s.photosReceived)",
        ]
    }

    var body: some View {
        ScreenFrame {
            Text("Diagnostic").font(Theme.headline)
            TimelineView(.periodic(from: Date(), by: 1)) { _ in
                let rows = report(model.scanner)
                VStack(alignment: .leading, spacing: 6) {
                    ForEach(rows, id: \.self) { Text($0).font(Theme.body) }
                }
            }
            ShareLink(item: (report(model.scanner) + ["", "Journal"] + lines).joined(separator: "\n")) {
                Text("Partager le journal")
                    .font(Theme.bodyLarge)
                    .foregroundColor(Theme.brand)
                    .frame(maxWidth: .infinity, minHeight: 56)
                    .overlay(RoundedRectangle(cornerRadius: 16).stroke(Theme.brand, lineWidth: 1.5))
            }
            SecondaryButton(title: "Effacer le journal") {
                EventLog.shared.clear()
                lines = []
            }
            Text("Le journal reste sur ce téléphone. Il ne contient ni prénom, ni lien, ni photo des personnes détectées.")
                .font(Theme.body)
            if lines.isEmpty {
                Text("Journal vide pour l'instant.").font(Theme.body)
            }
            ForEach(Array(lines.enumerated()), id: \.offset) { _, line in
                Text(line).font(.system(size: 15, design: .monospaced))
            }
            SecondaryButton(title: "Retour") { model.screen = .settings }
        }
        .onAppear { lines = EventLog.shared.lines.reversed() }
    }
}

// MARK: Conditions d'utilisation

/// Premier lancement : les règles tiennent dans une zone qui défile, le lien, le bouton et la mention restent visibles.
struct TermsScreen: View {
    @EnvironmentObject private var model: AppModel

    private static let rules = [
        // Ordre choisi par Jérôme (15 déc. 2026), le même que sur Android.
        "Vous avez 18 ans ou plus.",
        "AirGive ne touche jamais à l'argent : le paiement se fait chez Lydia, selon les conditions de Lydia.",
        "Vous pouvez masquer ou signaler une personne depuis sa fiche. Les signalements sont examinés par l'éditeur.",
        "Le prénom, la photo et le message de remerciement ne contiennent rien de haineux, raciste, sexuel, violent, menaçant ou trompeur, et n'usurpent l'identité de personne.",
        "Un profil qui ne respecte pas ces règles peut être signalé et masqué par les autres utilisateurs.",
    ]

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            Text("Donnez 1, 2 ou 5 € à une personne près de vous, sans monnaie.")
                .font(Theme.title)
                .fixedSize(horizontal: false, vertical: true)
            Text("Avant de commencer, quelques règles").font(Theme.titleMedium)
            ScrollView {
                VStack(alignment: .leading, spacing: 10) {
                    Text("Pour que cela reste sûr et respectueux, chacun accepte ces règles.")
                    ForEach(TermsScreen.rules, id: \.self) { rule in
                        Text("• " + rule)
                    }
                }
                .font(Theme.body)
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(16)
            }
            .background(Theme.card, in: RoundedRectangle(cornerRadius: 16))
            Button { model.openInfo(Moderation.termsURL) } label: {
                Text("Lire les conditions complètes")
                    .font(Theme.bodyLarge)
                    .underline()
                    .foregroundColor(Theme.brand)
                    .frame(maxWidth: .infinity, minHeight: 44)
            }
            BigButton(title: "J'accepte les conditions") { model.acceptTerms() }
            Text("En continuant, vous acceptez les conditions d'utilisation et la politique de confidentialité d'AirGive.")
                .font(.system(size: 15))
                .multilineTextAlignment(.center)
                .frame(maxWidth: .infinity)
                .fixedSize(horizontal: false, vertical: true)
        }
        .padding(20)
        .foregroundColor(Theme.text)
        .background(Color.white.ignoresSafeArea())
    }
}
