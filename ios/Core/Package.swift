// swift-tools-version:5.9
import PackageDescription

// Cœur d'AirGive iOS : tout ce qui ne dépend ni de l'écran ni du Bluetooth.
// Se teste sur Linux comme sur Mac (voir .github/workflows/ios.yml).
let package = Package(
    name: "AirGiveCore",
    platforms: [.iOS(.v16), .macOS(.v12)],
    products: [.library(name: "AirGiveCore", targets: ["AirGiveCore"])],
    targets: [
        .target(name: "AirGiveCore"),
        .testTarget(name: "AirGiveCoreTests", dependencies: ["AirGiveCore"]),
    ]
)
