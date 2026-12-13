# Android typing contract

Android 8+ (API 26). The launcher opens a scrollable practice editor with links to input settings and the system picker. A permission-protected InputMethodService serves other apps. No network, microphone, clipboard, analytics, typed-text storage or content logging. No surrounding text reads. Only synthetic text belongs in tests.

Burmese starts by default. The language key names the destination, abc or ကခ. The choice lasts for the service lifetime. Shift affects one tap. The symbol page offers ASCII digits and punctuation. Burmese Shift offers Myanmar digits and stacked forms. Hold ုံ for င်္ or ် for ္. Delete repeats on hold. Return passes through to the editor or performs a standard Go, Next, Previous, Search, Send or Done action once.

Own only the active Myanmar segment, bounded at 64 UTF-16 units before the next key. Use setComposingText with cursor after the segment. Finish the span without reinserting it on boundaries and language changes. Delete one BMP scalar in composition and delegate other deletion to the editor. Drop ownership on a changed range, selection or field. A failed composing call switches to literal keys until the next input session. Never retry an ambiguous insertion. Passwords, non-text input and no-personalized-learning fields always use literal order without composition or key previews.

The 458 recorded Gboard cases are an exact scalar contract, including U+200C after deleting an unbound ေ. No fixture exceptions. Private fields deliberately bypass these rules. This first version uses explicit switching, primary holds and a single symbol page. There is no inferred spelling correction or rewriting of committed text.
