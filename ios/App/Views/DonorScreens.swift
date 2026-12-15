import SwiftUI
import AirGiveCore

struct DonorListScreen: View {
    @EnvironmentObject private var model: AppModel

    var body: some View {
        ScreenFrame {
            if let summary = model.donorSummary() {
                Callout(text: summary)
            }
            Text("Près de vous").font(Theme.headline)

            if let problem = model.problem {
                problemBlock(problem)
            }
            // Sans l'autorisation Bluetooth, l'app ne peut pas chercher : on n'affiche que la demande.
            if model.problem != .needPermission && model.problem != .denied {
                if model.searching {
                    // « Rechercher à nouveau » : indicateur affiché au moins une seconde, pour que l'appui se voie.
                    VStack(spacing: 16) {
                        ProgressView()
                            .progressViewStyle(.circular)
                            .scaleEffect(1.8)
                            .tint(Theme.brand)
                        Text("Recherche en cours…").font(Theme.title)
                    }
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 40)
                    BigButton(title: "Rechercher à nouveau", enabled: false) {}
                } else if model.visibleReceivers.isEmpty {
                    Text("Personne à proximité pour l'instant")
                        .font(Theme.title)
                        .multilineTextAlignment(.center)
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 48)
                    if !model.demo && !model.trial && model.problem == nil {
                        BigButton(title: "Rechercher à nouveau") { model.refresh() }
                    }
                } else {
                    ForEach(model.visibleReceivers) { r in
                        Button {
                            if model.trial && !model.trialHintSeen {
                                model.trialHintSeen = true
                                model.store.trialHintSeen = true
                            }
                            model.amountCents = Money.defaultAmountCents
                            model.screen = .detail(r, from: nil)
                        } label: {
                            HStack(spacing: 20) {
                                PersonPicture(receiver: r, size: 110)
                                VStack(alignment: .leading, spacing: 4) {
                                    Text(model.isFavorite(r) ? "★ \(r.name)" : r.name).font(Theme.headline)
                                    Text(r.proximity.label).font(Theme.body)
                                }
                                Spacer(minLength: 0)
                            }
                            .multilineTextAlignment(.leading)
                            .foregroundColor(Theme.text)
                            .padding(16)
                            .background(Theme.card, in: RoundedRectangle(cornerRadius: 20))
                        }
                    }
                    // Première démo : flèche qui bouge sous le profil, pour montrer qu'il faut le toucher.
                    if model.trial && !model.trialHintSeen {
                        TapHint()
                    }
                    if !model.demo && !model.trial {
                        SecondaryButton(title: "Rechercher à nouveau") { model.refresh() }
                    }
                }
                // Donner après coup : boutons discrets, affichés seulement s'il y a quelqu'un, avec leurs miniatures.
                let away = model.crossedAway
                if !away.isEmpty {
                    PeopleButton(title: "Croisés récemment (\(away.count))",
                                 people: away.prefix(2).map { model.person($0, subtitle: "") }) {
                        model.screen = .people(.crossed)
                    }
                }
                if !model.favorites.isEmpty {
                    PeopleButton(title: "Mes favoris (\(model.favorites.count))",
                                 people: model.favorites.prefix(2).map { model.person($0, subtitle: "") }) {
                        model.screen = .people(.favorites)
                    }
                }
                SecondaryButton(title: "Mes dons") { model.screen = .history }
                // Nouveau donneur : la démo est proposée en bas de la liste. Elle reste ensuite dans le menu.
                if model.showTrialButton {
                    Button { model.trialIntro = true } label: {
                        Text("Démo / Tester un don")
                            .font(Theme.bodyLarge)
                            .foregroundColor(Theme.trial)
                            .frame(maxWidth: .infinity, minHeight: 56)
                            .overlay(RoundedRectangle(cornerRadius: 16).stroke(Theme.trial, lineWidth: 2))
                    }
                }
            }
        }
        .onAppear { model.refreshMemory() }
    }

    @ViewBuilder
    private func problemBlock(_ problem: ScanProblem) -> some View {
        switch problem {
        case .needPermission:
            Text("Pour voir les personnes proches, l'app a besoin du Bluetooth.").font(Theme.bodyLarge)
            Text("L'app écoute le Bluetooth uniquement quand elle est ouverte. Elle ne sert pas à vous localiser et n'enregistre aucune position. Le téléphone va vous demander l'autorisation d'utiliser le Bluetooth.")
                .font(Theme.body)
            BigButton(title: "Autoriser") { model.fixProblem() }
        case .denied:
            Text("Pour voir les personnes proches, l'app a besoin du Bluetooth.").font(Theme.bodyLarge)
            Text("L'autorisation a été refusée. Vous pouvez la rétablir dans les Réglages du téléphone : AirGive, puis Bluetooth.")
                .font(Theme.body)
            BigButton(title: "Ouvrir les Réglages") { model.fixProblem() }
        case .bluetoothOff:
            Text("Le Bluetooth est éteint.").font(Theme.bodyLarge)
            Text("Allumez-le depuis le Centre de contrôle ou les Réglages du téléphone : la recherche reprendra toute seule.")
                .font(Theme.body)
        case .unsupported:
            Text("Cet appareil n'a pas de Bluetooth basse consommation : la recherche est impossible.").font(Theme.bodyLarge)
        }
    }
}

/// Flèche animée qui monte et descend vers le profil, avec « Touchez le profil pour faire un don ».
struct TapHint: View {
    @State private var up = false

    var body: some View {
        VStack(spacing: 4) {
            Text("👆")
                .font(.system(size: 40))
                .offset(y: up ? -14 : 0)
                .animation(.easeInOut(duration: 0.5).repeatForever(autoreverses: true), value: up)
            Text("Touchez le profil pour faire un don")
                .font(Theme.titleMedium)
                .foregroundColor(Theme.trial)
                .multilineTextAlignment(.center)
        }
        .frame(maxWidth: .infinity)
        .onAppear { up = true }
    }
}

/// Personnes qui ne sont plus forcément à côté : « Croisés récemment » ou « Mes favoris ».
struct DonorPeopleScreen: View {
    @EnvironmentObject private var model: AppModel
    let list: PeopleList

    var body: some View {
        let people = model.people(list)
        ScreenFrame {
            Text(list == .favorites ? "Mes favoris" : "Croisés récemment").font(Theme.headline)
            if people.isEmpty {
                Text(list == .favorites ? "Aucun favori pour l'instant." : "Personne pour l'instant.").font(Theme.bodyLarge)
            }
            ForEach(people) { r in
                Button {
                    model.amountCents = Money.defaultAmountCents
                    model.screen = .detail(r, from: list)
                } label: {
                    HStack(spacing: 20) {
                        PersonPicture(receiver: r, size: 88)
                        VStack(alignment: .leading, spacing: 4) {
                            Text(r.name).font(Theme.title)
                            Text(r.placeText).font(Theme.body)
                        }
                        Spacer(minLength: 0)
                    }
                    .multilineTextAlignment(.leading)
                    .foregroundColor(Theme.text)
                    .padding(16)
                    .background(Theme.card, in: RoundedRectangle(cornerRadius: 20))
                }
            }
            Text(list == .favorites
                 ? "Les personnes que vous avez ajoutées. Votre don part sur leur page Lydia, même si elles ne sont pas à côté de vous. AirGive ne vous prévient jamais quand un favori est près de vous."
                 : "Les personnes qui reçoivent des dons et que vous avez croisées récemment, app AirGive ouverte. Vous pouvez leur donner pendant 48 heures, même si elles ne sont plus à côté de vous. Ensuite, elles s'effacent de cette liste.\n\nEnvie de pouvoir donner à quelqu'un plus tard ? Ajoutez-le à vos favoris ⭐")
                .font(Theme.body)
            SecondaryButton(title: "Retour") { model.screen = .list }
        }
    }
}

struct DonorDetailScreen: View {
    @EnvironmentObject private var model: AppModel
    let receiver: NearbyReceiver
    /// Liste d'où l'on vient : « Retour » y ramène (nil : « Près de vous »).
    let from: PeopleList?
    /// Volet du premier don : ouvert au premier appui sur « Donner » s'il manque les frais ou l'email.
    @State private var setup = false
    /// Le volet a été validé : le don part une fois le volet refermé (deux fenêtres ne s'ouvrent pas en même temps).
    @State private var giveAfterSetup = false
    /// Réponses du volet, enregistrées une fois le volet refermé.
    @State private var pendingPays: Bool?
    @State private var pendingMail: String?
    @State private var confirmHide = false
    @State private var confirmReport = false

    private func moderationButton(_ title: String, color: Color, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Text(title)
                .font(Theme.body)
                .multilineTextAlignment(.center)
                .foregroundColor(color)
                .frame(maxWidth: .infinity, minHeight: 56)
                .padding(.horizontal, 8)
                .overlay(RoundedRectangle(cornerRadius: 16).stroke(color, lineWidth: 1.5))
        }
    }

    var body: some View {
        let r = model.live(receiver)
        let ready = model.feesChosen && LydiaLink.looksLikeEmail(model.email)
        ScreenFrame {
            VStack(spacing: 6) {
                PersonPicture(receiver: r, size: 200)
                Text(r.name).font(Theme.display)
                Text(r.placeText).font(Theme.bodyLarge)
                if !r.key.isEmpty {
                    Button { model.toggleFavorite(r) } label: {
                        Text(model.isFavorite(r) ? "★ Retirer de mes favoris" : "☆ Ajouter à mes favoris")
                            .font(Theme.bodyLarge)
                            .foregroundColor(Theme.brand)
                            .frame(minHeight: 44)
                    }
                }
            }
            .frame(maxWidth: .infinity)

            Text("Montant").font(Theme.title)
            HStack(spacing: 12) {
                ForEach(Money.amountsCents, id: \.self) { cents in
                    let selected = cents == model.amountCents
                    Button { model.amountCents = cents } label: {
                        Text(Money.euros(cents))
                            .font(Theme.headline)
                            .foregroundColor(selected ? .white : Theme.brand)
                            .frame(maxWidth: .infinity, minHeight: 72)
                            .background(selected ? Theme.brand : Color.white, in: RoundedRectangle(cornerRadius: 16))
                            .overlay(RoundedRectangle(cornerRadius: 16).stroke(Theme.brand, lineWidth: 1.5))
                    }
                    .accessibilityAddTraits(selected ? .isSelected : [])
                }
            }

            if model.trial && Trial.isTrial(r.id) {
                // Démo : le lien Lydia est réel. On le redit juste avant le bouton « Donner ».
                Text("Démo : le lien Lydia est bien réel. Arrêtez-vous à la page Lydia, c'est suffisant pour tout comprendre 😉 Si vous allez jusqu'au paiement, le don sera définitif.")
                    .font(Theme.titleMedium)
                    .foregroundColor(.white)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(16)
                    .background(Theme.trial, in: RoundedRectangle(cornerRadius: 16))
            } else if r.subtitle != nil {
                // Personne qui n'est plus à côté (croisée ou favorite) : pas de confirmation automatique possible.
                Text("\(r.name) n'est pas à côté de vous : son téléphone ne pourra pas confirmer le don. Vous direz vous-même s'il est passé.")
                    .font(Theme.bodyLarge)
            } else if r.confirms == false {
                Callout(text: "⚠️ Le téléphone de \(r.name) ne confirme pas les dons. Votre don lui parviendra par Lydia, mais AirGive ne pourra pas vous le confirmer.", warning: true)
            }

            // Premier don : le bouton est toujours actif. S'il manque le choix des frais ou l'email,
            // un volet s'ouvre au moment de l'appui, pose ces questions puis enchaîne sur le don.
            BigButton(title: "Donner \(Money.euros(model.amountCents))", color: Theme.success) {
                if ready { model.give(to: r) } else { setup = true }
            }
            if model.feesChosen {
                Text(model.donorPaysFees ? "\(r.name) reçoit le montant entier." : "Les frais seront retirés de ce que reçoit \(r.name).")
                    .font(Theme.body)
            }
            Text(model.demo
                 ? "Mode démo : aucune page de paiement ne s'ouvre et aucun don n'est fait."
                 : "Le paiement se fait sur la page Lydia de \(r.name), par carte ou Apple Pay. AirGive ne touche jamais l'argent.")
                .font(Theme.body)
            Text("🔒 AirGive ne transmet à \(r.name) ni votre nom ni votre email. Attention : si vous avez un compte Lydia, Lydia peut vous reconnaître et montrer à \(r.name) votre nom et votre photo de profil Lydia.")
                .font(Theme.bodyLarge)
            SecondaryButton(title: "Retour") { model.screen = from.map { Screen.people($0) } ?? Screen.list }

            // Modération : chacun peut masquer une personne ou la signaler à l'éditeur.
            Divider()
            Text("Un problème avec ce profil ?").font(Theme.titleMedium)
            HStack(spacing: 12) {
                moderationButton("Masquer cette personne", color: Theme.brand) { confirmHide = true }
                moderationButton("Signaler cette personne", color: Theme.error) { confirmReport = true }
            }
        }
        .opaqueAlert("Masquer \(r.name) ?", isPresented: $confirmHide, buttons: [
            AlertButton("Masquer") { model.hide(r) },
            AlertButton("Retour", role: .cancel),
        ], message: "\(r.name) n'apparaîtra plus sur ce téléphone. Vous pourrez annuler dans les Paramètres.")
        .opaqueAlert("Signaler \(r.name) ?", isPresented: $confirmReport, buttons: [
            AlertButton("Signaler", role: .destructive) { model.report(r) },
            AlertButton("Retour", role: .cancel),
        ], message: "Un e-mail déjà rempli va s'ouvrir : dites en une phrase ce qui pose problème (prénom, photo ou message), puis envoyez-le. \(r.name) sera aussi masqué sur ce téléphone.")
        .sheet(isPresented: $setup, onDismiss: {
            if let pays = pendingPays { model.chooseFees(pays) }
            if let mail = pendingMail { model.setEmail(mail) }
            pendingPays = nil
            pendingMail = nil
            if giveAfterSetup {
                giveAfterSetup = false
                model.give(to: receiver)
            }
        }) {
            FirstGiftSheet(
                receiverName: r.name,
                amountCents: model.amountCents,
                askFees: !model.feesChosen,
                initialPays: model.feesChosen ? model.donorPaysFees : nil,
                askEmail: !LydiaLink.looksLikeEmail(model.email),
                initialEmail: model.email
            ) { pays, mail in
                pendingPays = pays
                pendingMail = mail
                giveAfterSetup = true
                setup = false
            }
        }
    }
}

/// Volet du premier don : ne pose que les questions qui manquent (frais, email), puis lance le don.
/// Rien n'est enregistré si on le ferme sans valider.
struct FirstGiftSheet: View {
    let receiverName: String
    let amountCents: Int
    let askFees: Bool
    let initialPays: Bool?
    let askEmail: Bool
    let initialEmail: String
    let onConfirm: (_ pays: Bool?, _ email: String?) -> Void

    @State private var pays: Bool?
    @State private var mail: String
    /// Deux réglages : présentés l'un après l'autre (choisir les frais passe à l'email), pour rester simple.
    @State private var step: Int

    init(receiverName: String, amountCents: Int, askFees: Bool, initialPays: Bool?, askEmail: Bool, initialEmail: String,
         onConfirm: @escaping (_ pays: Bool?, _ email: String?) -> Void) {
        self.receiverName = receiverName
        self.amountCents = amountCents
        self.askFees = askFees
        self.initialPays = initialPays
        self.askEmail = askEmail
        self.initialEmail = initialEmail
        self.onConfirm = onConfirm
        _pays = State(initialValue: initialPays)
        _mail = State(initialValue: initialEmail)
        _step = State(initialValue: askFees ? 0 : 1)
    }

    var body: some View {
        let both = askFees && askEmail
        let emailOk = LydiaLink.looksLikeEmail(mail)
        let ok = (!askFees || pays != nil) && (!askEmail || emailOk)
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                Text(both ? "Deux réglages rapides pour vos futurs dons" : "Un réglage rapide pour vos futurs dons")
                    .font(Theme.title)
                Text(both ? "Demandés une seule fois, modifiables ensuite dans les Paramètres."
                          : "Demandé une seule fois, modifiable ensuite dans les Paramètres.")
                    .font(Theme.bodyLarge)
                    .foregroundColor(Theme.brand)
                if both {
                    Text("Réglage \(step + 1) sur 2").font(.system(size: 16, weight: .semibold)).foregroundColor(.gray)
                }
                if step == 0 {
                    Text("Qui paie les frais Lydia ?").font(Theme.titleMedium)
                    Text("2,5 % du don, 0,10 € minimum, prélevés par Lydia. AirGive ne touche rien.").font(Theme.body)
                    feesChoice(true, "Moi : \(receiverName) reçoit \(Money.euros(amountCents)) entiers")
                    feesChoice(false, "Les frais sont déduits de mon don")
                } else {
                    Text("Votre email").font(Theme.titleMedium)
                    TextField("Email", text: $mail)
                        .font(Theme.bodyLarge)
                        .keyboardType(.emailAddress)
                        .textContentType(.emailAddress)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                        .padding(14)
                        .overlay(RoundedRectangle(cornerRadius: 12)
                            .stroke(!mail.isEmpty && !emailOk ? Theme.error : Theme.brand, lineWidth: 1.5))
                    Text("Lydia l'exige pour vous envoyer le reçu. Il reste sur ce téléphone et \(receiverName) ne le voit pas.")
                        .font(Theme.body)
                }
                // Le don part depuis le dernier réglage (l'email s'il est demandé, sinon les frais).
                if step == 1 || !askEmail {
                    BigButton(title: "Donner \(Money.euros(amountCents)) avec Lydia", color: Theme.success, enabled: ok) {
                        onConfirm(askFees ? pays : nil,
                                  askEmail ? String(mail.trimmingCharacters(in: .whitespacesAndNewlines).prefix(120)) : nil)
                    }
                }
                if both && step == 1 {
                    LinkButton(title: "← Revenir aux frais") { step = 0 }
                }
            }
            .foregroundColor(Theme.text)
            .padding(24)
        }
        .background(Color.white.ignoresSafeArea())
        .opaqueSheetBackground()
        .presentationDetents([.medium, .large])
        .presentationDragIndicator(.visible)
    }

    private func feesChoice(_ value: Bool, _ label: String) -> some View {
        let selected = pays == value
        return Button {
            pays = value
            if askEmail { step = 1 }
        } label: {
            Text(selected ? "✓ " + label : label)
                .font(Theme.bodyLarge)
                .multilineTextAlignment(.center)
                .foregroundColor(selected ? .white : Theme.brand)
                .frame(maxWidth: .infinity, minHeight: 56)
                .padding(.horizontal, 12)
                .background(selected ? Theme.brand : Color.white, in: RoundedRectangle(cornerRadius: 16))
                .overlay(RoundedRectangle(cornerRadius: 16).stroke(Theme.brand, lineWidth: 1.5))
        }
        .accessibilityAddTraits(selected ? .isSelected : [])
    }
}

struct ThanksScreen: View {
    @EnvironmentObject private var model: AppModel
    let receiver: NearbyReceiver
    let amountCents: Int
    let givenId: Int64
    @State private var declared = false

    var body: some View {
        let r = model.live(receiver)
        let autoConfirmed = model.confirmedGivenId == givenId
        // On ne remercie qu'après confirmation : par le téléphone du receveur, ou à défaut par un « Oui ».
        let confirmed = declared || autoConfirmed
        ScreenFrame {
            VStack(spacing: 8) {
                PersonPicture(receiver: r, size: 160)
                if confirmed {
                    Text("Merci !").font(Theme.display)
                    Text("« \(r.thanks.isEmpty ? "Merci beaucoup, bonne journée !" : r.thanks) »")
                        .font(Theme.title)
                        .multilineTextAlignment(.center)
                    Text("— \(r.name)").font(Theme.bodyLarge)
                } else {
                    Text(r.name).font(Theme.headline)
                }
            }
            .frame(maxWidth: .infinity)

            if confirmed {
                if autoConfirmed {
                    Text(model.demo ? "✅ Confirmation simulée : aucun don réel n'a été fait." : "✅ Don confirmé par le téléphone de \(r.name).")
                        .font(Theme.titleMedium)
                        .multilineTextAlignment(.center)
                        .frame(maxWidth: .infinity)
                }
                BigButton(title: "Retour à la liste") { model.screen = .list }
                // Moment naturel pour proposer le favori : on vient de donner à cette personne.
                if !r.key.isEmpty && !model.isFavorite(r) {
                    SecondaryButton(title: "☆ Ajouter \(r.name) à mes favoris") { model.toggleFavorite(r) }
                }
            } else {
                if r.confirms != false && r.subtitle == nil {
                    Text("Si son téléphone compte les dons, la confirmation s'affiche ici toute seule, en général en moins d'une minute. Restez à proximité.")
                        .font(Theme.bodyLarge)
                        .multilineTextAlignment(.center)
                        .frame(maxWidth: .infinity)
                }
                Text("Le don de \(Money.euros(amountCents)) est passé ?")
                    .font(Theme.headline)
                    .multilineTextAlignment(.center)
                    .frame(maxWidth: .infinity)
                HStack(spacing: 12) {
                    BigButton(title: "Oui", color: Theme.success) {
                        model.answer(givenId: givenId, cents: amountCents, passed: true)
                        declared = true
                    }
                    BigButton(title: "Non", color: Theme.error) {
                        model.answer(givenId: givenId, cents: amountCents, passed: false)
                    }
                }
            }
        }
    }
}
