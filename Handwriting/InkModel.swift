import Foundation
#if canImport(MLKitDigitalInkRecognition)
import MLKitCommon
import MLKitDigitalInkRecognition
#endif

enum InkModel {
    static let title = "လက်ရေး"
    static let name = "မြန်မာလက်ရေး"

    static var store: HandwritingStore? {
        let files = FileManager.default
        guard let group = KeyboardPreferences.sharedContainer,
              let support = files.urls(for: .applicationSupportDirectory, in: .userDomainMask).first,
              let id = Bundle.main.bundleIdentifier else { return nil }
        return HandwritingStore(group: group, support: support, bundleID: id)
    }

    #if canImport(MLKitDigitalInkRecognition)
    static let burmese = DigitalInkRecognitionModel(modelIdentifier: .my)
    static var installed: Bool { ModelManager.modelManager().isModelDownloaded(burmese) }
    #endif
}
