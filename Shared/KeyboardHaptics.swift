import CoreHaptics
import UIKit

@MainActor
final class KeyboardHaptics {
    private let impact: UIImpactFeedbackGenerator

    init(view: UIView) {
        if #available(iOS 17.5, *) {
            impact = UIImpactFeedbackGenerator(style: .light, view: view)
        } else {
            impact = UIImpactFeedbackGenerator(style: .light)
        }
    }

    func play(_ strength: HapticStrength) {
        if let intensity = strength.lightImpactIntensity {
            impact.impactOccurred(intensity: intensity)
        } else {
            impact.impactOccurred()
        }
    }

    static let isSupported: Bool = {
        #if targetEnvironment(simulator)
        // Preview the device family's settings even though the simulator can't vibrate.
        return UIDevice.current.userInterfaceIdiom == .phone
        #else
        return CHHapticEngine.capabilitiesForHardware().supportsHaptics
        #endif
    }()
}
