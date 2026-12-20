import UIKit

struct ImportedThemePhoto {
    let image: UIImage
    let jpeg: Data
    let averageRGB: UInt32

    init?(url: URL) {
        // Downsample before decoding, apply EXIF orientation, and save fresh pixels only.
        guard let cg = ThemePhoto.thumbnail(at: url, maxPixels: 1600),
              let space = CGColorSpace(name: CGColorSpace.sRGB) else { return nil }
        let format = UIGraphicsImageRendererFormat()
        format.scale = 1
        format.opaque = true
        format.preferredRange = .standard
        let size = CGSize(width: cg.width, height: cg.height)
        image = UIGraphicsImageRenderer(size: size, format: format).image { context in
            UIColor.white.setFill()
            context.fill(CGRect(origin: .zero, size: size))
            UIImage(cgImage: cg).draw(in: CGRect(origin: .zero, size: size))
        }
        guard let data = image.jpegData(compressionQuality: 0.85),
              let flattened = image.cgImage,
              let context = CGContext(data: nil, width: 1, height: 1, bitsPerComponent: 8, bytesPerRow: 4,
                                      space: space, bitmapInfo: CGImageAlphaInfo.noneSkipLast.rawValue),
              let bytes = context.data?.assumingMemoryBound(to: UInt8.self) else { return nil }
        context.interpolationQuality = .high
        context.draw(flattened, in: CGRect(x: 0, y: 0, width: 1, height: 1))
        averageRGB = UInt32(bytes[0]) << 16 | UInt32(bytes[1]) << 8 | UInt32(bytes[2])
        jpeg = data
    }
}

final class ThemePhotoPositionController: UIViewController {
    private var photo: ThemePhoto
    private let image: UIImage
    private let onChange: (ThemePhoto) -> Void
    private let frameView = UIView()
    private let slider = UISlider()
    private var aspect: NSLayoutConstraint?
    private let preferences = KeyboardPreferences.load(from: KeyboardPreferences.sharedFile)
        .activeChoices(from: KeyboardPreferences.sharedFile)
    private lazy var keyboardScale = KeyboardScale.current(preferences)
    private var crop: CGRect { photo.crop(image: image.size, viewport: frameView.bounds.size) }

    init(photo: ThemePhoto, image: UIImage, onChange: @escaping (ThemePhoto) -> Void) {
        self.photo = photo
        self.image = image
        self.onChange = onChange
        super.init(nibName: nil, bundle: nil)
    }

    required init?(coder: NSCoder) { fatalError("Programmatic view") }

    override func viewDidLoad() {
        super.viewDidLoad()
        title = "Position Photo"
        view.backgroundColor = .systemGroupedBackground
        frameView.clipsToBounds = true
        frameView.layer.cornerRadius = 12
        frameView.layer.contents = image.cgImage
        frameView.addGestureRecognizer(UIPanGestureRecognizer(target: self, action: #selector(dragged)))
        frameView.accessibilityIdentifier = "photoFrame"
        frameView.isAccessibilityElement = true
        frameView.accessibilityTraits = .image
        frameView.accessibilityLabel = "Keyboard background crop"
        slider.addTarget(self, action: #selector(slid), for: .valueChanged)
        let hint = UILabel()
        hint.text = "Drag the photo to position it behind the keys."
        hint.textColor = .secondaryLabel
        hint.font = .preferredFont(forTextStyle: .subheadline)
        hint.adjustsFontForContentSizeCategory = true
        hint.numberOfLines = 0
        let stack = UIStackView(arrangedSubviews: [frameView, hint, slider])
        stack.axis = .vertical
        stack.spacing = 12
        stack.translatesAutoresizingMaskIntoConstraints = false
        view.addSubview(stack)
        let safe = view.safeAreaLayoutGuide
        let width = stack.widthAnchor.constraint(equalTo: safe.widthAnchor, constant: -32)
        width.priority = .defaultHigh
        NSLayoutConstraint.activate([
            stack.centerXAnchor.constraint(equalTo: safe.centerXAnchor), width,
            stack.widthAnchor.constraint(lessThanOrEqualToConstant: 760),
            stack.topAnchor.constraint(equalTo: safe.topAnchor, constant: 16),
            stack.bottomAnchor.constraint(lessThanOrEqualTo: safe.bottomAnchor, constant: -8)
        ])
        navigationItem.rightBarButtonItem = UIBarButtonItem(barButtonSystemItem: .done, target: self, action: #selector(done))
    }

    override func viewWillLayoutSubviews() {
        super.viewWillLayoutSubviews()
        let width = view.bounds.width
        guard width > 0 else { return }
        let height = view.window?.windowScene?.coordinateSpace.bounds.height ?? view.bounds.height
        let sizing = KeyboardSizing(isPad: traitCollection.userInterfaceIdiom == .pad, width: width,
                                    availableHeight: height, compact: traitCollection.verticalSizeClass == .compact,
                                    language: .burmese, numberRow: preferences.numberRow,
                                    heightPercent: keyboardScale.height, theme: .custom(CustomColorTheme()))
        let toolbarAdjustment = preferences.themeBehindToolbar ? KeyboardSizing.topInset
            : -(KeyboardSizing.toolbarHeight + KeyboardSizing.toolbarSpacing / 2)
        let photoHeight = sizing.typingHeight + 2 * sizing.verticalThemeInset + toolbarAdjustment
        let ratio = photoHeight / width
        guard aspect?.multiplier != ratio else { return }
        aspect?.isActive = false
        aspect = frameView.heightAnchor.constraint(equalTo: frameView.widthAnchor, multiplier: ratio)
        aspect?.isActive = true
    }

    override func viewDidLayoutSubviews() {
        super.viewDidLayoutSubviews()
        updateFrame()
    }

    private func updateFrame() {
        let rect = crop
        CATransaction.begin()
        CATransaction.setDisableActions(true)
        frameView.layer.contentsRect = rect
        CATransaction.commit()
        slider.value = Float(rect.width < 1 ? photo.x : photo.y)
        slider.isEnabled = rect.width < 1 || rect.height < 1
        slider.accessibilityLabel = rect.width < 1 ? "Horizontal photo position" : "Vertical photo position"
        slider.accessibilityValue = String(format: "%.0f%%", slider.value * 100)
    }

    @objc private func dragged(_ sender: UIPanGestureRecognizer) {
        let delta = sender.translation(in: frameView)
        let rect = crop
        let overflowX = frameView.bounds.width * (1 / rect.width - 1)
        let overflowY = frameView.bounds.height * (1 / rect.height - 1)
        if overflowX > 0 { photo.x = min(1, max(0, photo.x - delta.x / overflowX)) }
        if overflowY > 0 { photo.y = min(1, max(0, photo.y - delta.y / overflowY)) }
        sender.setTranslation(.zero, in: frameView)
        updateFrame()
        onChange(photo)
    }

    @objc private func slid() {
        if crop.width < 1 { photo.x = CGFloat(slider.value) }
        else { photo.y = CGFloat(slider.value) }
        updateFrame()
        onChange(photo)
    }

    @objc private func done() { navigationController?.popViewController(animated: true) }
}
