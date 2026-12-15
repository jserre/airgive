import AVFoundation

/// Son de pièces joué quand le donneur répond « Oui » ou quand le téléphone de la personne confirme le don, comme sur Android.
///
/// 1 € et 2 € : quelques pièces. 5 € : une poignée de pièces.
/// Le son respecte le bouton silencieux de l'iPhone et ne coupe pas la musique en cours.
///
/// Sons : « Clinking Coins 9 » et « Clinking Coins 10 » d'AleXZavesa (freesound.org), licence CC BY 4.0.
/// L'auteur est crédité dans la FAQ de l'app et dans les mentions légales du site.
enum CoinSound {
    private static var player: AVAudioPlayer?

    static func play(cents: Int) {
        let name = cents < 350 ? "pieces" : "pieces_5"
        guard let url = Bundle.main.url(forResource: name, withExtension: "mp3") else { return }
        do {
            try AVAudioSession.sharedInstance().setCategory(.ambient, options: [.mixWithOthers])
            let p = try AVAudioPlayer(contentsOf: url)
            player = p
            p.play()
        } catch {
            EventLog.shared.log("Son de pièces non joué : \(error.localizedDescription)")
        }
    }
}
