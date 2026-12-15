import UIKit

/// The system supplies a change count, not the date of the copy. Remember only
/// the version and its first observation during this keyboard process.
struct QuickPasteWindow {
    private(set) var count: Int?
    private var deadline = Date.distantPast

    mutating func observe(_ version: Int, now: Date = Date()) {
        guard version != count else { return }
        count = version
        deadline = now.addingTimeInterval(60)
    }

    mutating func dismiss() { deadline = .distantPast }

    func remaining(at now: Date = Date()) -> TimeInterval {
        let duration = deadline.timeIntervalSince(now)
        return (0...60).contains(duration) ? duration : 0
    }
}

/// Each copy has a distinct button. Retiring it invalidates
/// outstanding item providers, including when the new clip also contains text.
final class QuickPasteTarget: UIButton {
    let count: Int
    let document: UUID
    private let begin: () -> ((String?) -> Void)?
    private(set) var loading = false
    private var deferred: (() -> Void)?
    var suspended = false {
        didSet {
            guard !suspended, let deliver = deferred else { return }
            deferred = nil
            deliver()
        }
    }

    init(count: Int, document: UUID, begin: @escaping () -> ((String?) -> Void)?) {
        self.count = count
        self.document = document
        self.begin = begin
        super.init(frame: .zero)
        var style = UIButton.Configuration.plain()
        style.title = "Paste"
        style.image = UIImage(systemName: "doc.on.clipboard")
        style.imagePadding = 6
        style.preferredSymbolConfigurationForImage = .init(pointSize: 15)
        style.baseForegroundColor = .label
        style.contentInsets = .zero
        configuration = style
        accessibilityIdentifier = "quickPaste"
        addAction(UIAction { [weak self] _ in
            self?.requestPaste(UIPasteboard.general.itemProviders)
        }, for: .touchUpInside)
    }

    required init?(coder: NSCoder) { fatalError("init(coder:) has not been implemented") }

    func requestPaste(_ providers: @autoclosure () -> [NSItemProvider]) {
        guard !loading, let complete = begin() else { return }
        loading = true
        let itemProviders = providers()
        guard itemProviders.count == 1, let item = itemProviders.first else { complete(nil); return }
        item.loadObject(ofClass: NSString.self) { [weak self] object, _ in
            let text = object as? String
            DispatchQueue.main.async {
                guard let self, self.loading else { return }
                if self.suspended { self.deferred = { complete(text) } }
                else { complete(text) }
            }
        }
    }

    func retire() {
        loading = false
        deferred = nil
        removeFromSuperview()
    }
}

/// Keep the keyboard backdrop visible, including the space around the system globe.
class KeyboardToolPanel: UIView {
    let heading = UILabel()
    let leading = UIButton(type: .system)

    init(title: String, closeLabel: String, close: @escaping () -> Void) {
        super.init(frame: .zero)
        accessibilityViewIsModal = true
        TranslationButton.installHeaderButton(leading, image: "xmark", in: self, leading: true)
        leading.accessibilityLabel = closeLabel
        leading.addAction(UIAction(identifier: .init("dismissPanel")) { _ in close() }, for: .touchUpInside)
        heading.text = title
        heading.textAlignment = .center
        heading.font = .preferredFont(forTextStyle: .headline)
        heading.adjustsFontForContentSizeCategory = true
        heading.adjustsFontSizeToFitWidth = true
        heading.minimumScaleFactor = 0.65
        heading.accessibilityTraits.insert(.header)
        heading.translatesAutoresizingMaskIntoConstraints = false
        addSubview(heading)
        NSLayoutConstraint.activate([
            heading.leadingAnchor.constraint(equalTo: leading.trailingAnchor, constant: 6),
            heading.centerXAnchor.constraint(equalTo: centerXAnchor),
            heading.centerYAnchor.constraint(equalTo: leading.centerYAnchor)
        ])
    }

    required init?(coder: NSCoder) { fatalError("Programmatic view") }
}

final class SizePanel: KeyboardToolPanel {
    private let control: KeyboardSizeControl
    var controlsBottom: CGFloat { control.frame.maxY }

    init(_ setting: KeyboardAdjustment, percent: Int, preview: @escaping (Int) -> Void, finish: @escaping (Int?) -> Bool) {
        control = KeyboardSizeControl(setting, percent: percent)
        super.init(title: setting.title, closeLabel: "Cancel") { _ = finish(nil) }
        var draft = percent
        let done = UIButton(type: .system)
        TranslationButton.installHeaderButton(done, image: "checkmark", in: self, leading: false)
        done.accessibilityLabel = "Done"
        done.accessibilityIdentifier = "resizeDone"
        done.addAction(UIAction { [weak self] _ in
            if !finish(draft) { self?.heading.text = "Couldn’t save. Try again." }
        }, for: .touchUpInside)
        control.changed = { value in
            draft = value
            preview(value)
        }
        control.translatesAutoresizingMaskIntoConstraints = false
        addSubview(control)
        NSLayoutConstraint.activate([
            control.topAnchor.constraint(equalTo: leading.bottomAnchor),
            control.leadingAnchor.constraint(equalTo: leading.leadingAnchor, constant: 4),
            control.trailingAnchor.constraint(equalTo: done.trailingAnchor)
        ])
    }

    required init?(coder: NSCoder) { fatalError("Programmatic view") }
}

final class SavedTextPanel: KeyboardToolPanel {
    private let store: SavedTextStore
    private let writable: Bool
    private let current: () -> Bool
    private let insert: (String) -> Void
    private let close: () -> Void
    private var items = [SavedText]()
    private let content = UIStackView()
    private let scroll = UIScrollView()
    private let grid = UIStackView()
    private let notice = UILabel()
    private var pasteButton: UIPasteControl?
    private var reviewing = false
    private var pasteRequest: UUID?
    private let undoButton = TranslationButton.make("Undo", identifier: "savedTextUndo", style: .action(destructive: false))
    var undoInsertion: ((UUID) -> Void)?
    var undoID: UUID? { didSet { updateHeader() } }

    private func updateHeader() {
        let showUndo = !reviewing && undoID != nil
        heading.isHidden = showUndo
        undoButton.isHidden = !showUndo
    }

    init(store: SavedTextStore = SavedTextStore(), writable: Bool, current: @escaping () -> Bool, insert: @escaping (String) -> Void,
         close: @escaping () -> Void) {
        self.store = store
        self.writable = writable
        self.current = current
        self.insert = insert
        self.close = close
        super.init(title: "Saved Text", closeLabel: "Close panel", close: close)
        undoButton.accessibilityLabel = "Undo saved text"
        undoButton.setImage(UIImage(systemName: "arrow.uturn.backward"), for: .normal)
        undoButton.configuration?.imagePadding = 6
        undoButton.addAction(UIAction { [weak self] _ in
            guard let self, let undoID, current(), !reviewing else { return }
            pasteRequest = nil
            undoInsertion?(undoID)
        }, for: .touchUpInside)
        undoButton.translatesAutoresizingMaskIntoConstraints = false
        addSubview(undoButton)
        NSLayoutConstraint.activate([
            undoButton.centerXAnchor.constraint(equalTo: heading.centerXAnchor),
            undoButton.centerYAnchor.constraint(equalTo: leading.centerYAnchor),
            undoButton.widthAnchor.constraint(lessThanOrEqualTo: heading.widthAnchor),
            undoButton.widthAnchor.constraint(greaterThanOrEqualToConstant: 100)
        ])
        content.axis = .vertical
        content.spacing = 6
        content.translatesAutoresizingMaskIntoConstraints = false
        addSubview(content)
        NSLayoutConstraint.activate([
            content.leadingAnchor.constraint(equalTo: leadingAnchor, constant: 18),
            content.trailingAnchor.constraint(equalTo: trailingAnchor, constant: -18),
            content.topAnchor.constraint(equalTo: leading.bottomAnchor, constant: 14),
            content.bottomAnchor.constraint(equalTo: bottomAnchor, constant: -8)
        ])
        if writable {
            pasteConfiguration = UIPasteConfiguration(forAccepting: NSString.self)
            let config = UIPasteControl.Configuration()
            config.displayMode = .iconOnly
            config.cornerStyle = .capsule
            config.baseForegroundColor = .label
            config.baseBackgroundColor = .secondarySystemFill
            let paste = UIPasteControl(configuration: config)
            paste.target = self
            paste.accessibilityLabel = "Paste to save"
            TranslationButton.positionHeaderControl(paste, in: self, leading: false)
            pasteButton = paste
        }
        notice.numberOfLines = 0
        notice.textAlignment = .center
        notice.textColor = .secondaryLabel
        notice.font = .preferredFont(forTextStyle: .footnote)
        notice.setContentCompressionResistancePriority(.required, for: .vertical)
        scroll.contentInsetAdjustmentBehavior = .never
        if #available(iOS 26, *) {
            scroll.topEdgeEffect.isHidden = true
            scroll.bottomEdgeEffect.isHidden = true
        }
        grid.axis = .vertical
        grid.spacing = 8
        grid.translatesAutoresizingMaskIntoConstraints = false
        scroll.addSubview(grid)
        NSLayoutConstraint.activate([
            grid.topAnchor.constraint(equalTo: scroll.contentLayoutGuide.topAnchor),
            grid.bottomAnchor.constraint(equalTo: scroll.contentLayoutGuide.bottomAnchor),
            grid.leadingAnchor.constraint(equalTo: scroll.contentLayoutGuide.leadingAnchor),
            grid.trailingAnchor.constraint(equalTo: scroll.contentLayoutGuide.trailingAnchor),
            grid.widthAnchor.constraint(equalTo: scroll.frameLayoutGuide.widthAnchor)
        ])
        showLibrary()
    }

    required init?(coder: NSCoder) { fatalError("Programmatic view") }

    private func setPage(review: Bool) {
        pasteRequest = nil
        reviewing = review
        updateHeader()
        pasteButton?.isHidden = review
        heading.text = review ? "Preview" : "Saved Text"
        leading.configuration?.image = UIImage(systemName: review ? "chevron.backward" : "xmark")
        leading.accessibilityLabel = review ? "Back" : "Close panel"
        leading.addAction(UIAction(identifier: .init("dismissPanel")) { [weak self] _ in
            if review { self?.showLibrary() } else { self?.close() }
        }, for: .touchUpInside)
        content.arrangedSubviews.forEach { $0.removeFromSuperview() }
        notice.isHidden = true
        content.addArrangedSubview(notice)
    }

    private func message(_ text: String) {
        notice.text = text
        notice.isHidden = false
        UIAccessibility.post(notification: .announcement, argument: text)
    }

    private func showLibrary() {
        setPage(review: false)
        content.addArrangedSubview(scroll)
        grid.arrangedSubviews.forEach { $0.removeFromSuperview() }
        do { items = try store.load() }
        catch { return message("Couldn’t open Saved Text.") }
        if items.isEmpty {
            let empty = TranslationResultScroll()
            empty.result = "သိမ်းထားသောစာများ\nAdd text in MBoard → Keyboard Preferences → Saved Text."
            scroll.removeFromSuperview()
            content.addArrangedSubview(empty)
            return
        }
        if UIDevice.current.userInterfaceIdiom == .pad {
            for index in stride(from: 0, to: items.count, by: 2) {
                let row = UIStackView()
                row.spacing = grid.spacing
                row.distribution = .fillEqually
                row.addArrangedSubview(card(at: index))
                row.addArrangedSubview(index + 1 < items.count ? card(at: index + 1) : UIView())
                grid.addArrangedSubview(row)
            }
        } else {
            for index in items.indices { grid.addArrangedSubview(card(at: index)) }
        }
        let hint = UILabel()
        hint.accessibilityIdentifier = "savedTextHint"
        hint.numberOfLines = 0
        hint.textColor = .secondaryLabel
        let font = UIFont.preferredFont(forTextStyle: .footnote)
        hint.attributedText = NSAttributedString(
            string: "ထည့်ရန် တို့ပါ။ ကြည့်ရန် ဖိထားပါ။\nပြင်ရန် MBoard App Settings ကို ကြည့်ပါ။",
            attributes: [.font: font, .paragraphStyle: TranslationTypography.paragraph(font, alignment: .center)]
        )
        grid.addArrangedSubview(hint)
    }

    private func cardLabel(_ text: String, lines: Int, weight: UIFont.Weight = .regular) -> UILabel {
        let label = UILabel()
        let font = UIFontMetrics(forTextStyle: .callout).scaledFont(
            for: .systemFont(ofSize: 16, weight: weight), maximumPointSize: 23
        )
        label.attributedText = NSAttributedString(string: text, attributes: [
            .font: font, .paragraphStyle: TranslationTypography.paragraph(font, alignment: .natural)
        ])
        label.numberOfLines = lines
        label.lineBreakMode = .byTruncatingTail
        label.setContentCompressionResistancePriority(.defaultLow, for: .horizontal)
        return label
    }

    private func card(at index: Int) -> UIButton {
        let item = items[index]
        let button = UIButton(type: .system)
        var configuration: UIButton.Configuration
        if #available(iOS 26, *) {
            configuration = .glass()
        } else {
            configuration = .gray()
        }
        configuration.cornerStyle = .fixed
        configuration.background.cornerRadius = 14
        configuration.contentInsets = .zero
        button.configuration = configuration
        let title = item.title.trimmingCharacters(in: .whitespacesAndNewlines)
        let preview = String(item.text.trimmingCharacters(in: .whitespacesAndNewlines).prefix(96))
        let line = UIStackView()
        line.isUserInteractionEnabled = false
        line.alignment = .center
        line.spacing = 5
        if item.pinned {
            let pin = UIImageView(image: UIImage(systemName: "pin.fill"))
            pin.preferredSymbolConfiguration = .init(textStyle: .caption1)
            pin.setContentHuggingPriority(.required, for: .horizontal)
            line.addArrangedSubview(pin)
        }
        if title.isEmpty {
            line.addArrangedSubview(cardLabel(preview, lines: 2))
        } else {
            let heading = cardLabel(title, lines: 1, weight: .semibold)
            let body = cardLabel(preview, lines: 1)
            body.textColor = .secondaryLabel
            let labels = UIStackView(arrangedSubviews: [heading, body])
            labels.axis = .vertical
            labels.spacing = 4
            line.addArrangedSubview(labels)
        }
        line.translatesAutoresizingMaskIntoConstraints = false
        button.addSubview(line)
        NSLayoutConstraint.activate([
            line.leadingAnchor.constraint(equalTo: button.leadingAnchor, constant: 12),
            line.trailingAnchor.constraint(equalTo: button.trailingAnchor, constant: -12),
            line.topAnchor.constraint(equalTo: button.topAnchor, constant: 10),
            line.bottomAnchor.constraint(equalTo: button.bottomAnchor, constant: -10),
            button.heightAnchor.constraint(greaterThanOrEqualToConstant: 54)
        ])
        let caption = title.isEmpty ? preview : title + ", " + preview
        button.accessibilityLabel = item.pinned ? "Pinned, " + caption : caption
        button.accessibilityHint = "Insert saved text. Hold to preview."
        button.addAction(UIAction { [weak self] _ in
            guard let self, current(), !reviewing else { return }
            pasteRequest = nil
            guard (try? store.load().contains(item)) == true else { return message("Reopen Saved Text to refresh.") }
            insert(item.text)
        }, for: .touchUpInside)
        button.tag = index
        button.addGestureRecognizer(UILongPressGestureRecognizer(target: self, action: #selector(hold)))
        button.accessibilityCustomActions = [UIAccessibilityCustomAction(name: "Preview") { [weak self] _ in
            self?.review(item, adding: false)
            return true
        }]
        return button
    }

    @objc private func hold(_ gesture: UILongPressGestureRecognizer) {
        guard gesture.state == .began, let index = gesture.view?.tag, items.indices.contains(index) else { return }
        review(items[index], adding: false)
    }

    override func paste(itemProviders: [NSItemProvider]) {
        guard writable, current(), !reviewing else { return }
        // Even a rejected second paste supersedes an earlier provider still loading.
        pasteRequest = nil
        guard items.count < SavedTextStore.limit else { return message("Remove an item first (128 limit).") }
        guard itemProviders.count == 1, let provider = itemProviders.first else { return message("Paste one text item.") }
        let request = UUID()
        pasteRequest = request
        provider.loadObject(ofClass: NSString.self) { [weak self] object, _ in
            let text = object as? String
            DispatchQueue.main.async {
                guard let self, self.pasteRequest == request, self.current() else { return }
                self.pasteRequest = nil
                guard let text, SavedText(text: text).valid else {
                    return self.message("Paste one text item up to 4096 characters.")
                }
                self.review(SavedText(text: text), adding: true)
            }
        }
    }

    private func review(_ item: SavedText, adding: Bool) {
        guard current() else { return }
        setPage(review: true)
        let preview = TranslationResultScroll()
        preview.result = item.text
        preview.label.accessibilityIdentifier = "savedTextPreview"
        content.addArrangedSubview(preview)
        guard writable else { return }
        let actions = UIStackView()
        actions.spacing = 12
        actions.distribution = .fillEqually
        content.addArrangedSubview(actions)
        func action(_ title: String, destructive: Bool = false, perform: @escaping () -> Void) -> UIButton {
            let button = TranslationButton.make(title, identifier: title, style: .action(destructive: destructive))
            button.addAction(UIAction { _ in perform() }, for: .touchUpInside)
            actions.addArrangedSubview(button)
            return button
        }
        if adding {
            _ = action("Save") { [weak self] in
                guard let self else { return }
                save(items + [item])
            }
        } else {
            let delete = action("Delete", destructive: true) {}
            delete.showsMenuAsPrimaryAction = true
            delete.menu = UIMenu(children: [UIAction(title: "Delete saved text", attributes: .destructive) { [weak self] _ in
                guard let self else { return }
                save(items.filter { $0.id != item.id })
            }])
            _ = action(item.pinned ? "Unpin" : "Pin") { [weak self] in
                guard let self else { return }
                var changed = item
                changed.pinned.toggle()
                save(items.map { $0.id == item.id ? changed : $0 })
            }
        }
    }

    private func save(_ next: [SavedText]) {
        guard writable, current() else { return }
        do {
            try store.save(next, replacing: items)
            showLibrary()
        } catch { message("Couldn’t save. Reopen Saved Text and try again.") }
    }
}
