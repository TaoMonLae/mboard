import CoreHaptics
import AudioToolbox
import UIKit

@MainActor
extension TapSoundVolume {
    // Cache at most three short effects per process without activating an audio session.
    private static var sounds: [Self: SystemSoundID] = [:]

    func play() {
        if let sound = Self.sounds[self] {
            AudioServicesPlaySystemSound(sound)
            return
        }
        guard let url = Bundle.main.url(forResource: rawValue, withExtension: "wav",
                                        subdirectory: "TapSounds") else { return }
        var sound: SystemSoundID = 0
        guard AudioServicesCreateSystemSoundID(url as CFURL, &sound) == noErr else { return }
        Self.sounds[self] = sound
        AudioServicesPlaySystemSound(sound)
    }
}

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
