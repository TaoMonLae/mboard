#if canImport(UIKit)
import UIKit

/// Shared by the inline Settings row and the keyboard's live preview.
final class KeyboardSizeControl: UIStackView {
    private let slider = UISlider()
    private let valueLabel = UILabel()
    var changed: ((Int) -> Void)?

    init(_ setting: KeyboardAdjustment, percent: Int) {
        super.init(frame: .zero)
        alignment = .center
        spacing = 10
        slider.minimumValue = 75
        slider.maximumValue = 150
        slider.accessibilityIdentifier = setting.identifier
        slider.accessibilityLabel = setting.title
        slider.addTarget(self, action: #selector(slide), for: [.valueChanged, .touchUpInside, .touchUpOutside, .touchCancel])
        slider.addGestureRecognizer(UITapGestureRecognizer(target: self, action: #selector(tapTrack)))
        valueLabel.font = .monospacedDigitSystemFont(ofSize: 15, weight: .medium)
        valueLabel.textAlignment = .right
        valueLabel.isAccessibilityElement = false
        valueLabel.widthAnchor.constraint(equalToConstant: 48).isActive = true
        let reset = UIButton(type: .system)
        reset.setTitle("Reset", for: .normal)
        reset.addAction(UIAction { [weak self] _ in self?.update(100) }, for: .touchUpInside)
        reset.widthAnchor.constraint(greaterThanOrEqualToConstant: 48).isActive = true
        reset.heightAnchor.constraint(equalToConstant: 44).isActive = true
        addArrangedSubview(slider)
        addArrangedSubview(valueLabel)
        addArrangedSubview(reset)
        update(percent)
    }

    required init(coder: NSCoder) { fatalError("Programmatic view") }

    @objc private func slide() { update(Int((slider.value / 5).rounded()) * 5) }

    // A short track leaves very little travel per step. Allow a direct tap
    // anywhere on the track without changing the native drag gesture.
    @objc private func tapTrack(_ tap: UITapGestureRecognizer) {
        let track = slider.trackRect(forBounds: slider.bounds)
        func center(_ value: Float) -> CGFloat {
            slider.thumbRect(forBounds: slider.bounds, trackRect: track, value: value).midX
        }
        let start = center(slider.minimumValue)
        let end = center(slider.maximumValue)
        guard start != end else { return }
        let fraction = min(1, max(0, (tap.location(in: slider).x - start) / (end - start)))
        slider.value = slider.minimumValue + Float(fraction) * (slider.maximumValue - slider.minimumValue)
        slide()
    }

    private func update(_ percent: Int) {
        // Changing the thumb under the finger can move the tracking origin.
        // Preview the rounded value continuously, then snap the thumb on release.
        if !slider.isTracking { slider.value = Float(percent) }
        let value = "\(percent)%"
        guard valueLabel.text != value else { return }
        slider.accessibilityValue = value
        valueLabel.text = value
        changed?(percent)
    }
}
#endif
