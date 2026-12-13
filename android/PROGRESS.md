# Android handoff · release candidate

Local branch **codex/android-native**. M1 checkpoint **522ba2f**. The candidate application and instrumentation are at **b0f5462**, version 7 (1.0.0-rc1). The export's revision.txt identifies its documentation and verification checkpoint. Only android/ changed. No remote push, merge, PR, published build, external CI run or production signing.

## Status

- All seven implementation stages have an Android implementation. Host, package and Cloud emulator coverage is in RESULTS.md. Keep the P0 physical-device and release-owner checks open. This is a review build.
- Open README.md for setup, model installation, complete build commands and archive recovery. See ANDROID_SPEC.md for expected behavior and IMPLEMENTATION_PLAN.md for scope. Start the next pass with DEVICE_CHECKLIST.md.
- The Cloud handoff root contains the original M1 ZIP, app APK, smoke APK and checksums. Subfolders m2-d53e4f0, m3-1d96f87, m4-530f467, m5-d0ce6a0 m6-7576485 and m7-4a750d8 contain earlier snapshots. The optional model is in models-a548291/MBoard-English-Myanmar.zip. It is separate from all application builds.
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

77 host tests passed. Application debug and release lint and the separate editor probe lint are clean. The ARM64 and x86-64 reference decoders agreed on 14 raw outputs. The hardware pass is still outstanding. The final candidate guest repeat and clean exported build are in progress at this safety checkpoint.
