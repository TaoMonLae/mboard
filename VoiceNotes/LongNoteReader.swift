import SwiftUI

struct LongNoteReader: View {
    @EnvironmentObject private var speech: NoteSpeech
    @Environment(\.dismiss) private var dismiss
    @Environment(\.verticalSizeClass) private var verticalSizeClass
    @ObservedObject var session: RecordingSession
    let id: UUID
    @Binding var selection: TranslationTarget?
    @Binding var preferredTarget: TranslationTarget
    let defaultTarget: TranslationTarget

    @State private var query = ""
    @State private var searching = false
    @FocusState private var searchFocused: Bool
    @State private var copied = false
    @State private var editing: Editing?
    @State private var transient = NoteTranslationState()
    @State private var pending: TranslationTarget?
    @State private var lastTarget: TranslationTarget?
    @ScaledMetric(relativeTo: .body) private var leading: CGFloat = 9

    private struct Editing: Identifiable {
        let id = UUID()
        let original: SavedTranscript
        let range: Range<String.Index>
    }

    var body: some View {
        NavigationStack {
            if let entry = session.entries.first(where: { $0.id == id }) {
                document(entry)
                    .navigationBarTitleDisplayMode(.inline)
                    .toolbar {
                        SheetCloseItem(identifier: "closeTranscript") { dismiss() }
                        ToolbarItem(placement: .principal) {
                            Text(verbatim: SavedTranscript.elapsed(entry.duration ?? 0))
                                .font(.subheadline).monospacedDigit().foregroundStyle(.secondary)
                        }
                        ToolbarItemGroup(placement: .navigationBarTrailing) {
                            if selection == nil {
                                Button {
                                    let text = entry.displayedText
                                    edit(entry, range: text.startIndex..<text.endIndex)
                                } label: { Label("Edit", systemImage: "pencil") }
                                .accessibilityIdentifier("editLongNote")
                            }
                            ShareLink(item: displayed(entry) ?? entry.displayedText)
                                .disabled(displayed(entry) == nil)
                        }
                    }
            }
        }
        .onAppear { lastTarget = selection }
        .onChange(of: selection) { target in
            if let target { lastTarget = target } else { pending = nil }
            endSearch()
            copied = false
            speech.stopNote(id)
        }
        .onDisappear { speech.stopNote(id) }
        .sheet(item: $editing) { edit in
            let original = edit.original.displayedText
            TranscriptEditor(text: String(original[edit.range])) { replacement in
                var updated = original
                updated.replaceSubrange(edit.range, with: replacement)
                try session.saveEdit(updated, for: edit.original)
                lastTarget = nil
                copied = false
            }
        }
    }

    private func edit(_ entry: SavedTranscript, range: Range<String.Index>) {
        speech.stopNote(id)
        editing = Editing(original: entry, range: range)
    }

    private func displayed(_ entry: SavedTranscript) -> String? {
        guard let selection else { return entry.displayedText }
        let key = NoteTranslationRequest(entry, target: selection).cacheKey
        return entry.translations[key] ?? transient.unsaved[key]
    }

    private func document(_ entry: SavedTranscript) -> some View {
        let controlPadding: CGFloat = verticalSizeClass == .compact ? 4 : 12
        let text = displayed(entry)
        let request = NoteTranslationRequest(entry, target: selection ?? .english)
        let source: NoteSpeech.Source = selection == nil ? .note(id) : .translation(id, request.cacheKey)
        return VStack(spacing: 4) {
            if let notice = session.notice {
                HStack {
                    Text(notice.text).font(.footnote).lineSpacing(4)
                    Spacer(minLength: 0)
                    Button { session.dismissNotice(notice.id) } label: {
                        Label("Dismiss", systemImage: "xmark.circle.fill")
                            .labelStyle(.iconOnly).frame(width: 44, height: 44)
                    }
                }
                .foregroundStyle(.secondary).padding(.horizontal)
            }
            if selection != nil {
                NoteTranslationResult(session: session, request: request, translations: entry.translations,
                                  preview: false, active: true, transient: $transient,
                                  showOriginal: { selection = nil }) { target in
                    pending = target
                    selection = target
                }
                .id(request.cacheKey)
                .padding(.horizontal, 20)
                .padding(.top, controlPadding)
                .task(id: text != nil) {
                    guard text != nil, pending == request.target else { return }
                    preferredTarget = request.target
                    pending = nil
                }
            }
            if let text {
                paragraphs(text, entry: entry)
                    .id(request.cacheKey + (selection == nil ? "-original" : ""))
                    .scrollDismissesKeyboard(.interactively)
                NotePlayback(source: source).padding(.horizontal)
            } else { Spacer() }
            Divider()
            if searching, text != nil {
                searchBar.padding(.vertical, controlPadding)
            } else {
                HStack {
                    TranslationToggle(selection: $selection,
                                      defaultTarget: lastTarget ?? defaultTarget, inReader: true)
                    if let text {
                        Spacer()
                        if selection == nil || selection == .english {
                            NoteSpeaker(source: source, text: text)
                            Spacer()
                        }
                        Button { searching = true } label: {
                            Label("စာရှာရန်", systemImage: "magnifyingglass")
                                .labelStyle(.iconOnly).frame(width: 44, height: 44)
                        }
                        .foregroundStyle(.secondary)
                        .accessibilityIdentifier("searchNote")
                        Spacer()
                        TranscriptActionButton(symbol: copied ? "checkmark" : "doc.on.doc",
                                               label: copied ? "Copied" : "Copy displayed text", highlighted: copied) {
                            UIPasteboard.general.string = text
                            copied = true
                        }
                        .frame(width: 44, height: 44)
                        .accessibilityIdentifier("copyFullTranscript")
                        .task(id: copied) {
                            guard copied else { return }
                            try? await Task.sleep(nanoseconds: 1_600_000_000)
                            if !Task.isCancelled { copied = false }
                        }
                    }
                }
                .padding(.horizontal, 32).frame(maxWidth: 470)
                .padding(.vertical, controlPadding)
            }
        }
    }

    private func endSearch() {
        searchFocused = false
        searching = false
        query = ""
    }

    private var searchBar: some View {
        HStack(spacing: 8) {
            HStack(spacing: 8) {
                Image(systemName: "magnifyingglass").foregroundStyle(.secondary)
                TextField("စာရှာရန်", text: $query)
                    .focused($searchFocused)
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
                    .submitLabel(.search)
                    .accessibilityIdentifier("noteSearchText")
                    .onAppear { searchFocused = true }
                if !query.isEmpty {
                    Button { query = ""; searchFocused = true } label: {
                        Label("Clear search", systemImage: "xmark.circle.fill")
                            .labelStyle(.iconOnly).frame(width: 44, height: 44)
                    }.foregroundStyle(.secondary)
                }
            }
            .padding(.leading, 14)
            .frame(minHeight: 44)
            .background(Color(uiColor: .secondarySystemFill), in: Capsule())
            Button(action: endSearch) {
                Label("Close search", systemImage: "xmark")
                    .labelStyle(.iconOnly).frame(width: 44, height: 44)
            }.accessibilityIdentifier("closeNoteSearch")
        }
        .padding(.horizontal, 16).frame(maxWidth: 680)
    }

    private func paragraphs(_ text: String, entry: SavedTranscript) -> some View {
        let lines = text.split(whereSeparator: \.isNewline).filter { !$0.allSatisfy(\.isWhitespace) }
        let matching = lines.indices.filter { query.isEmpty || lines[$0].localizedCaseInsensitiveContains(query) }
        return ScrollView {
            LazyVStack(alignment: .leading, spacing: 12) {
                if matching.isEmpty { Text("ရှာမတွေ့ပါ။").foregroundStyle(.secondary) }
                ForEach(matching, id: \.self) { index in
                    let line = lines[index]
                    Text(verbatim: String(line))
                        .lineSpacing(leading)
                        .textSelection(.enabled)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .accessibilityLabel(Text(verbatim: String(line)))
                        .accessibilityIdentifier("longParagraph-\(index)")
                        .contextMenu {
                            Button { UIPasteboard.general.string = String(line) } label: {
                                Label("Copy paragraph", systemImage: "doc.on.doc")
                            }
                            if selection == nil {
                                Button { edit(entry, range: line.startIndex..<line.endIndex) } label: {
                                    Label("Edit paragraph", systemImage: "pencil")
                                }
                            }
                        }
                }
            }
            .padding(20).frame(maxWidth: 680)
        }
    }
}
