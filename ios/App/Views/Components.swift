import SwiftUI
import UIKit

/// Couleurs et tailles de texte reprises de l'application Android : contrastes forts, lisible en plein soleil.
enum Theme {
    static let brand = Color(red: 0x00 / 255, green: 0x30 / 255, blue: 0xFD / 255)
    static let success = Color(red: 0x0A / 255, green: 0x90 / 255, blue: 0x46 / 255)
    static let error = Color(red: 0xB0 / 255, green: 0x00 / 255, blue: 0x20 / 255)
    static let card = Color(red: 0xED / 255, green: 0xF1 / 255, blue: 0xFF / 255)
    static let text = Color(red: 0x11 / 255, green: 0x11 / 255, blue: 0x11 / 255)
    static let demo = Color(red: 0xFF / 255, green: 0xD2 / 255, blue: 0x3F / 255)
    /// « Démo / Tester un don » : liseré de l'écran, bandeau et anneau de l'avatar.
    static let trial = Color(red: 0xF2 / 255, green: 0x6B / 255, blue: 0x00 / 255)

    static let display = Font.system(size: 40, weight: .black)
    static let headline = Font.system(size: 30, weight: .bold)
    static let title = Font.system(size: 24, weight: .bold)
    static let titleMedium = Font.system(size: 20, weight: .semibold)
    static let bodyLarge = Font.system(size: 20)
    static let body = Font.system(size: 18)
    static let label = Font.system(size: 22, weight: .bold)
}

/// Cadre commun à tous les écrans : en-tête avec le logo, bandeau du mode démo, contenu défilant, message court en bas.
struct ScreenFrame<Content: View>: View {
    @EnvironmentObject private var model: AppModel
    @ViewBuilder var content: () -> Content

    @Environment(\.openURL) private var openURL

    /// Comme sur Android : pas de menu pendant un don, ni sur l'écran Diagnostic.
    private var menuAllowed: Bool {
        switch model.screen {
        case .list, .history, .settings, .faq, .people: return true
        default: return false
        }
    }

    var body: some View {
        VStack(spacing: 0) {
            // Bandeau bleu qui monte jusque sous la barre d'état, comme sur Android.
            // À gauche, le logo et le nom ramènent à la liste des personnes. À droite, le menu.
            HStack {
                Button(action: { model.screen = .list }) {
                    HStack(spacing: 12) {
                        Image("Logo")
                            .resizable()
                            .scaledToFit()
                            .frame(width: 44, height: 44)
                        Text("AirGive")
                            .font(Theme.headline)
                            .foregroundColor(.white)
                    }
                }
                .buttonStyle(.plain)
                .accessibilityLabel("AirGive, retour à l'accueil")
                Spacer()
                if menuAllowed {
                Menu {
                    Button("Paramètres") { model.screen = .settings }
                    Button("Questions fréquentes") { model.screen = .faq }
                    Button("Confidentialité") { openURL(URL(string: "https://airgive.fr/confidentialite.html")!) }
                    Button("Contact") { openURL(URL(string: "mailto:contact@airgive.fr?subject=AirGive%20%3A%20contact")!) }
                    Button("Partager AirGive") { model.shareShown = true }
                    // La démo « Tester un don » reste accessible ici (pas pendant le mode démo à personnes fictives).
                    if !model.demo {
                        Button(model.trial ? "Quitter la démo" : "Démo / Tester un don") {
                            if model.trial { model.stopTrial() } else { model.trialIntro = true }
                        }
                    }
                } label: {
                    Image(systemName: "line.3.horizontal")
                        .font(.system(size: 26, weight: .bold))
                        .foregroundColor(.white)
                        .frame(width: 48, height: 48)
                        .contentShape(Rectangle())
                }
                .accessibilityLabel("Ouvrir le menu")
                }
            }
            .padding(.horizontal, 20)
            .padding(.vertical, 10)
            .background(Theme.brand.ignoresSafeArea(edges: .top))
            // « -sansBandeau YES » au lancement : captures destinées à la fiche App Store.
            if model.demo && !UserDefaults.standard.bool(forKey: "sansBandeau") {
                Text("MODE DÉMO · personnes fictives")
                    .font(.system(size: 16, weight: .bold))
                    .foregroundColor(.black)
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 8)
                    .background(Theme.demo)
            }
            if model.trial {
                // Bandeau du mode « Tester un don » : un appui n'importe où dessus quitte le mode.
                Button { model.stopTrial() } label: {
                    HStack {
                        Text("Mode démo · Tester un don").font(.system(size: 18, weight: .semibold))
                        Spacer(minLength: 8)
                        Text("Quitter ✕").font(.system(size: 18, weight: .bold))
                    }
                    .foregroundColor(.white)
                    .padding(.horizontal, 16)
                    .padding(.vertical, 10)
                    .frame(maxWidth: .infinity)
                    .background(Theme.trial)
                }
                .buttonStyle(.plain)
                .accessibilityLabel("Quitter le mode démo")
            }
            ScrollView {
                VStack(alignment: .leading, spacing: 16) {
                    content()
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(20)
            }
        }
        .foregroundColor(Theme.text)
        .background(Color.white.ignoresSafeArea())
        .overlay(alignment: .bottom) {
            if let notice = model.notice {
                Text(notice)
                    .font(Theme.body)
                    .foregroundColor(.white)
                    .padding(14)
                    .background(Color.black.opacity(0.85), in: RoundedRectangle(cornerRadius: 14))
                    .padding(20)
                    .task(id: notice) {
                        try? await Task.sleep(nanoseconds: 3_500_000_000)
                        if model.notice == notice { model.notice = nil }
                    }
            }
        }
    }
}

/// Retour visuel à l'appui (demande de Jérôme, 15 déc. 2026), pour tous les boutons de l'app :
/// le bouton rétrécit légèrement et pâlit tant que le doigt est posé, comme sur Android.
struct PressableStyle: ButtonStyle {
    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .scaleEffect(configuration.isPressed ? 0.95 : 1)
            .opacity(configuration.isPressed ? 0.75 : 1)
            .animation(.easeOut(duration: 0.12), value: configuration.isPressed)
    }
}

struct BigButton: View {
    let title: String
    var color: Color = Theme.brand
    var enabled: Bool = true
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            Text(title)
                .font(Theme.label)
                .multilineTextAlignment(.center)
                .foregroundColor(.white)
                .frame(maxWidth: .infinity, minHeight: 64)
                .padding(.horizontal, 12)
                .background(enabled ? color : Color.gray.opacity(0.5), in: RoundedRectangle(cornerRadius: 16))
        }
        .disabled(!enabled)
    }
}

struct SecondaryButton: View {
    let title: String
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            Text(title)
                .font(Theme.bodyLarge)
                .multilineTextAlignment(.center)
                .foregroundColor(Theme.brand)
                .frame(maxWidth: .infinity, minHeight: 56)
                .padding(.horizontal, 12)
                .overlay(RoundedRectangle(cornerRadius: 16).stroke(Theme.brand, lineWidth: 1.5))
        }
    }
}

struct LinkButton: View {
    let title: String
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            Text(title)
                .font(Theme.body)
                .foregroundColor(Theme.brand)
                .frame(maxWidth: .infinity, minHeight: 44)
        }
    }
}

/// Encadré d'information : gris-bleu par défaut, jaune pour un avertissement.
struct Callout: View {
    let text: String
    var warning = false

    var body: some View {
        Text(text)
            .font(Theme.titleMedium)
            .foregroundColor(warning ? .black : Theme.text)
            .frame(maxWidth: .infinity, alignment: warning ? .leading : .center)
            .multilineTextAlignment(warning ? .leading : .center)
            .padding(16)
            .background(warning ? Theme.demo : Theme.card, in: RoundedRectangle(cornerRadius: 16))
    }
}

/// Photo de la personne si elle est arrivée. Sinon un rond gris si une photo est attendue, ou un avatar dessiné.
struct ReceiverPicture: View {
    let photoURL: URL?
    let expected: Bool
    let seed: Int
    let size: CGFloat

    private static let cache = NSCache<NSURL, UIImage>()

    /// À appeler quand une photo vient d'être remplacée sur le téléphone.
    static func forget(_ url: URL) {
        cache.removeObject(forKey: url as NSURL)
    }

    private var image: UIImage? {
        guard let url = photoURL else { return nil }
        if let hit = ReceiverPicture.cache.object(forKey: url as NSURL) { return hit }
        guard let loaded = UIImage(contentsOfFile: url.path) else { return nil }
        ReceiverPicture.cache.setObject(loaded, forKey: url as NSURL)
        return loaded
    }

    var body: some View {
        ZStack {
            if let image = image {
                Image(uiImage: image).resizable().scaledToFill()
            } else if expected {
                // Une photo est annoncée : rond gris neutre en attendant qu'elle arrive, comme sur Android.
                Color(red: 0xD9 / 255, green: 0xD9 / 255, blue: 0xD9 / 255)
                ProgressView().tint(Color(red: 0x6B / 255, green: 0x6B / 255, blue: 0x6B / 255))
            } else {
                IllustratedAvatar(seed: seed)
            }
        }
        .frame(width: size, height: size)
        .clipShape(Circle())
        .accessibilityHidden(true)
    }
}

/// Portrait d'une personne vue par un donneur : le profil de démo a son avatar et son anneau, les autres leur photo ou un avatar.
struct PersonPicture: View {
    let receiver: NearbyReceiver
    let size: CGFloat

    var body: some View {
        if Trial.isTrial(receiver.id) {
            TrialAvatar(size: size)
        } else {
            ReceiverPicture(photoURL: receiver.photoURL, expected: receiver.photoExpected, seed: receiver.avatarSeed, size: size)
        }
    }
}

/// Profil de « Démo / Tester un don » : avatar dessiné de Malik, cerclée d'orange, avec un bandeau « Démo - Test de don »
/// écrit le long du bas de l'avatar (à la manière des anneaux LinkedIn). En miniature, seuls l'anneau et le bandeau restent.
struct TrialAvatar: View {
    let size: CGFloat

    var body: some View {
        let band = size * 0.15
        let radius = size / 2 - band / 2
        ZStack {
            // Même avatar dessiné que Malik sur Android (variante 0 : fond jaune).
            IllustratedAvatar(seed: 0)
                .frame(width: size, height: size)
                .clipShape(Circle())
            Circle()
                .stroke(Theme.trial, lineWidth: size * 0.04)
                .frame(width: size * 0.96, height: size * 0.96)
            // Arc du bas, de 25° à 155° (0° à droite, sens des aiguilles d'une montre), comme sur Android.
            Circle()
                .trim(from: 25.0 / 360, to: 155.0 / 360)
                .stroke(Theme.trial, style: StrokeStyle(lineWidth: band, lineCap: .round))
                .frame(width: radius * 2, height: radius * 2)
            if size >= 64 {
                ArcText(text: "Démo - Test de don", radius: radius, fontSize: band * 0.6, maxAngle: 130 * .pi / 180 * 0.95, center: size / 2)
            }
        }
        .frame(width: size, height: size)
        .accessibilityHidden(true)
    }
}

/// Texte écrit le long du bas d'un cercle, de gauche à droite, lisible à l'endroit.
private struct ArcText: View {
    let text: String
    let radius: CGFloat
    let fontSize: CGFloat
    /// Angle maximal occupé par le texte, en radians : au-delà, la police rapetisse.
    let maxAngle: CGFloat
    let center: CGFloat

    var body: some View {
        let chars = text.map { String($0) }
        let base = chars.map { width($0, fontSize) }.reduce(0, +)
        let size = base / radius > maxAngle ? fontSize * maxAngle * radius / base : fontSize
        let widths = chars.map { width($0, size) }
        let total = widths.reduce(0, +)
        let start = CGFloat.pi / 2 + total / radius / 2
        ZStack {
            ForEach(chars.indices, id: \.self) { i in
                let before = widths[..<i].reduce(0, +)
                let theta = start - (before + widths[i] / 2) / radius
                Text(chars[i])
                    .font(.system(size: size, weight: .bold))
                    .foregroundColor(.white)
                    .fixedSize()
                    .rotationEffect(.radians(Double(theta - .pi / 2)))
                    .position(x: center + radius * cos(theta), y: center + radius * sin(theta))
            }
        }
        .frame(width: center * 2, height: center * 2)
    }

    private func width(_ s: String, _ size: CGFloat) -> CGFloat {
        (s as NSString).size(withAttributes: [.font: UIFont.systemFont(ofSize: size, weight: .bold)]).width
    }
}

/// Bouton « Croisés récemment » ou « Mes favoris », avec les miniatures des deux premières personnes
/// superposées devant le texte (à la manière de LinkedIn).
struct PeopleButton: View {
    let title: String
    let people: [NearbyReceiver]
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            HStack(spacing: 12) {
                if !people.isEmpty {
                    HStack(spacing: -12) {
                        ForEach(Array(people.prefix(2).enumerated()), id: \.offset) { _, r in
                            PersonPicture(receiver: r, size: 34)
                                .overlay(Circle().stroke(Color.white, lineWidth: 2))
                        }
                    }
                }
                Text(title)
                    .font(Theme.bodyLarge)
                    .multilineTextAlignment(.center)
            }
            .foregroundColor(Theme.brand)
            .frame(maxWidth: .infinity, minHeight: 56)
            .padding(.horizontal, 12)
            .overlay(RoundedRectangle(cornerRadius: 16).stroke(Theme.brand, lineWidth: 1.5))
        }
    }
}

/// Avatar illustré : jamais la photo d'une vraie personne pour les données simulées.
struct IllustratedAvatar: View {
    let seed: Int

    private static let backgrounds: [Color] = [
        Color(red: 1.00, green: 0.78, blue: 0.34), Color(red: 0.50, green: 0.82, blue: 0.68),
        Color(red: 0.56, green: 0.77, blue: 1.00), Color(red: 1.00, green: 0.62, blue: 0.62),
    ]
    private static let skins: [Color] = [
        Color(red: 0.55, green: 0.33, blue: 0.14), Color(red: 0.95, green: 0.76, blue: 0.49),
        Color(red: 0.78, green: 0.53, blue: 0.26), Color(red: 0.88, green: 0.67, blue: 0.41),
    ]
    private static let hairs: [Color] = [
        Color(red: 0.11, green: 0.11, blue: 0.11), Color(red: 0.48, green: 0.29, blue: 0.12),
        Color(red: 0.23, green: 0.16, blue: 0.10), Color(red: 0.69, green: 0.69, blue: 0.69),
    ]

    var body: some View {
        let i = ((seed % 4) + 4) % 4
        GeometryReader { geo in
            let w = geo.size.width
            ZStack {
                IllustratedAvatar.backgrounds[i]
                // Épaules
                Ellipse()
                    .fill(Color(red: 0.15, green: 0.20, blue: 0.30))
                    .frame(width: w * 0.70, height: w * 0.60)
                    .position(x: w * 0.50, y: w * 1.02)
                // Cheveux
                Circle()
                    .fill(IllustratedAvatar.hairs[i])
                    .frame(width: w * 0.42, height: w * 0.42)
                    .position(x: w * 0.50, y: w * 0.40)
                // Visage
                Circle()
                    .fill(IllustratedAvatar.skins[i])
                    .frame(width: w * 0.36, height: w * 0.36)
                    .position(x: w * 0.50, y: w * 0.45)
                // Yeux
                Circle().fill(Color.black.opacity(0.9)).frame(width: w * 0.044, height: w * 0.044)
                    .position(x: w * 0.42, y: w * 0.46)
                Circle().fill(Color.black.opacity(0.9)).frame(width: w * 0.044, height: w * 0.044)
                    .position(x: w * 0.58, y: w * 0.46)
                // Sourire
                Path { p in
                    p.addArc(center: CGPoint(x: w * 0.50, y: w * 0.50), radius: w * 0.07,
                             startAngle: .degrees(20), endAngle: .degrees(160), clockwise: false)
                }
                .stroke(Color.black.opacity(0.9), style: StrokeStyle(lineWidth: w * 0.018, lineCap: .round))
            }
        }
    }
}

// MARK: - Fenêtres opaques

/// Depuis iOS 26, les volets et les fenêtres d'alerte du système sont translucides (« verre ») : le contenu
/// de l'écran se voit à travers. Jérôme veut des fenêtres opaques, comme sur Android (15 déc. 2026).
extension View {
    /// Fond blanc plein pour un volet (`sheet`), au lieu du fond translucide d'iOS 26.
    @ViewBuilder
    func opaqueSheetBackground() -> some View {
        if #available(iOS 16.4, *) {
            presentationBackground(Color.white)
        } else {
            self
        }
    }

    /// Fenêtre de confirmation à fond blanc plein, à la place de `.alert` (translucide sous iOS 26).
    func opaqueAlert(_ title: String, isPresented: Binding<Bool>, buttons: [AlertButton], message: String) -> some View {
        overlay {
            if isPresented.wrappedValue {
                OpaqueAlert(title: title, message: message, buttons: buttons) { isPresented.wrappedValue = false }
            }
        }
        .animation(.easeOut(duration: 0.15), value: isPresented.wrappedValue)
    }
}

struct AlertButton: Identifiable {
    enum Role { case normal, cancel, destructive }
    let id = UUID()
    let title: String
    let role: Role
    let action: () -> Void

    init(_ title: String, role: Role = .normal, action: @escaping () -> Void = {}) {
        self.title = title
        self.role = role
        self.action = action
    }
}

struct OpaqueAlert: View {
    let title: String
    let message: String
    let buttons: [AlertButton]
    let close: () -> Void

    var body: some View {
        ZStack {
            // Voile sombre derrière la fenêtre ; un appui dessus vaut « Annuler », comme sur Android.
            Color.black.opacity(0.45)
                .ignoresSafeArea()
                .onTapGesture(perform: close)
                .accessibilityHidden(true)
            VStack(alignment: .leading, spacing: 16) {
                Text(title).font(Theme.title)
                Text(message)
                    .font(Theme.body)
                    .fixedSize(horizontal: false, vertical: true)
                    .frame(maxWidth: .infinity, alignment: .leading)
                VStack(spacing: 10) {
                    // Les actions d'abord, « Annuler » / « Retour » en dernier.
                    ForEach(buttons.filter { $0.role != .cancel } + buttons.filter { $0.role == .cancel }) { b in
                        Button {
                            close()
                            b.action()
                        } label: {
                            Text(b.title)
                                .font(b.role == .cancel ? Theme.bodyLarge : Theme.label)
                                .multilineTextAlignment(.center)
                                .foregroundColor(b.role == .cancel ? Theme.brand : .white)
                                .frame(maxWidth: .infinity, minHeight: 56)
                                .padding(.horizontal, 12)
                                .background(b.role == .cancel ? Color.white : (b.role == .destructive ? Theme.error : Theme.brand),
                                            in: RoundedRectangle(cornerRadius: 16))
                                .overlay(RoundedRectangle(cornerRadius: 16)
                                    .stroke(b.role == .cancel ? Theme.brand : Color.clear, lineWidth: 1.5))
                        }
                    }
                }
            }
            .foregroundColor(Theme.text)
            .padding(24)
            .background(Color.white, in: RoundedRectangle(cornerRadius: 24))
            .padding(24)
            .accessibilityElement(children: .contain)
        }
        .transition(.opacity)
    }
}
