# M6 checkpoint

M6 connects the native model, optional verified installation, paste-on-tap, offline translator, notes and review panels for reversible draft and clipboard edits. APK and source exports remain independent of the optional 424 MB pack. Model verification steps and the extra guest suites are in README.md. The M5 repeat IME and speech suites and the native Android two-way translation suite passed. M7 will finish broader IME interaction and reliability, signing, packaging, upgrade, performance and standalone release gates. Previous entries are history.

# M5 checkpoint

Keyboard microphone off by default. Voice notes work separately. See ANDROID_SPEC.md for lifecycle and README.md for the public recording test. Next implement translation (M6) and run candidate gates (M7). Use /tmp/mb/env and /tmp/mb/rc/em27 in the current hosted environment. Older entries below are history.

# M4 checkpoint

M4 includes native setup, adaptive IME, emoji, privacy and themes. The Android 8.1 software emulator installed MBoard and selected the keyboard. A System UI startup timeout interfered with initial instrumentation. No passing guest test claimed yet. The API 35 Robolectric native captures are in the handoff. Next up is M5 offline speech, then M6 translation and M7 release review. Read the current Android spec and plan. Older entries below record previous checkpoints.

# M3 checkpoint

Writing assistance integrated, local controls in Keyboard preferences. Both builds and 33 host tests passed. M4 covers visual polish, themes and emoji. API 35 guest has booted, Android interaction checks in progress. Earlier sections are history.

# Current checkpoint

M2 integrates the JVM engine, guarded edits, adaptive layers, literal field restrictions, gesture keys, toolbar and preferences. Continue with M3 writing assistance and exercise the emulator when ready. The M1 section below is historical.

# Cloud handoff

Base eimg/mboard main ddc30a83aac3098fffb6af52f8cb531faedeb8e8. Work confined to android on codex/android-native. See IMPLEMENTATION_PLAN.md and ANDROID_SPEC.md.

Milestone 1 implemented. Android API 35, Build Tools 35.0.0, Platform Tools 37.0.4, Temurin 21.0.7+6, Gradle 8.10.2. JDK and Gradle archives verified with published SHA-256, Google packages against repository2-1.xml SHA-1. No licenses accepted. Cloud tools and caches live outside the project under /tmp/mb. While available, run `source /tmp/mb/env` in Bash then follow README.md. Recreate prerequisites on a fresh machine.

The first fixture run found two missed ဪ contractions. Fixed the closed-spelling branch and kept all expectations unchanged. Offline rebuild, APK and lint details are in RESULTS.md. Next validation requires a disposable Android environment. No KVM in this container. Do not activate CI without approval.

Local implementation checkpoint b1568a1. Export verified outside the clone. The handoff in /workspace/handoff contains the standalone source zip, matching debug and instrumentation APKs and checksums. No device tests or remote changes. Resume with the disposable emulator procedure in README.md.

## Release candidate work

Full milestones 2–7 authorized after 522ba2f. The original exports remain in /workspace/handoff and passed their SHA-256 checks. Pinned ONNX, translation weights and tokenizer passed upstream checks, example.mp3 matched the upstream Git blob. Isolated temporary tools and assets live in /tmp/mb/rc. Read IMPLEMENTATION_PLAN.md for acceptance gates.

### M2 logic checkpoint

Separated engine/ (pure Kotlin) and editor/ (InputConnection). Added ownership, guarded transactions, mixed casing, spacing, optional AA, numeric and symbol layouts, holds and compact sizing. JVM suite green including all 458 original records. UI integration follows. API 35 x86_64 AOSP guest is starting in TCG mode, no KVM. Cloud-only adb commands must source /tmp/mb/rc/emenv and use emulator-5560.

### M3 dictionary checkpoint

Pure Kotlin lexicon, calculator, replacement matching and bounded learning tested. Added Robolectric API 35 and verified actual EditText connection semantics on the host. 30 tests passed. Host initialization 45 ms, 600 lookup p50/p95 40/221 µs in one run. Guest booted (13 minutes under software CPU emulation after an early system timeout). Writing-assistance UI and integration follow.

### M4 and M5 verification update

Twice passed the full IME smoke flow in the disposable API 27 x86_64 emulator, including a repeat at 530f467. On this Cloud instance use source /tmp/mb/rc/em27 for its isolated adb server. The M5 Freococo graph shrank from 78,115,082 to 17,073,528 bytes. Public sample matched upstream on the Linux host. Three more speech logic tests passed. Android runtime verification and recorder UI follow.

### M6 native checkpoint

Both M5 speech and mixed IME instrumentation passed on API 27 at d0ce6a0. The verified, unmodified translation model is in /workspace/handoff/models-a548291, separate from every source export. The Linux C++ harness, ASan/UBSan run, Kotlin/JNI host pack import and two-way translation passed. Seven more JVM tests cover segmentation and package rejection/recovery. The raw decoder echoed four short prompts. Kotlin retries those with normalized punctuation and marks the review. App, note and IME screens follow.

### Candidate hardening

The API 27 review suite passed Add below, Replace and both undo operations through the actual selected IME and packaged translation model. Gesture, microphone-denial, privacy, connection-error and native preview tests passed. Kept digit columns aligned and added visible dotted-circle guides for combining marks. Added separate recent emoji erasure and retention controls, AndroidX ExifInterface and field exclusions. The in-place test passed M1, upgrade to the version 7 test build and a debug downgrade to M1. Next gate is a second editor package and final clean build.
