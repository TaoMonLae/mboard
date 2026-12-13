# MBoard Android device pass

Unrun hardware checks for 1.0.0-rc1, version 7. Use authorized test hardware and invented text. Record the device, OS build, ABI, page size, locale, navigation mode, app build hash and editor for every finding. Do not include personal content, audio, notes, clipboard history or production credentials. The adb scripts in ci/ are for disposable emulators only.

## P0 · Resolve before a wider trial

1. **Install and recover.** Use a recent ARM64 phone on Android 15 or later, preferably with 16 KiB pages. Keep a second keyboard enabled. Follow the launcher from first install through enable, select, practice, system keyboard picker, switching back, reboot and lock/unlock. Check the setup indicator after every return. Repeat the core path on an older, low-memory ARM64 phone. Confirm both model runtimes load in airplane mode.
2. **Protect host text.** Test a platform EditText, Compose editor, browser form, messaging draft and a long document. Try selection reversal, cursor jumps during a syllable, rapid app changes, rotation, editing in the middle, field restart, autocorrect from the host, clipboard changes and fields with length limits. Verify no duplicated text, deletion of unrelated text, auto-send or edits after dismissing a review. In a restrictive field, an unavailable edit or missing Undo is safer than a guessed range.
3. **Private inputs.** Use synthetic passwords, PIN, number, email, URL, name, address, no-suggestions and no-personalized-learning editors. Check layouts, secret key previews, suggestion suppression and restricted tools against ANDROID_SPEC.md. Check that they add no learned entries. Verify learning starts off, disabling it stops use, and both forgetting one and clearing all survive a restart. Check recent emoji opt-out and erasure separately.
4. **Microphone lifecycle.** Deny, deny permanently, grant once, revoke mid-session and try the system microphone privacy switch. Check app recording without IME setup and keyboard recording only after the separate opt-in. Try interruptions, calls, other audio, a Bluetooth route, silence, Stop, Cancel, the 20-second limit, Back, screen lock, field change and app backgrounding. Check the Android mic indicator disappears before recognition and no recording returns to a later field. Verify Insert and Undo with text on both sides. No keyboard dictation should become a saved note.
5. **Translation integrity.** Import the supplied ZIP through Files, then try both original files in either order. Test a corrupt file, short read, interrupted import, low space, cancellation, process restart, reverify and removal. Preserve the previous valid installation after a failed update. Translate in both directions offline. Test Add below, Replace, clipboard Insert and immediate Undo. Change the host or caret during inference and verify rejection. Check memory pressure while switching back to the editor. A model removal must leave saved notes intact.

## P1 · Typing and language quality

- Type ေ then က then ျ then ာ then ့ and expect ကျော့. Try က + ္ + က for က္က. Hold ုံ then type က for င်္က. Check aa correction both ways. Compare tricky sequences against the original fixture on Burmese fonts from multiple vendors.
- Check the hold timing choices, sliding alternates at each edge, a quick Space swipe, held Space drag, cancellation, repeated Delete and lifting off the key. Verify cursor movement and deletion around surrogate pairs, emoji families and Myanmar clusters. Committed deletion is controlled by the host.
- Switch scripts mid-word, try requested capitals, double Shift, double Space, the number row, symbols, locale decimal separator and custom editor actions including Go, Search, Next, Done and multiline Return. Check tap sounds, haptic modes, mute and system settings.
- Try helo, how are followed by Space, မနက်ဖြန် followed by Space, ၃×4=, an ambiguous shortcut and a unique one. Check undo of a whole expansion and suppression of one immediate re-expansion. Test emoji search in both languages, unavailable glyphs, long-press variants, recents and Back.
- Ask fluent speakers to compare Freococo with varied speakers, background noise, real short phrases and names. Review translations for meaning, register, numbers, names, code-switching, punctuation retries, line breaks, omissions and echoes. Host timing and script checks cannot establish accuracy.

## P1 · Layout, accessibility and retention

- Test short landscape, split screen, tablet, cutouts, software and hardware keys, gesture and three-button navigation, large fonts, dark mode and all keyboard palettes. Use TalkBack and Switch Access for named keys, alternate actions, toolbar changes, setup, model import and review. Check focus order and feedback when input is refused.
- Try rotated, mirrored and very large photo backgrounds. Verify crop position after restart and erasure. Review, edit, cancel, save, filter, copy, share and delete synthetic notes. Verify a changed note loses its old translation and clearing notes needs confirmation. No clipboard read should occur before an explicit action.
- Measure cold keyboard display, first and warm suggestions, sustained typing latency, memory after model use, heat and battery consumption. Record system kills, ANRs and recovery without including actual text in measurements.

## Release owner

Confirm intended OS and ABI coverage, store target API, product wording, attributions, privacy disclosures and distribution rights. Sign a new build with the owner-controlled key outside this handoff. Verify a same-key staging upgrade with real migration data and a supported recovery plan. The debug downgrade test does not establish production rollback. Do not distribute a debug APK as production or activate the workflow implicitly.
