# Android typing contract

Android 8+ (API 26). A launcher and a BIND_INPUT_METHOD protected system keyboard. No account, network, content logging or analytics. Never use real personal data in tests.

## Typing

Burmese is the initial language. The abc and ကခ keys name their destination. Persist the language for prose only. Start password, email and URL fields in English with manual switching. Show dedicated digit, phone and date pads. Passwords, numeric and non-text input and NO_PERSONALIZED_LEARNING fields are literal. No text reads, composition or alternate previews there. Email and URL allow explicit Burmese composition with punctuation suited to their field and no surrounding text reads.

Burmese composition owns only a marked BMP segment, sealed before the next key at 64 units. Finish without reinsertion. Delete one scalar while composing, delegate committed text and selected ranges to the host. Drop state on field, restart, changed range, external cursor movement or dismissal. Failed composition switches to literal until restart without replay. All 458 recorded Gboard cases, including the residual U+200C after deleting a standalone vowel, are exact under defaults. AA correction is an opt-in spelling aid.

Hold for the default alternate and keep holding for a strip of additional choices. Slide horizontally then release. Accessibility actions expose the choices. Quick Space swipes switch language. Hold and drag Space for editor-native cursor movement. Double Space inserts the sentence ending after an unchanged word. Shift is one-shot, with English double-tap lock. Sentence capitalization respects host flags. Mixed-script spacing inserts one space when entering a word after the other script. Shortcuts stay off in literal fields.

## Editor safeguards

Read bounded prose windows with absolute UTF-16 offsets. Each nontrivial replacement checks the original generation, selection, context and exact old text. Use one selection and one commit inside a batch. Never retry an ambiguous result. Only expose undo after the editor confirms both the insertion and neighbors. Reject stale or clipped edits. Keep one in-memory undo receipt and clear at field boundaries.

## Writing assistance

In regular text only, a 60 ms debounce feeds an ordered background dictionary worker. Up to three tappable offers include the literal spelling, contractions, corrections, splits and context predictions. English uses local MBoard vocabulary and Tatoeba-derived continuations. Burmese uses conversational phrases and a sorted Myanmar dictionary. Completion inside a Burmese run with more Burmese text on the right is deliberately conservative. Symbols suppress next words. After a suggestion, defer English spacing until another Latin letter. Arithmetic offers both the result and completed equation after =. Limit two signed decimal operands to 12 digits each, with Myanmar or ASCII digits and + − * × / ÷ (type ASCII minus).

The personal dictionary belongs to this installation. Store at most 128 user-created shortcut pairs. Automatic Space expansion requires a single distinct match and is off by default. Immediate Delete restores the shortcut only after checking the entire expansion and context. No expansion or learning in sensitive, URL, email, no-suggestions or numeric fields.

Learning is off by default. If enabled with suggestions, store up to 256 confirmed choices or eligible complete English words entered with this keyboard, with up to six previous-word associations and a 30-day ranking half-life. Everyday words qualify after two uses, others after three, quoted spellings immediately. Forget one or clear all. Turning learning off leaves local records intact and stops use. The private file is excluded from backup. Accepted shortcuts, calculations and arbitrary editor windows do not go into learned history.

## Experience

The launcher explains system enablement and selection, with an unsaved practice field. Android settings remain under user control. The keyboard scales to available height. Expose named TalkBack actions on native buttons, include visual key gaps in touch bounds, and fit stacked marks by ink bounds. Offer the system palette, five fixed palettes and one cropped photo. The local picker copy is sampled and re-encoded as JPEG with no source metadata. Store only one private file, with position control and erasure.

Emoji use the licensed Unicode list and CLDR Myanmar and English annotations. Skip unavailable glyphs. The catalog, ranking and search run off the UI thread. Long press to select a supported variant. Keep eight recent choices locally, with a clear action. Search is composed on a separate keyboard buffer and never goes to the editor. Omit emoji in sensitive fields.

## Speech and MSpeech Lite

Burmese only. No speech service, account or internet. Bundled Apache-2.0 Freococo with a 4-bit projection graph, FP16 storage of convolution weights, and ONNX Runtime for Android 1.24.2. The two supported Android ABIs are arm64-v8a and x86_64.

MSpeech Lite can request RECORD_AUDIO on explicit action without installing the keyboard. A separate opt-in enables a keyboard microphone in eligible ordinary prose. The launcher and keyboard share a single foreground recorder. Stop on tap, an audible phrase followed by 1.8 s of silence or 20 s. Cancel on loss of the field, dismissal or app backgrounding. Use mono PCM at 16 kHz with a 48 kHz fallback, release the microphone before inference and discard audio buffers after processing. Never store audio or include spoken content in logs. Human review precedes insert or Save.

A keyboard recording starts with an empty selection and a readable cursor context. Compare the field and cursor again before insertion. Offer one verified undo. Do not learn the phrase or save it as a note. In the app, explicitly saved text goes to local SQLite with date filtering, editable history, full-text copy, user-initiated sharing, single deletion and clear history. Changing the original invalidates its translation.
