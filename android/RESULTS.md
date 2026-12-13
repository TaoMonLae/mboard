# MBoard Android 1.0.0-rc2 · build 8

Private evaluation on hosted x86-64 Linux. The product is at 948fb34 and the test harness at 84f2e96. The export records the complete Git revision in revision.txt. No iOS changes, hardware interaction, distribution, remote CI or production signing.

## What to review first

1. **Editor safety.** Verify rapid switches among fields, especially in Compose and browser editors. The keyboard now binds each operation to a particular connection and generation. It discards reads that cross a field restart, checks selection before committing a replacement and declines unsafe Unicode boundaries. A failed composition release can stop writes on that connection until the host accepts a finish. This can look like an ignored key. Retrying an uncertain text write could instead destroy existing text.
2. **Personalization and private data.** A confirmed word can contribute local context only in the same typing run. A shortcut expansion cannot seed that context. Old associations are ignored on upgrade. Private dialogs, note-save failures through rotation, clipboard limits, late voice callbacks and interrupted or unresponsive model providers have regression tests. Inspect Android's real document picker, microphone revocation, process death and low storage on hardware.
3. **Typing and presentation.** Test two-finger capital transitions, alternate holds, deferred spacing after a completion, delayed selection acknowledgements, narrow emoji search and large type. Check Gentle and Normal on devices with different haptic implementations. API 26 fallback mapping is unit-tested. The Android 15 views in the guide come from Robolectric.

## Verification

| Check | Result |
| --- | --- |
| Offline clean check | Passed ci/check.sh offline on Linux with Temurin 21, SDK 35, Gradle 8.10.2, AGP 8.8.2 and Kotlin 2.1.10. All 106 tests and three lint checks passed. Debug app, editor probe and instrumentation signatures matched. The release APK is unsigned. |
| Fixture | 458 exact Unicode cases. Pinned SHA-256 c6247e182b7dd6bd76a2ff1f5ee6722b5a643f3f79a1286c53b8571b8588da65 |
| Extended suite | 106 tests passed, zero skips. Seeds 4096 through 12287 ran two sets of 64 randomized editor actions each and 24 connection transitions each. That totals 1,048,576 actions and 196,608 transitions. An earlier build passed seeds 0 through 4095. Synthetic tests do not reproduce every provider, OEM or input event order. |
| Rendering | 17 captures from Android 15 Robolectric views, including the toolbar, feedback, a 640 × 320 dp search panel, a tablet and 145% text at 320 dp. See verification/MBoard-visual-review.pdf. |
| Native inference | Linux JNI test passed with the verified model ZIP, both directions, punctuation retry, multiline text, cancellation and removal. See verification/native for raw evidence. |
| System IME | Android 8.1 x86_64 passed the signed debug upgrade sequence 7 → 8 → 7 → 8, including the selected IME and practice assertions at every step. The separate editor, public speech, two-way native translation and keyboard review suites passed. Assistance passed on an isolated repeat. |
| Recovery | For a local replay follow README.md. The independent build and bundle check is recorded separately in verification/standalone.log in the handoff. |

### Failures and retries

The initial lint run reported suspicious indentation in Keys.kt while the working tree was being edited. Its log is retained. No lint rule was disabled. A targeted regression run before fixes had nine failures. Eight involved editor state, field safety, note editing or private windows. One came from a new test leaving learned state behind. The test now erases its synthetic entries. A later tray test matched the row and its decorative icon. It now targets the clickable row. See verification/before, reproductions.log and selector.xml. The first full packaging pass warned that lint could not see the API guard through an injected argument. The haptic effect now checks the actual runtime SDK level directly. The extended run precedes that isolated change. The final XML reports are in tests/.

### Package and performance checks

The app requests only RECORD_AUDIO, protects the keyboard service with BIND_INPUT_METHOD and disables backup. No internet permission is declared. The package check validated the asset hashes, both ABIs, 16 KiB ELF segment alignment and ZIP alignment. The debug app and editor probe used on the guest match the clean APKs byte for byte. All four entries of the instrumentation APK matched the clean build but the incremental ZIP stored them in another order. See verification/guest/compare.log. The clean host run built the dictionary in 79 ms and measured p50 49 μs and p95 1,437 μs for 600 warm lookups, excluding IPC, display and the typing debounce.

### Emulator history

The disposable x86_64 Android 8.1 guest used software emulation. During initial setup the package service restarted and an install lost its connection. A second install succeeded. Two practice runs timed out behind Android's own System UI and system process dialogs. After those cleared, the original RC1 test passed. The first upgrade used an incremental APK whose 64 entries matched the corresponding first clean build despite different ZIP ordering. Its instrumentation looked for “Space” while Android 8.1 announced “Space, English”. A retry inherited the English layout and missed the first Burmese key. The corrected harness checks the spoken label on Android 8–10. The final tests start again from RC1 with a fresh test profile. See verification/guest for attempts and APK hashes.

### What the emulator exercised

- The launcher verified Myanmar vowel-first input, composition deletion, language switching, selected text replacement and editing before existing text. The probe in a separate UID checked a completion, its exact undo, Done, decimal input, email, password masking and no-personalization behavior.
- The packaged speech runtime matched the expected Burmese transcript from the hash-verified public PCM file. No microphone was opened. The emulator imported the verified archive into a test fixture and translated “Thank you.” and “ကျေးဇူးတင်ပါတယ်။” in both directions. In the keyboard review, Add below kept the original, two newlines and the Burmese result. Replace left just the translation. Each Undo restored the exact English text.
- The first assistance run completed the calculator and undo checks but could not find Search emoji within its timeout during a concurrent build. After installing the clean test APK, all three installed debug APK hashes matched. A fresh run without Gradle running passed the equation, undo, search for heart, isolation of the query from the editor, ❤️ insertion and recent storage. The exact cause of the first timeout remains unproven.
- The model suites used private test fixtures. They do not exercise the system Files picker. Timings on this guest without KVM are unsuitable for phone latency estimates.

### Offline models

- Speech used the publisher's 3.132-second recording. The original ONNX and packaged ORT graph agreed on the 79-frame transcript. Median host inference times excluding load were 306.8 and 543.9 ms respectively under concurrent load. This single equivalence check does not establish recognition accuracy.
- The separately imported Freococo English–Myanmar 210M Pro ZIP is 424,036,122 bytes, SHA-256 9b504f46fc1b0661011b07fa09179a60c609f0940944e1a57a40d15393ff166d. Installation and re-verification took 5.51 seconds in the JNI test. The native decoder maps the original BF16 weights and uses SentencePiece. This avoids a second conversion. Other quantizations and GPU backends were not benchmarked.
- The Linux harness took 442–1,638 ms per prompt under load and peaked at 430,372 KiB RSS including mapped weights. All 14 raw outputs matched an ARM64 NDK benchmark running under qemu-aarch64. Projection parity, limits, repetition and cancellation passed. **Four English prompts echoed verbatim** before the app's disclosed punctuation retry. All four then produced Burmese in the JNI test. Check actual meaning, names and numbers with a bilingual reviewer. Emulated ARM instructions do not validate a phone's loader, RAM budget or latency.

### Boundaries

The build reports a deprecated IME binding method in the test harness and packages supplied native libraries without another strip pass. No hardware microphone or vibration, modern system image, physical ARM64, 16 KiB device, sustained thermal load or real third-party app was certified. Start with DEVICE_CHECKLIST.md. Use only disposable data for debug downgrade tests. RC1 cannot read the new learning format and could reset learning on a subsequent write. The unsigned release is for inspection. Keep distribution, legal review and owner-controlled signing separate.
