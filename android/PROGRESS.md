# MBoard Android · private RC2

**Start here** on codex/android-rc2. Use revision.txt and SHA256SUMS in the versioned export. Read RESULTS.md and start the remaining work with DEVICE_CHECKLIST.md. For setup, model import, offline rebuild and local bundle recovery see README.md. ANDROID_SPEC.md describes behavior and IMPLEMENTATION_PLAN.md maps the milestones.

## Delivered

All seven Android stages are implemented. Version 8 (1.0.0-rc2) descends from integrated checkpoint 1258753. The prior Android branch codex/android-native ends at 0d36f84. No iOS source was changed in the Android hardening pass.

- 9db5cfb and 7266636 protect composition, field identity, personalization, private dialogs, note rotation and interrupted model imports.
- 2060bb0, b7cf4e2 and 82924fe add the version 8 checks, stress tests, late speech cancellation, compact layouts and the review guide.
- 063b4a3 and f630a0b cover failed composition release, reentrant field switches, Unicode edit boundaries, overlapping fingers, stale controls and unresponsive document providers.
- 948fb34 is the final application change. It guards the Android 8.1 haptic effect directly. 84f2e96 updates the accessibility selector for the older Android versions.
- Clean host gates passed 106 tests including 458 exact Unicode sequences and all three lint checks. The evidence folder includes earlier failures, stress seeds and the Android 8.1 guest logs. The debug upgrade, rollback and restore passed in sequence.

## Resume

Use the standalone ZIP for Android-only work or the full branch bundle for history. Keep the earlier M1 root files, milestone folders, rc1-0d36f84 and rc2-base-1258753 intact. The separate model is in models-a548291/MBoard-English-Myanmar.zip. Temporary SDK and cache locations are disposable. The inactive workflow template is in ci/.

First repeat the editor and privacy cases on a current 16 KiB ARM64 phone, then check live audio, offline translation, TalkBack, haptics and sustained performance. Use synthetic text. Distribution, remote CI and signing remain separate owner decisions.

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
