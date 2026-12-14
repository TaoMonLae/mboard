#if canImport(UIKit)
import SwiftUI

struct ResizeKeyboard: View {
    enum Part: String, CaseIterable { case height = "Height", burmese = "မြန်မာ", english = "English" }
    @State var draft: KeyboardScale
    var preview: ((KeyboardScale, Part) -> Void)?
    let finish: (KeyboardScale?) -> Bool
    @State private var part = Part.height
    @State private var failed = false

    private var percent: Binding<Double> {
        let key: WritableKeyPath<KeyboardScale, Int>
        switch part {
        case .height: key = \.height
        case .burmese: key = \.burmese
        case .english: key = \.english
        }
        return Binding(get: { Double(draft[keyPath: key]) }, set: { draft[keyPath: key] = Int($0.rounded()) })
    }

    var body: some View {
        VStack(spacing: 4) {
            Picker("Adjust", selection: $part) {
                ForEach(Part.allCases, id: \.self) { Text($0.rawValue).tag($0) }
            }
            .pickerStyle(.segmented)
            HStack {
                Slider(value: percent, in: (part == .height ? 75 : 80)...150, step: 5)
                    .accessibilityIdentifier("keyboardScale")
                    .accessibilityLabel(part.rawValue)
                    .accessibilityValue("\(Int(percent.wrappedValue))%")
                Text("\(Int(percent.wrappedValue))%").monospacedDigit().frame(width: 56)
            }
            HStack {
                Button("Cancel") { _ = finish(nil) }
                Spacer()
                Button("Reset") { draft = KeyboardScale() }
                Spacer()
                Button("Done") { failed = !finish(draft) }.buttonStyle(.borderedProminent)
                    .accessibilityIdentifier("resizeDone")
            }
            if failed { Text("Couldn’t save. Try again.").font(.caption) }
            if preview == nil {
                HStack {
                    ForEach(["က", "ဋ္ဌ", "A", "b"], id: \.self) { key in
                        let my = key.first?.isASCII == false
                        Text(key).font(.system(size: CGFloat(my ? draft.burmese : draft.english) * 0.22))
                            .minimumScaleFactor(0.5).lineLimit(1)
                            .frame(maxWidth: .infinity).frame(height: CGFloat(draft.height) * 0.55)
                            .background(Color(uiColor: .secondarySystemGroupedBackground), in: RoundedRectangle(cornerRadius: 8))
                    }
                }.padding(.top, 12)
                Text("Keys and labels fit the available space.").font(.footnote).foregroundStyle(.secondary)
            }
        }
        .dynamicTypeSize(...DynamicTypeSize.large)
        .padding(.horizontal, 14).padding(.vertical, 6)
        .background(Color(uiColor: .systemGroupedBackground))
        .onChange(of: draft) { preview?($0, part) }
        .onChange(of: part) { preview?(draft, $0) }
    }
}

struct SavedTextPanel: View {
    let writable: Bool
    let current: () -> Bool
    let insert: (String) -> Void
    let close: () -> Void
    private let store = SavedTextStore()
    @State private var items = [SavedText]()
    @State private var review: SavedText?
    @State private var message: String?
    @State private var confirmDelete = false

    private func load() {
        do { items = try store.load() }
        catch { message = "Couldn’t open Saved Text." }
    }

    private func save(_ next: [SavedText]) {
        guard writable, current() else { return }
        do {
            items = try store.save(next, replacing: items)
            review = nil
            message = nil
        } catch {
            message = "Couldn’t save. Reopen Saved Text and try again."
        }
    }

    var body: some View {
        VStack(spacing: 4) {
            HStack {
                if review != nil {
                    Button("Back") { review = nil; message = nil }
                } else {
                    Text("Saved Text").font(.headline)
                }
                Spacer()
                if writable && review == nil {
                    PasteButton(payloadType: String.self) { strings in
                        guard current() else { return }
                        guard items.count < SavedTextStore.limit else {
                            message = "Remove an item first (128 limit)."
                            return
                        }
                        guard strings.count == 1, let text = strings.first, SavedText(text: text).valid else {
                            message = "Paste one text item up to 4096 characters."
                            return
                        }
                        message = nil
                        review = SavedText(text: text)
                    }
                }
                Button(action: close) {
                    Image(systemName: "xmark.circle.fill").font(.title2).frame(width: 44, height: 40)
                }.accessibilityLabel("Close panel")
            }
            if let message { Text(message).font(.footnote) }
            if let item = review {
                ScrollView { Text(verbatim: item.text).frame(maxWidth: .infinity, alignment: .leading) }
                if items.contains(item) {
                    if writable {
                        HStack {
                            Button("Delete", role: .destructive) { confirmDelete = true }
                            Spacer()
                            Button(item.pinned ? "Unpin" : "Pin") {
                                var changed = item
                                changed.pinned.toggle()
                                save(items.map { $0.id == item.id ? changed : $0 })
                            }
                        }
                        .confirmationDialog("Delete saved text?", isPresented: $confirmDelete) {
                            Button("Delete", role: .destructive) { save(items.filter { $0.id != item.id }) }
                        }
                    }
                } else {
                    Button("Save") { save(items + [item]) }.buttonStyle(.borderedProminent)
                }
            } else {
                ScrollView {
                    LazyVGrid(columns: [.init(.flexible()), .init(.flexible())], spacing: 6) {
                        ForEach(items) { item in
                            HStack(spacing: 4) {
                                if item.pinned { Image(systemName: "pin.fill").font(.caption).foregroundStyle(.tint) }
                                Text(verbatim: item.title.isEmpty ? String(item.text.prefix(96)) : item.title)
                                    .lineLimit(2).frame(maxWidth: .infinity, alignment: .leading)
                            }
                            .padding(.horizontal, 10).frame(height: 60)
                            .background(Color(uiColor: .secondarySystemGroupedBackground), in: RoundedRectangle(cornerRadius: 12))
                            .contentShape(Rectangle())
                            .onLongPressGesture { review = item }
                            .onTapGesture {
                                guard current(), (try? store.load().contains(item)) == true else {
                                    message = "Reopen Saved Text to refresh."
                                    return
                                }
                                insert(item.text)
                            }
                            .accessibilityElement(children: .combine).accessibilityAddTraits(.isButton)
                            .accessibilityAction(named: "Preview") { review = item }
                        }
                    }
                    Text(items.isEmpty ? "သိမ်းထားသောစာများ" : "Tap to insert. Hold to preview.").font(.subheadline)
                    Text("Manage in MBoard → Keyboard Preferences → Saved Text.")
                        .font(.footnote).foregroundStyle(.secondary)
                }
            }
        }
        .dynamicTypeSize(...DynamicTypeSize.xLarge)
        .padding(.horizontal, 12).padding(.bottom, 6)
        .background(Color(uiColor: .systemGroupedBackground))
        .onAppear(perform: load)
    }
}
#endif
