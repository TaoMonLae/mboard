import UIKit

/// The system supplies a change count, not the date of the copy. Remember only
/// the version and its first observation during this keyboard process.
struct QuickPasteWindow {
    private let defaults: UserDefaults
    private(set) var count: Int?
    private var deadline = Date.distantPast

    init(defaults: UserDefaults = .standard) { self.defaults = defaults }

    // A keyboard controller can outlive the host in which the user changed this.
    var enabled: Bool {
        get { defaults.object(forKey: "quickPaste") as? Bool ?? true }
        nonmutating set { defaults.set(newValue, forKey: "quickPaste") }
    }

    mutating func observe(_ version: Int, now: Date = Date()) {
        guard version != count else { return }
        count = version
        deadline = now.addingTimeInterval(60)
    }

    mutating func dismiss(_ version: Int) {
        if count == version { deadline = .distantPast }
    }

    func remaining(for version: Int, at now: Date = Date()) -> TimeInterval {
        guard count == version, enabled else { return 0 }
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

final class KeyboardMenuPanel: KeyboardToolPanel {
    private let rows = UIStackView()
    private let scroll = UIScrollView()
    private var flashed = false

    override func layoutSubviews() {
        super.layoutSubviews()
        if !flashed, window != nil, rows.bounds.height > scroll.bounds.height, !UIAccessibility.isReduceMotionEnabled {
            flashed = true
            scroll.flashScrollIndicators()
        }
    }

    init(close: @escaping () -> Void) {
        super.init(title: "MBoard", closeLabel: "Close panel", close: close)
        scroll.accessibilityIdentifier = "keyboardTools"
        scroll.translatesAutoresizingMaskIntoConstraints = false
        addSubview(scroll)
        rows.axis = .vertical
        rows.translatesAutoresizingMaskIntoConstraints = false
        scroll.addSubview(rows)
        let content = scroll.contentLayoutGuide
        NSLayoutConstraint.activate([
            scroll.topAnchor.constraint(equalTo: leading.bottomAnchor, constant: 6),
            scroll.bottomAnchor.constraint(equalTo: bottomAnchor),
            scroll.leadingAnchor.constraint(equalTo: leadingAnchor),
            scroll.trailingAnchor.constraint(equalTo: trailingAnchor),
            rows.topAnchor.constraint(equalTo: content.topAnchor),
            rows.bottomAnchor.constraint(equalTo: content.bottomAnchor, constant: -10),
            rows.leadingAnchor.constraint(equalTo: content.leadingAnchor, constant: 12),
            rows.trailingAnchor.constraint(equalTo: content.trailingAnchor, constant: -12),
            rows.widthAnchor.constraint(equalTo: scroll.frameLayoutGuide.widthAnchor, constant: -24)
        ])
    }

    required init?(coder: NSCoder) { fatalError("Programmatic view") }

    func divider() {
        let line = UIView()
        line.backgroundColor = .separator
        line.heightAnchor.constraint(equalToConstant: 0.5).isActive = true
        rows.addArrangedSubview(line)
    }

    func action(_ title: String, image: UIImage?, subtitle: String? = nil, disclosure: Bool = true,
                perform: @escaping () -> Void) {
        let button = row(title, image: image, subtitle: subtitle, disclosure: disclosure)
        button.addAction(UIAction { _ in perform() }, for: .touchUpInside)
    }

    func menu(_ title: String, symbol: String, choices: UIMenu, destructive: Bool = false) {
        let button = row(title, image: UIImage(systemName: symbol), destructive: destructive)
        button.menu = choices
        button.showsMenuAsPrimaryAction = true
    }

    func toggle(_ title: String, isOn: Bool, change: @escaping (Bool) -> Void) {
        let control = UISwitch()
        control.isOn = isOn
        control.accessibilityLabel = title
        control.addAction(UIAction { [weak control] _ in
            if let control { change(control.isOn) }
        }, for: .valueChanged)
        let button = row(title, toggle: control)
        button.addAction(UIAction { _ in
            control.setOn(!control.isOn, animated: true)
            control.sendActions(for: .valueChanged)
        }, for: .touchUpInside)
    }

    private func row(_ title: String, image: UIImage? = nil, subtitle: String? = nil,
                     disclosure: Bool = true, destructive: Bool = false, toggle: UISwitch? = nil) -> UIButton {
        let button = UIButton(type: .custom)
        if toggle == nil {
            button.accessibilityLabel = [title, subtitle].compactMap { $0 }.joined(separator: ", ")
        } else {
            button.isAccessibilityElement = false
        }
        button.layer.cornerRadius = 12
        button.configurationUpdateHandler = { $0.backgroundColor = $0.isHighlighted ? .tertiaryLabel : .clear }
        let stack = UIStackView()
        stack.alignment = .center
        stack.spacing = 12
        stack.translatesAutoresizingMaskIntoConstraints = false
        stack.isUserInteractionEnabled = false
        button.addSubview(stack)
        let ink: UIColor = destructive ? .systemRed : .label
        if let image {
            let icon = UIImageView(image: image)
            icon.contentMode = .scaleAspectFit
            icon.tintColor = ink
            icon.widthAnchor.constraint(equalToConstant: 26).isActive = true
            stack.addArrangedSubview(icon)
        }
        let labels = UIStackView()
        labels.axis = .vertical
        labels.spacing = 3
        labels.accessibilityElementsHidden = true
        func label(_ text: String, _ style: UIFont.TextStyle, _ color: UIColor) {
            let label = UILabel()
            label.text = text
            label.font = .preferredFont(forTextStyle: style)
            label.adjustsFontForContentSizeCategory = true
            label.textColor = color
            label.numberOfLines = 0
            label.setContentCompressionResistancePriority(.required, for: .vertical)
            labels.addArrangedSubview(label)
        }
        label(title, .body, ink)
        if let subtitle { label(subtitle, .subheadline, .secondaryLabel) }
        stack.addArrangedSubview(labels)
        if let toggle {
            // Keep the native switch outside the button so VoiceOver can operate it directly.
            let line = UIStackView(arrangedSubviews: [button, toggle])
            line.alignment = .center
            line.isLayoutMarginsRelativeArrangement = true
            line.directionalLayoutMargins = .init(top: 0, leading: 0, bottom: 0, trailing: 10)
            toggle.setContentHuggingPriority(.required, for: .horizontal)
            toggle.setContentCompressionResistancePriority(.required, for: .horizontal)
            rows.addArrangedSubview(line)
        } else {
            if disclosure {
                let arrow = UIImageView(image: UIImage(systemName: "chevron.forward", withConfiguration:
                    UIImage.SymbolConfiguration(pointSize: 13, weight: .semibold)))
                arrow.tintColor = .tertiaryLabel
                arrow.setContentHuggingPriority(.required, for: .horizontal)
                arrow.setContentCompressionResistancePriority(.required, for: .horizontal)
                stack.addArrangedSubview(arrow)
            }
            rows.addArrangedSubview(button)
        }
        NSLayoutConstraint.activate([
            button.heightAnchor.constraint(greaterThanOrEqualToConstant: 50),
            stack.leadingAnchor.constraint(equalTo: button.leadingAnchor, constant: 10),
            stack.trailingAnchor.constraint(equalTo: button.trailingAnchor, constant: -10),
            stack.centerYAnchor.constraint(equalTo: button.centerYAnchor),
            stack.topAnchor.constraint(greaterThanOrEqualTo: button.topAnchor, constant: 9)
        ])
        return button
    }
}

final class SizePanel: KeyboardToolPanel {
    let control: KeyboardSizeControl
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

final class SavedTextPanel: KeyboardToolPanel, UITableViewDataSource {
    private let store: SavedTextStore
    private let writable: Bool
    private let current: () -> Bool
    private let insert: (String) -> Void
    private let close: () -> Void
    private var snapshot: SavedTextStore.Snapshot?
    private var items: [SavedText] { snapshot?.items ?? [] }
    private let content = UIStackView()
    private let columns = UIDevice.current.userInterfaceIdiom == .pad ? 2 : 1
    private let table = UITableView(frame: .zero, style: .plain)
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
        table.dataSource = self
        table.backgroundColor = .clear
        table.separatorStyle = .none
        table.allowsSelection = false
        table.isPrefetchingEnabled = false
        table.estimatedRowHeight = 70
        table.rowHeight = UITableView.automaticDimension
        table.contentInsetAdjustmentBehavior = .never
        if #available(iOS 26, *) {
            table.topEdgeEffect.isHidden = true
            table.bottomEdgeEffect.isHidden = true
        }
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
        do {
            if let change = try store.changes(since: snapshot) {
                snapshot = change
                table.reloadData()
            }
        } catch {
            snapshot = nil
            table.reloadData()
            return message("Couldn’t open Saved Text.")
        }
        if items.isEmpty {
            let message = writable ? """
                စာတိုများကို မှတ်သားထားရန်အတွက်
                Paste လုပ်ပါ၊ သို့မဟုတ်
                MBoard App → Settings → Saved\u{00A0}Text တွင်\u{00A0}စီမံပါ။
                """ : """
                စာတိုများကို မှတ်သားထားရန်အတွက်
                MBoard App → Settings → Saved\u{00A0}Text တွင်\u{00A0}စီမံပါ။
                """
            let empty = TranslationResultScroll(centeredMessage: message)
            empty.label.accessibilityIdentifier = "savedTextEmpty"
            content.addArrangedSubview(empty)
        } else {
            // Returning from Preview keeps the same cells and scroll position.
            content.addArrangedSubview(table)
        }
    }

    private var rowCount: Int { (items.count + columns - 1) / columns }

    func tableView(_ tableView: UITableView, numberOfRowsInSection section: Int) -> Int {
        items.isEmpty ? 0 : rowCount + 1
    }

    func tableView(_ tableView: UITableView, cellForRowAt indexPath: IndexPath) -> UITableViewCell {
        if indexPath.row == rowCount {
            return tableView.dequeueReusableCell(withIdentifier: "hint") ?? hintCell()
        }
        let start = indexPath.row * columns
        let count = min(columns, items.count - start)
        let identifier = count == 1 ? "single" : "pair"
        let row = tableView.dequeueReusableCell(withIdentifier: identifier) as? Row
            ?? Row(identifier: identifier, count: count, columns: columns)
        for (offset, card) in row.cards.enumerated() {
            card.configure(items[start + offset], panel: self)
        }
        return row
    }

    private func hintCell() -> UITableViewCell {
        let cell = UITableViewCell(style: .default, reuseIdentifier: "hint")
        cell.backgroundColor = .clear
        cell.selectionStyle = .none
        let hint = UILabel()
        hint.accessibilityIdentifier = "savedTextHint"
        hint.numberOfLines = 0
        hint.textColor = .secondaryLabel
        let font = UIFont.preferredFont(forTextStyle: .footnote)
        hint.attributedText = NSAttributedString(
            string: "ထည့်ရန် တို့ပါ။ ကြည့်ရန် ဖိထားပါ။\nပြင်ရန် MBoard App Settings ကို ကြည့်ပါ။",
            attributes: [.font: font, .paragraphStyle: TranslationTypography.paragraph(font, alignment: .center)]
        )
        hint.translatesAutoresizingMaskIntoConstraints = false
        cell.contentView.addSubview(hint)
        NSLayoutConstraint.activate([
            hint.topAnchor.constraint(equalTo: cell.contentView.topAnchor),
            hint.leadingAnchor.constraint(equalTo: cell.contentView.leadingAnchor),
            hint.trailingAnchor.constraint(equalTo: cell.contentView.trailingAnchor),
            hint.bottomAnchor.constraint(equalTo: cell.contentView.bottomAnchor)
        ])
        return cell
    }

    private func insertSavedItem(_ item: SavedText) {
        guard current(), !reviewing else { return }
        pasteRequest = nil
        do {
            if let newer = try store.changes(since: snapshot), !newer.items.contains(item) {
                return message("Reopen Saved Text to refresh.")
            }
        } catch { return message("Reopen Saved Text to refresh.") }
        insert(item.text)
    }

    private final class Row: UITableViewCell {
        let cards: [Card]

        init(identifier: String, count: Int, columns: Int) {
            cards = (0..<count).map { _ in Card(frame: .zero) }
            super.init(style: .default, reuseIdentifier: identifier)
            selectionStyle = .none
            backgroundColor = .clear
            let row = UIStackView(arrangedSubviews: cards)
            row.spacing = 8
            row.distribution = .fillEqually
            if count < columns { row.addArrangedSubview(UIView()) }
            row.translatesAutoresizingMaskIntoConstraints = false
            contentView.addSubview(row)
            NSLayoutConstraint.activate([
                row.leadingAnchor.constraint(equalTo: contentView.leadingAnchor),
                row.trailingAnchor.constraint(equalTo: contentView.trailingAnchor),
                row.topAnchor.constraint(equalTo: contentView.topAnchor),
                row.bottomAnchor.constraint(equalTo: contentView.bottomAnchor, constant: -8)
            ])
        }

        required init?(coder: NSCoder) { fatalError("Programmatic view") }
    }

    private final class Card: UIButton {
        private let pin = UIImageView(image: UIImage(systemName: "pin.fill"))
        private let heading = UILabel()
        private let body = UILabel()
        private weak var panel: SavedTextPanel?
        private var item: SavedText?

        override init(frame: CGRect) {
            super.init(frame: frame)
            var style: UIButton.Configuration
            if #available(iOS 26, *) {
                style = .glass()
            } else {
                style = .gray()
            }
            style.cornerStyle = .fixed
            style.background.cornerRadius = 14
            style.contentInsets = .zero
            configuration = style
            pin.preferredSymbolConfiguration = .init(textStyle: .caption1)
            pin.setContentHuggingPriority(.required, for: .horizontal)
            let labels = UIStackView(arrangedSubviews: [heading, body])
            labels.axis = .vertical
            labels.spacing = 4
            let line = UIStackView(arrangedSubviews: [pin, labels])
            line.isUserInteractionEnabled = false
            line.alignment = .center
            line.spacing = 5
            line.translatesAutoresizingMaskIntoConstraints = false
            addSubview(line)
            NSLayoutConstraint.activate([
                line.leadingAnchor.constraint(equalTo: leadingAnchor, constant: 12),
                line.trailingAnchor.constraint(equalTo: trailingAnchor, constant: -12),
                line.topAnchor.constraint(equalTo: topAnchor, constant: 10),
                line.bottomAnchor.constraint(equalTo: bottomAnchor, constant: -10),
                heightAnchor.constraint(greaterThanOrEqualToConstant: 54)
            ])
            accessibilityHint = "Insert saved text. Hold to preview."
            addTarget(self, action: #selector(tap), for: .touchUpInside)
            addGestureRecognizer(UILongPressGestureRecognizer(target: self, action: #selector(hold)))
            accessibilityCustomActions = [UIAccessibilityCustomAction(name: "Preview") { [weak self] _ in
                self?.preview() ?? false
            }]
        }

        required init?(coder: NSCoder) { fatalError("Programmatic view") }

        private func setText(_ text: String, on label: UILabel, lines: Int, weight: UIFont.Weight = .regular) {
            let font = UIFontMetrics(forTextStyle: .callout).scaledFont(
                for: .systemFont(ofSize: 16, weight: weight), maximumPointSize: 23
            )
            label.attributedText = NSAttributedString(string: text, attributes: [
                .font: font, .paragraphStyle: TranslationTypography.paragraph(font, alignment: .natural)
            ])
            label.numberOfLines = lines
            label.lineBreakMode = .byTruncatingTail
            label.setContentCompressionResistancePriority(.defaultLow, for: .horizontal)
        }

        func configure(_ item: SavedText, panel: SavedTextPanel) {
            self.panel = panel
            self.item = item
            let title = item.title.trimmingCharacters(in: .whitespacesAndNewlines)
            let preview = String(item.text.trimmingCharacters(in: .whitespacesAndNewlines).prefix(96))
            pin.isHidden = !item.pinned
            heading.isHidden = title.isEmpty
            setText(title, on: heading, lines: 1, weight: .semibold)
            setText(preview, on: body, lines: title.isEmpty ? 2 : 1)
            body.textColor = title.isEmpty ? .label : .secondaryLabel
            let caption = title.isEmpty ? preview : title + ", " + preview
            accessibilityLabel = item.pinned ? "Pinned, " + caption : caption
        }

        @objc private func tap() {
            if let item { panel?.insertSavedItem(item) }
        }

        @objc private func hold(_ gesture: UILongPressGestureRecognizer) {
            if gesture.state == .began { _ = preview() }
        }

        private func preview() -> Bool {
            guard let item, let panel, !panel.reviewing, panel.current() else { return false }
            panel.review(item, adding: false)
            return true
        }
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
