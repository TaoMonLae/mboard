# Android RC2 · private review

Start at codex/android-rc2. The integration base is 1258753 with both 0d36f84 (Android RC1) and e2b39a3 (iOS). All new tracked work stays in android/. Version 8, 1.0.0-rc2. Keep earlier exports immutable.

- 9db5cfb protects field identity, syllables, verified alternates, learned context and gesture ownership.
- 7266636 secures dialogs, keeps failed note saves across rotation, validates paste and supports interrupted model imports.
- 2060bb0 stages build 8, the signing gate, API 26 fallback test and deterministic stress tests.
- First checkpoint passed 94 host tests. Further gates are tracked in RESULTS.md. Use revision.txt for the exact snapshot.

# Historical RC1 notes

## Integration with iOS

The repository includes the original Android RC1 through `0d36f84` and the iOS haptic strength change from `e2b39a3`. Builds from the integrated source add Gentle and Normal on Android 8.1+ and retain the existing feedback mode. The original cloud APK and visual guide predate this setting. See [Android behavior](ANDROID_SPEC.md#typing) and [device checks](DEVICE_CHECKLIST.md).

## Original cloud handoff

Local branch **codex/android-native**. M1 checkpoint **522ba2f**. The candidate application and instrumentation are at **b0f5462**, version 7 (1.0.0-rc1). The export's revision.txt identifies its documentation and verification checkpoint. Only android/ changed. No remote push, merge, PR, published build, external CI run or production signing.

## Status

- All seven implementation stages have an Android implementation. Host, package and Cloud emulator coverage is in RESULTS.md. Keep the P0 physical-device and release-owner checks open. This is a review build.
- Open README.md for setup, model installation, complete build commands and archive recovery. See ANDROID_SPEC.md for expected behavior and IMPLEMENTATION_PLAN.md for scope. Start the next pass with DEVICE_CHECKLIST.md.
- The Cloud handoff root contains the original M1 ZIP, app APK, smoke APK and checksums. Subfolders m2-d53e4f0, m3-1d96f87, m4-530f467, m5-d0ce6a0, m6-7576485, m7-4a750d8 and safety-5e940af contain earlier snapshots. The optional model is in models-a548291/MBoard-English-Myanmar.zip. It is separate from all application builds.
- During this Cloud session, Bash can source /tmp/mb/env for a prepopulated SDK and Gradle cache. Treat all /tmp/mb content as disposable. The source ZIP, Git bundle and pinned tool instructions are the portable recovery paths. Use a fresh authorized SDK on another machine.
- M7 includes a real separate-package editor harness, protected model and editor workflows, voice-note draft safeguards, local erasure tests, Android 15 native rendering on the JVM and a package checker. The extra editor app is excluded from normal builds. The CI template is inactive.

## Local implementation history

| Stage | Commits | Scope |
| --- | --- | --- |
| M1 | 522ba2f | Original portable baseline and fixture |
| M2 | 0826655, d53e4f0 | Pure typing logic and IME interaction |
| M3 | c26bedc, 1d96f87 | Dictionaries, local personalization, replacements, calculations and undo |
| M4 | 530f467 | Setup, themes, sizing, accessible rendering and emoji |
| M5 | 0be5b53, d0ce6a0 | Freococo, recording, opt-in keyboard dictation and saved notes |
| M6 | 56d2a63, 7576485 | Native translator, verified file management, draft, clipboard and note review |
| M7 | 924c666, 515e745, 6ff0d8b, 55a6e79, bd39b03 | Editor, privacy, accessibility, performance, tests, packaging and 28 Burmese continuation contexts |
| RC1 | 4a750d8, b0f5462 | First M7 snapshot and disputed-selection fix with four additional integration tests |
| Verification | 5e940af, 060b775 | ARM64 comparison, bundle recovery, clean offline verification and a visual guide from Android View tests |

## Verification and next session

- 77 host tests passed, including 458 exact Unicode cases. Debug, release and editor probe lint were clean. The ARM64 and x86-64 decoders agreed on all 14 raw outputs. Four short English prompts echoed before the punctuation retry. Review translation quality with fluent readers.
- The standalone 5e940af safety export rebuilt offline with byte-identical APKs. For the RC1 rebuild see verification/candidate/clean-rc1.log. The debug and unsigned release APKs are separate. The test APKs and reports are also in MBoard-review-kit.zip.
- The Android 8.1 guest passed the version 7 system IME, external editor, calculator and emoji, public speech sample, bidirectional model and draft translation suites. Both Add below and Replace restored the exact original on Undo. The in-place M1 upgrade passed. A debug-only downgrade missed one key in the M1 smoke test, which passed on a delayed retry. Restoring version 7 also passed.
- Begin with DEVICE_CHECKLIST.md on authorized hardware. Prioritize a current ARM64 phone with 16 KiB pages, privacy and selection handling in real apps, live microphone interruptions and Files import. Android 12 and 15 software emulators had system watchdog failures without KVM. Android 15 coverage here is through Robolectric.
- To resume, verify SHA256SUMS and revision.txt in the latest rc1 folder. Use the bundle for the branch or the source ZIP for a standalone build. Follow README.md before making a new local checkpoint.
