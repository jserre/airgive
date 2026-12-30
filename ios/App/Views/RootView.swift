import SwiftUI
import SafariServices
import UIKit

struct RootView: View {
    @EnvironmentObject private var model: AppModel

    var body: some View {
        // Pile de navigation native (demande de Jérôme, 15 déc. 2026) : elle apporte le geste standard d'iOS,
        // glisser depuis le bord gauche pour revenir à l'écran parent, comme le bouton retour d'Android.
        // Le chemin de la pile se déduit de l'écran en cours, et un retour par le geste change l'écran en cours.
        NavigationStack(path: Binding(
            get: { model.screen.navigationPath },
            set: { path in
                let next = path.last ?? .list
                if next != model.screen { model.screen = next }
            }
        )) {
            Group {
                if model.screen == .terms { TermsScreen() } else { DonorListScreen() }
            }
            .toolbar(.hidden, for: .navigationBar)
            .navigationDestination(for: Screen.self) { screen in
                RootView.destination(screen)
                    .toolbar(.hidden, for: .navigationBar)
            }
        }
        // Tous les boutons de l'app réagissent visiblement à l'appui (sauf ceux qui imposent un autre style).
        .buttonStyle(PressableStyle())
        .overlay {
            // Démo « Tester un don » : liseré de couleur tout autour de l'écran.
            if model.trial {
                Rectangle()
                    .strokeBorder(Theme.trial, lineWidth: 5)
                    .ignoresSafeArea()
                    .allowsHitTesting(false)
            }
        }
        .overlay {
            if model.shareShown {
                ShareAirGiveView { model.shareShown = false }
            }
        }
        .opaqueAlert("Démo / Tester un don", isPresented: $model.trialIntro, buttons: [
            AlertButton("Commencer la démo") { model.startTrial() },
            AlertButton("Annuler", role: .cancel),
        ], message: "La démo simule l'affichage d'un receveur AirGive à proximité (Malik, un profil de démonstration) et vous montre la succession d'écrans pour faire un don.\n\nAttention : le lien Lydia de la démo est réel. Si vous allez jusqu'au bout chez Lydia et validez le paiement, le don sera bien réel et définitif : il n'ira pas à Malik, profil fictif, mais à Jérôme, le créateur d'AirGive, qui vous dira merci mais ne pourra pas vous rembourser ! Pas besoin d'aller jusque-là pour comprendre AirGive 😉")
        .fullScreenCover(item: $model.lydiaPage, onDismiss: { model.lydiaPageClosed() }) { page in
            SafariView(url: page.url) { model.lydiaPage = nil }
                .ignoresSafeArea()
        }
        .sheet(item: $model.infoPage) { page in
            SafariView(url: page.url) { model.infoPage = nil }
                .ignoresSafeArea()
                .opaqueSheetBackground()
        }
    }

    /// Écran affiché au-dessus de la liste (le haut de la pile).
    @ViewBuilder
    static func destination(_ screen: Screen) -> some View {
        switch screen {
        case .terms:
            TermsScreen()
        case .list:
            DonorListScreen()
        case .detail(let receiver, let from):
            DonorDetailScreen(receiver: receiver, from: from)
        case .people(let list):
            DonorPeopleScreen(list: list)
        case .thanks(let receiver, let cents, let givenId):
            ThanksScreen(receiver: receiver, amountCents: cents, givenId: givenId)
        case .history:
            HistoryScreen()
        case .settings:
            SettingsScreen()
        case .faq:
            FaqScreen()
        case .diagnostic:
            DiagnosticScreen()
        }
    }
}

/// Le bandeau de navigation d'iOS est caché (l'app a son propre bandeau bleu), ce qui désactive d'ordinaire
/// le geste de retour par le bord gauche. On le réactive, dès qu'il y a un écran à quitter.
extension UINavigationController: UIGestureRecognizerDelegate {
    override open func viewDidLoad() {
        super.viewDidLoad()
        interactivePopGestureRecognizer?.delegate = self
    }

    public func gestureRecognizerShouldBegin(_ gestureRecognizer: UIGestureRecognizer) -> Bool {
        viewControllers.count > 1
    }
}

/// La page Lydia s'ouvre dans le navigateur du téléphone, par-dessus l'app : AirGive ne voit rien du paiement,
/// et la recherche Bluetooth continue pendant ce temps, ce qui permet de confirmer le don.
struct SafariView: UIViewControllerRepresentable {
    let url: URL
    let onDone: () -> Void

    func makeCoordinator() -> Coordinator { Coordinator(onDone: onDone) }

    func makeUIViewController(context: Context) -> SFSafariViewController {
        let controller = SFSafariViewController(url: url)
        controller.delegate = context.coordinator
        controller.dismissButtonStyle = .close
        return controller
    }

    func updateUIViewController(_ controller: SFSafariViewController, context: Context) {}

    final class Coordinator: NSObject, SFSafariViewControllerDelegate {
        let onDone: () -> Void
        init(onDone: @escaping () -> Void) { self.onDone = onDone }
        func safariViewControllerDidFinish(_ controller: SFSafariViewController) { onDone() }
    }
}

/// « Partager AirGive » (menu du bandeau), comme sur Android : l'écran de démarrage (fond bleu, avion et pièce,
/// « AirGive. / Donner, simplement. ») avec un QR code « Installer AirGive » vers airgive.fr/app, qui renvoie
/// vers le store du téléphone qui le scanne. Un toucher n'importe où le referme ; l'écran reste allumé.
struct ShareAirGiveView: View {
    let onClose: () -> Void

    var body: some View {
        ZStack {
            Theme.brand.ignoresSafeArea()
            VStack(spacing: 0) {
                Image("Logo")
                    .resizable()
                    .scaledToFit()
                    .frame(width: 150, height: 150)
                    .accessibilityLabel("AirGive")
                Text("AirGive.")
                    .font(.system(size: 34, weight: .bold))
                    .padding(.top, 12)
                Text("Donner, simplement.")
                    .font(.system(size: 20, weight: .medium))
                    .padding(.top, 4)
                Image("InstallQR")
                    .resizable()
                    .interpolation(.none)
                    .scaledToFit()
                    .frame(width: 200, height: 200)
                    .clipShape(RoundedRectangle(cornerRadius: 16))
                    .padding(.top, 32)
                    .accessibilityLabel("QR code pour installer AirGive")
                Text("Installer AirGive")
                    .font(.system(size: 24, weight: .bold))
                    .padding(.top, 16)
            }
            .foregroundColor(.white)
            .padding(24)
        }
        .contentShape(Rectangle())
        .onTapGesture(perform: onClose)
        .accessibilityAddTraits(.isButton)
        .accessibilityHint("Toucher pour fermer")
        .onAppear { UIApplication.shared.isIdleTimerDisabled = true }
        .onDisappear { UIApplication.shared.isIdleTimerDisabled = false }
    }
}
