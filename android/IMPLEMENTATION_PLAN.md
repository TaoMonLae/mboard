# Android delivery plan

This branch is independent of the Apple targets. The Android work lives in android/. Keep the original M1 archives immutable. M1 through RC1 are on codex/android-native. The version 8 hardening pass is on codex/android-rc2 from integrated checkpoint 1258753. Use local commits and separate versioned exports. No remote workflow or production signing is part of this handoff.

| Milestone | Delivered scope | Verification to keep |
| --- | --- | --- |
| 1 · Foundation | System IME, setup and practice, baseline 522ba2f | Byte-identical fixture and all 458 exact comparisons, signed debug pair |
| 2 · Typing | Pure Kotlin session, editor transactions, field-aware layouts, spacing, aa, holds, gestures, feedback and preferences | Ownership, stale selection and connection tests, repeat and cancellation, external editor |
| 3 · Writing | Bilingual completions and predictions, optional local learning, replacements, calculator and undo | Corpus licenses, lookup measurements, erasure, stale-context refusal and literal fields |
| 4 · Experience | Setup, adaptive rendering, named keys and alternates, palettes, photo and bilingual emoji | Native graphics on the JVM, platform glyph filtering, recents, photo handling and IME search |
| 5 · Speech | Offline Freococo, Android recording, distinct IME opt-in, pending insert and MSpeech Lite | Published sample on CPU and Android, bounded buffers, permission denial and note lifecycle |
| 6 · Translation | Verified optional model, native decoder, English ↔ Burmese, explicit clipboard, note and keyboard reviews | Original digests, C++ and JNI checks, two directions, cancellation, reviewed edits and undo |
| 7 · Candidate | Privacy and stability review, APK checks, repeatable guest suites, debug upgrade and rollback, independent rebuild and recovery | See RESULTS.md for executed checks and DEVICE_CHECKLIST.md for open hardware and distribution gates |

## Next decisions

1. Finish the P0 physical-device and current Android checks. Treat loss of surrounding text, private data retention, microphone leaks, crashes and incorrect-target edits as blockers.
2. Run the P1 language, accessibility, sizing and sustained-load pass. Use synthetic or consented fixtures and record any failing sequence as an Android regression.
3. Rebuild after changes, rerun ci/check.sh and the applicable guest suites, and export a new revision. Keep the current candidate intact.
4. Leave owner signing, distribution and remote CI for explicit release authorization. Additional translation languages are optional future work.
