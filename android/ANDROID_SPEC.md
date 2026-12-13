# MBoard Android product specification

Version 1.0.0-rc1 (7) · org.eimg.mboard · Android 8+ (API 26) · target 35 · arm64-v8a and x86_64

The launcher works independently of IME activation. Android controls enablement and selection. The IME service requires BIND_INPUT_METHOD. The only runtime permission is RECORD_AUDIO. No internet permission, account, analytics, input logs, clipboard listener, microphone service or automatic downloads. A document provider, browser, clipboard or share recipient can handle data only through the corresponding user action. Use synthetic data for tests.

## Components and data

- The app module contains the launcher, system IME and private activities. The optional probe module and instrumentation run only as separate test APKs.
- engine/ holds pure Kotlin composition, key layers, spacing, ranking, edit receipts, emoji and speech rules. editor/ owns InputConnection and asynchronous lookup. Keyboard coordinates field lifecycle, keys and panels. ui/ implements native Android views. speech/ handles the microphone, local ONNX Runtime and SQLite. translation/ owns model files, segmentation and JNI. native/ contains the C++17 decoder.
- Transient editor windows, audio, undo, active reviews and practice text stay in memory. Preferences, personal replacements, opted-in learning, optional recent emoji, a chosen photo, imported model files and explicitly saved text notes stay in private app storage. Backup and device transfer are excluded. Saved records rely on Android app isolation. The app does not manage a separate encryption key. Private dictionary, voice and translation screens request FLAG_SECURE.
- Password and privacy behavior relies on accurate host EditorInfo flags. The IME cannot detect a mislabelled password field. Android or a host editor may reject, delay or transform edits. Never reissue a write whose effect is unknown.

## Typing

Burmese is the initial language. The abc and ကခ keys name their destination. Persist the language for prose only. Start password, email and URL fields in English with manual switching. Show dedicated digit, phone and date pads. Passwords, numeric and non-text input and NO_PERSONALIZED_LEARNING fields are literal. No text reads, composition or alternate previews there. Email and URL allow explicit Burmese composition with punctuation suited to their field and no surrounding text reads.

Burmese composition owns only a marked BMP segment, sealed before the next key at 64 units. Finish without reinsertion. Delete one scalar while composing, delegate committed text and selected ranges to the host. Drop state on field, restart, changed range, external cursor movement or dismissal. Failed composition switches to literal until restart without replay. All 458 recorded Gboard cases, including the residual U+200C after deleting a standalone vowel, are exact under defaults. AA correction is an opt-in spelling aid.

Hold for the default alternate and keep holding for a strip of additional choices. Slide horizontally then release. Accessibility actions expose the choices. Quick Space swipes switch language. Hold and drag Space for editor-native cursor movement. Double Space within 450 ms inserts the sentence ending after an unchanged word. A visual dotted circle explains combining marks and never enters the text. Choose 210, 335 or 500 ms holds and optional double-tap alternates. Shift is one-shot, with English double-tap lock. Sentence capitalization respects host flags. Mixed-script spacing inserts one space when entering a word after the other script. Shortcuts stay off in literal fields.

Haptic feedback stays Off by default. Alternates and Every tap control when the keyboard vibrates. Android 8.1 and later offer an independent Haptic strength setting for both languages. Gentle (default) requests the system keyboard release tick. Normal requests the original keyboard tap. Selecting a strength saves it and previews one tick unless feedback is Off. Android 8.0 keeps the original tap and hides the strength setting. The device controls actual intensity and may render both requests identically. Haptics and key sounds respect Android controls.

## Editor safeguards

Read bounded prose windows with absolute UTF-16 offsets. Each nontrivial replacement checks the original generation, selection, context and exact old text. Prefer getSurroundingText on API 31+ and fall back to a bounded view of extracted text. Use one selection and one commit inside a batch. Never retry an ambiguous result. Only expose undo after the editor confirms both the insertion and neighbors. Reject stale or clipped edits. If the editor selects a different range or leaves an uncertain result, consume the triggering key. Stop held Delete after a failed undo. No fallback keystroke may overwrite the disputed selection. Keep one in-memory undo receipt and clear at field boundaries.

## Writing assistance

In regular text only, a 60 ms debounce feeds an ordered background dictionary worker. Up to three tappable offers include the literal spelling, contractions, corrections, splits and context predictions. English uses local MBoard vocabulary and Tatoeba-derived continuations. Burmese uses 72 conversational expressions, 41,113 dictionary entries and 28 contexts for continuations after Space. English has 4,386 next-word contexts plus common phrases and corrections. Calculations and shortcuts can be offered without a cold dictionary load. Completion inside a Burmese run with more Burmese text on the right is deliberately conservative. Symbols suppress next words. After a suggestion, defer English spacing until another Latin letter. Arithmetic offers both the result and completed equation after =. Limit two signed decimal operands to 12 digits each, with Myanmar or ASCII digits and + - * × / ÷. Division uses 12 significant digits and half-even rounding.

The personal dictionary belongs to this installation. Store at most 128 user-created shortcut pairs. Automatic Space expansion requires a single distinct match and is off by default. Immediate Delete restores the shortcut only after checking the entire expansion and context. No expansion or learning in sensitive, URL, email, no-suggestions or numeric fields.

Learning is off by default. If enabled with suggestions, store up to 256 confirmed choices or eligible complete English words entered with this keyboard, with up to six previous-word associations and a 30-day ranking half-life. Everyday words qualify after two uses, others after three, quoted spellings immediately. Burmese association keys require a complete space-separated phrase from the conversational vocabulary. Cross-script associations are excluded. Forget one or clear all. Turning learning off leaves local records intact and stops use. The private file is excluded from backup. Accepted shortcuts, calculations and arbitrary editor windows do not go into learned history.

## Experience

The launcher explains system enablement and selection, with an unsaved practice field. Android settings remain under user control. The keyboard scales to available height. Expose named TalkBack actions on native buttons, include visual key gaps in touch bounds, and fit stacked marks by ink bounds. Offer the system palette, five fixed palettes and one cropped photo. The local picker copy is sampled and re-encoded as JPEG with no source metadata. Store only one private file, with position control and erasure.

Emoji use the licensed Unicode list and CLDR Myanmar and English annotations. Skip unavailable glyphs. The catalog, ranking and search run off the UI thread. Long press to select a supported variant. Keep up to eight recent choices locally by default, with a retention switch and separate clear action. Search is composed on a separate keyboard buffer and never goes to the editor. Omit emoji in sensitive fields.

## Speech and MSpeech Lite

Burmese only. No speech service, account or internet. Bundled Apache-2.0 Freococo with a 4-bit projection graph, FP16 storage of convolution weights, and ONNX Runtime for Android 1.24.2. The two supported Android ABIs are arm64-v8a and x86_64.

MSpeech Lite can request RECORD_AUDIO on explicit action without installing the keyboard. A separate opt-in enables a keyboard microphone in eligible ordinary prose. The launcher and keyboard share a single foreground recorder. Stop on tap, an audible phrase followed by 1.8 s of silence or 20 s. Cancel on loss of the field, dismissal or app backgrounding. Use mono PCM at 16 kHz with a 48 kHz fallback, release the microphone before inference and discard audio buffers after processing. Never store audio or include spoken content in logs. Human review precedes insert or Save.

A keyboard recording starts with an empty selection and a readable cursor context. Compare the field and cursor again before insertion. Offer one verified undo. Do not learn the phrase or save it as a note. In the app, explicitly saved text goes to local SQLite with date filtering, editable history, full-text copy, user-initiated sharing, single deletion and clear history. Changing the original invalidates its translation. A draft survives rotation in memory. Back and Cancel ask before discarding unsaved changes. Process death can remove an unsaved draft.

## Translation

The optional Freococo MyanmarTranslator 210M Pro model covers English and Burmese, offline in either direction. No automatic downloads. The launcher accepts the separate stored ZIP or each original from the publisher through the local Android document picker. External download links open only by user action. Require exact byte counts and pinned SHA-256 digests. Verify an entire pair before publishing. Recover previous complete versions after interrupted swaps. Verify before first use in a new process and on manual request. Remove deletes installed and staged copies, retaining saved notes.

Share one serial inference and installation queue. Use static SentencePiece and a read-only mapped BF16 model. Check cancellation between layers. Up to 2,000 written units, 32 KiB and 128 model passes of at most 128 input tokens each. Reject invalid and null characters. Decline new inference when Android reports memory pressure. Keep line separators and indentation outside inference. Preserve stacks when splitting. If a short English passage produces no Burmese, retry with a period when eligible and flag the punctuation change. Flag echoed and uncertain output. Do not guarantee translation accuracy.

The launcher accepts typed text or a single plain text paste on explicit request. No clipboard listeners or URI resolution. Copy writes only the requested text and asks Android to hide the preview. Saved notes can retain a translation when explicitly requested. Use the original note id and text for conflict detection.

In eligible prose the IME globe translates a complete end-of-field draft. Keyboard tools provides that action and an explicit clipboard alternative. The review offers a direction switch, the original, copy, Add below and Replace, or insertion for clipboard translations. Any dismissal or selection change cancels the operation. Recheck the source, session and caret before editing. After a confirmed edit offer immediate undo. No auto-send or forced submit.
