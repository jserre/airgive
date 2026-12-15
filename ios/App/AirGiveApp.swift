import SwiftUI

@main
struct AirGiveApp: App {
    @StateObject private var model = AppModel()
    @Environment(\.scenePhase) private var scenePhase

    var body: some Scene {
        WindowGroup {
            RootView()
                .environmentObject(model)
                .preferredColorScheme(.light)
                // Au lancement, iOS 26 peut annoncer l'app déjà « active » : aucun changement n'est alors signalé
                // et la recherche ne démarrait pas (liste vide, vu dans le simulateur le 8 décembre 2026).
                .onAppear { model.resume() }
                .onChange(of: scenePhase) { phase in
                    // La recherche Bluetooth ne tourne que lorsque l'app est à l'écran.
                    if phase == .active { model.resume() } else if phase == .background { model.pause() }
                }
        }
    }
}
