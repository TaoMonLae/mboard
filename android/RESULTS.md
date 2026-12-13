# MBoard Android verification

Candidate application **b0f5462** on hosted x86-64 Linux. All device interactions below use disposable Cloud emulators with synthetic text. The only speech input is the public publisher sample. No physical device, microphone capture, Apple environment or external CI was used.

## Candidate checks

| Gate | Observed result |
| --- | --- |
| Offline clean Gradle build | Passed ci/check.sh with Gradle 8.10.2, AGP 8.8.2, Kotlin 2.1.10, Temurin 21.0.7+6, Android SDK 35 and Build Tools 35.0.0 |
| Standard suite | 77 passed, 0 failed and 0 skipped. The optional native model test is separate. JUnit XML is in tests/ |
| M1 Unicode fixture | 458/458 exact comparisons. Byte-identical to Tests/Fixtures/GboardBurmese.tsv, SHA-256 c6247e182b7dd6bd76a2ff1f5ee6722b5a643f3f79a1286c53b8571b8588da65 |
| Lint | No issues in app debug, app release or the separate test editor |
| Packages | Debug app, smoke instrumentation, editor probe and unsigned release built. All three debug APKs verified with the same certificate. No signing material in the export |
| Privacy | App requests only RECORD_AUDIO, declares the microphone optional, disables backup and protects the exported IME with BIND_INPUT_METHOD. The two test APKs request no permissions. No internet permission |
| Native alignment | All six ELF files in each product APK passed the 16 KiB PT_LOAD check and zipalign. ARM64 and x86_64 JNI rebuilds matched byte for byte. Physical 16 KiB devices remain untested |
| Host lookup | Cold lexicon construction 143 ms. In 600 warm lookups, p50 54 µs and p95 2,121 µs for this run. No IPC, UI or 60 ms debounce included |

The build reports a deprecated test-only IME binding method. Gradle packages the prebuilt native libraries as supplied when its own strip step has no configured NDK. The first-party JNI rebuild explicitly uses the r28c strip tool. Store review and an independent privacy audit remain open.

## Simulated Android 15 and JVM coverage

Robolectric 4.15.1 exercised an Android EditText, keyboard service and real view code. Native graphics produced 14 PNGs in previews/ for phone, compact, landscape, tablet and night layouts. Tests cover composition ownership, restart, selected ranges, blocked connections, disputed edits, gesture cancellation, key geometry, named alternate actions, palette contrast, rotated photo import and metadata stripping, local emoji search and recent erasure. Other tests exercise opt-in learning and actual file erasure, shortcuts and one-shot undo, all 28 Burmese contexts, microphone denial, recording limits, note edit/discard/save and erasure, clipboard isolation, stale review rejection, model import failures and interrupted swaps. These are distinct from on-guest checks.

A custom InputConnection intentionally selected the first character instead of the requested range. Three new tests reproduced an unsafe fallback in the original M7 build. A failed shortcut or double Space could replace the first character with a space. An unverified undo could fall through to a host Delete. The candidate now consumes the disputed key, cancels failed Delete repetition and clears the undo receipt. All three checks plus an additional double-tap alternate and pronoun regression passed. See verification/candidate/selection-regression.log.

## Android 8.1 x86_64 system IME

The software-emulated AOSP API 27 guest passed the following suites across development checkpoints. No /dev/kvm was available. System UI needed extra time during boot. The measurements below are functional checks, with no assertion about device speed.

- Practice smoke passed repeatedly with the actual selected IME, vowel-first order, Delete, language changes, selected text and insertion before existing text.
- The M7 external editor suite passed in a separate package and UID. It checked Burmese and English, helo → hello → Undo, Done delivery, signed decimal entry and Delete, email, masked password and literal input in a no-personalized-learning field. Launching the editor after instrumentation fixed an initial lost IME binding. A slow accessibility click is sent once and the next assertion checks the resulting state.
- The M7 assistance suite passed 3+4= → completed equation → Undo, private search for heart, insertion of ❤️ and recent storage.
- Debug versions 1 → 7 → 1 → 7 passed with the same test certificate and selected IME at the early M7 checkpoint. In a repeat on bd39b03, version 1 and the upgrade to 7 passed. The original M1 test could not find the ေ key on rollback or on the immediate retry. The APKs did install, the default IME was retained, and the version 7 restore passed. See verification/m7/upgrade27.log and restore27.log. The cause of that intermittent M1 failure was not established. Downgrades here use a debugging-only flag.
- The packaged speech runtime matched the reference transcript. The Android native translator verified and loaded the pack, translated “Thank you.” both ways and removed the fixture. The selected IME translated a complete draft, added below and undid, then replaced and undid. Both original and translated text were asserted. The test uses the real model with a private fixture file.

Android 12 software emulation hit the system watchdog twice during startup, with System UI and Bluetooth service timeouts. Android 15 software emulation timed out during process startup and repeatedly restarted Android system services, including on a single-vCPU retry. Neither guest completed the MBoard suite. The app was tested on the Android 15 framework through Robolectric. Use an accelerated modern emulator and actual ARM64 hardware for the remaining checks.

## Offline inference

**Speech.** The pinned 3.132-second example.mp3 was converted to 16 kHz mono PCM and hash-checked. ONNX Runtime 1.24.2 on Linux produced the same 79-frame transcript with the 78,115,082-byte publisher model and the 17,073,528-byte bundled ORT graph. Five-run medians excluding load were 41.0 and 29.7 ms in one run. A second loaded-host run measured 62.3 and 64.6 ms and again matched. Android CPU inference also matched the transcript using that exact PCM fixture. One sample cannot establish recognition accuracy or microphone quality.

**Translation.** The model and tokenizer are the unchanged Freococo 210M Pro files pinned at a54829110fb5e663fadd427c13270fde8636060c. Local packaging reproduced both the layout and ZIP byte for byte. The ZIP digest is 9b504f46fc1b0661011b07fa09179a60c609f0940944e1a57a40d15393ff166d.

Keeping the source BF16 layout lets the native decoder reuse mapped weights and a static SentencePiece processor on both ABIs. This avoids a second converted model or a dependency on platform translation services. ONNX Runtime is used for the available speech graph. A translated ONNX, NNAPI, GPU or smaller quantized translation model was not benchmarked.

The Linux C++ harness and sanitizer run passed numerical checks, limits, cancellation, repeat and both languages. In one 14-prompt run including one repeated input, raw decoding ranged from 120 to 411 ms with peak RSS 430,264 KiB including mapped weights. A fresh build reproduced the same outputs. A separate Kotlin/JNI host test imported and reverified the pack in 2.76 s, exercised multiline text, both languages and cleanup. Four raw short English prompts echoed the source. With the disclosed punctuation retry, all four produced Burmese. This checks the output script. It cannot establish translation quality. Always review names, figures and meaning.

The Android NDK ARM64 static benchmark ran under qemu-aarch64 10.0.13 on Linux. The NEON projection checks, cancellation, limits, repeat and both directions passed. All 14 raw outputs, including the four echoes, matched the Linux x86-64 reference in two comparisons. The second used tools/check_arm64.sh. This exercises the decoder and tokenizer on emulated ARM instructions. It does not measure phone performance or verify the Android ARM64 loader.

## Evidence and remaining gates

An offline rebuild of the M7 source ZIP passed the then-current 73 tests. All four APKs matched that export byte for byte. The recovery check verified the bundle with Git and compared all 152 Android files, including executable bits. A first comparison using a second git archive had applied the checkout CRLF rule to gradlew.bat. The check now compares directly to Git blob IDs to remove this difference.

The export includes verification/native for host benchmarks, sanitizer and JNI output, verification/checkpoints for earlier guest logs, verification/m7 for the first M7 build and repeats, and verification/candidate for candidate runs. Check revision.txt and SHA256SUMS in that export. No live microphone, production signing or release distribution was tested. See DEVICE_CHECKLIST.md before a wider trial.
