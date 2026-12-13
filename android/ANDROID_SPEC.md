# Android typing contract

Android 8+ (API 26). A launcher and a BIND_INPUT_METHOD protected system keyboard. No account, network, content logging or analytics. Never use real personal data in tests.

## Typing

Burmese is the initial language. The abc and ကခ keys name their destination. Persist the language for prose only. Start password, email and URL fields in English with manual switching. Show dedicated digit, phone and date pads. Passwords, numeric and non-text input and NO_PERSONALIZED_LEARNING fields are literal. No text reads, composition or alternate previews there. Email and URL allow explicit Burmese composition with punctuation suited to their field and no surrounding text reads.

Burmese composition owns only a marked BMP segment, sealed before the next key at 64 units. Finish without reinsertion. Delete one scalar while composing, delegate committed text and selected ranges to the host. Drop state on field, restart, changed range, external cursor movement or dismissal. Failed composition switches to literal until restart without replay. All 458 recorded Gboard cases, including the residual U+200C after deleting a standalone vowel, are exact under defaults. AA correction is an opt-in spelling aid.

Hold for the default alternate and keep holding for a strip of additional choices. Slide horizontally then release. Accessibility actions expose the choices. Quick Space swipes switch language. Hold and drag Space for editor-native cursor movement. Double Space inserts the sentence ending after an unchanged word. Shift is one-shot, with English double-tap lock. Sentence capitalization respects host flags. Mixed-script spacing inserts one space when entering a word after the other script. Shortcuts stay off in literal fields.

## Editor safeguards

Read bounded prose windows with absolute UTF-16 offsets. Each nontrivial replacement checks the original generation, selection, context and exact old text. Use one selection and one commit inside a batch. Never retry an ambiguous result. Only expose undo after the editor confirms both the insertion and neighbors. Reject stale or clipped edits. Keep one in-memory undo receipt and clear at field boundaries.
