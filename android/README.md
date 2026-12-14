# MBoard for Android • မြန်မာ / English

Version 1.0.0-rc2 (8) is a native system keyboard with a launcher, practice field, MSpeech Lite and an offline translator. It supports Android 8.0+ on **arm64-v8a** and **x86_64**. Typing, suggestions, emoji and Burmese recognition are in the APK. Translation uses a separate 424 MB model. No account is required. Internet access supports model downloads and Google ML Kit, which sends usage and diagnostic metrics. Text is translated on the device.

## First five minutes

1. Use **MBoard-debug.apk** on a test profile. Open MBoard, tap **Enable MBoard**, return from Android settings and tap **Choose keyboard**. Keep another keyboard available. Android issues its standard keyboard warning.
2. Tap the practice field. Try ေ then က for ကေ, tap the globe or swipe Space to switch languages. Hold the globe to open Android’s keyboard picker. Hold a key to preview the first alternate. Keep holding, then slide across or up in the popup and lift. Hold `၊` or `,` and lift for emoji. Hold Space and drag for cursor movement.
3. Try `helo`, `how are `, `မနက်ဖြန် ` and `၃×4=`. Tap a suggestion to insert it and keep typing. Tap the MBoard logo for **Keyboard tools**, including text editing, suggestion and replacement switches, themes and preferences. In **Text editing**, tap Select and use the arrows to highlight text. Double arrows move by word. Tap Deselect to keep the cursor at the active end. Word boundaries and Undo/Redo depend on the app. The idle toolbar also has Themes, Translate and the microphone. Use Android navigation to hide the keyboard. English capitals follow editor flags. Personal learning and automatic replacement start off.
4. Open **MSpeech** and tap the microphone to request access. You can do this before keyboard setup. Speak in Burmese and pause. MSpeech saves the text on this device automatically. Tap the waveform to finish early. If saving fails, copy or retry the note. Keyboard dictation is on by default. If needed, grant microphone permission below the practice field on **MBoard**. Tap the microphone above the keys to dictate. Watch the draft where suggestions normally appear. Pause or tap the waveform to insert automatically. Hold the waveform to cancel. Tap Undo to remove the phrase. If you type or move the cursor, place it where you want the phrase and tap **စာထည့်ရန်** within two minutes. Hold **စာထည့်ရန်** to preview or discard the phrase. Hiding and reopening the keyboard can recover a finished phrase in the same editor session. Switching fields or restarting input clears it. Keyboard dictation stays out of note history.
5. Open **Translation → Download Model (424 MB)** or translate an MSpeech note to start setup. Pause and resume if needed. The app verifies the model before installing it. For another language, tap the language above the result or choose **Additional languages** in Translation. Confirm the pack download from Google. Once installed, translation runs offline via English. In the keyboard, tap **Translate** to review your draft before replacing it or adding a translation below. Hold Translate or choose **Read in Burmese** in the MBoard menu to read and copy a translation of clipboard text without changing the draft.

In **Keyboard tools**, turn off **English keyboard** for a wider Burmese spacebar in ordinary text. Use **Select keyboard** there while the globe is hidden. **Clear learned words** asks for confirmation and keeps shortcuts and emoji. In the emoji grid, hold Delete to erase from the editor. During search, Delete edits the query only.

In **Translation**, turn off **Show translation in keyboard** to hide both keyboard translation actions. MSpeech and the keyboard remember their outgoing languages separately. Tap **Translate** on a saved note to review the result inline. Tap again to collapse it. The full reader also offers translation. **Save translation with note** keeps a separate result for each language. To save new results automatically, enable **Automatically save note translations** in Translation. Uncertain results and replacements still need manual saving. Choose a language marked **Saved** to read it offline after removing a model. Editing the source clears all its saved translations.

If the editor limits draft access, MBoard offers **Add below** only when it can verify all the text. Otherwise use **Read in Burmese** on text you copy yourself.

English spelling suggestions stay on-device and require a tap. The full repository includes `python3 android/tools/english_spelling.py` to regenerate the correction list from the pinned CC0 snapshot.

Open **Themes** to select Auto, Light or Dark for the app. On Android 12 and newer, choose System colors or MBoard Blue. Earlier versions use MBoard Blue. The System keyboard follows your phone’s light or dark mode. Select **Natural Light** or **Natural Dark** directly below System for a neutral keyboard that stays light or dark regardless of your wallpaper or device settings. Both are also available from the keyboard’s Themes button. Other tiles offer fixed colors or a local photo. The preview updates as you select.

**Evaluation only.** The exported release APK is unsigned. The instrumentation and editor-test APKs are test fixtures. Only the debug app is needed to try MBoard. See [device checks](DEVICE_CHECKLIST.md) before distributing a build.

## Build

Opening MSpeech history upgrades the local note database from schema 1 to 2 and preserves the existing result. Older builds cannot open the upgraded database. Use a disposable profile for downgrade tests.

Work from this directory in the repository or the top level of the standalone ZIP. Gradle reads the light and dark MBoard marks from `Shared/Brand.xcassets/MBoardMark.imageset` in the repository or `brand/` in a standalone export. Use an authorized SDK with Platform 35, Build Tools 35.0.0 and Platform Tools, JDK 21, Bash and Python 3.11+. Set `JAVA_HOME` and `ANDROID_HOME` and add `$ANDROID_HOME/platform-tools` to PATH. Gradle 8.10.2, AGP 8.8.2 and Kotlin 2.1.10 and Compose Material 3 1.4.0 are pinned. The project disables automatic SDK installation. The first build resolves the wrapper, Maven dependencies and Robolectric Android runtime. Add `--offline` to reuse a populated cache.

```sh
# Run from android/ or the extracted source root.
./gradlew :app:assembleDebug
bash ci/check.sh
```

For the extended randomized replay, run the following before the final clean check. Failure messages identify the seed. Use that seed as the start and a count of one to isolate the run.

```sh
./gradlew --offline :app:testDebugUnitTest --tests '*StressTest' -PstressStart=4096 -PstressSeeds=8192
```

The full check cleans generated outputs, runs JVM and Robolectric tests, builds the debug, instrumentation, editor probe and unsigned release APKs, runs lint and inspects manifests, assets, signers, native ABIs and 16 KiB alignment. Use `bash ci/check.sh --offline` for an offline replay. Native rebuilds and external model files are unnecessary for this step.

| Output | Path |
| --- | --- |
| Installable review build | app/build/outputs/apk/debug/app-debug.apk |
| Smoke instrumentation | app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk |
| External editor, enabled by `-PwithProbe` | probe/build/outputs/apk/debug/probe-debug.apk |
| Unsigned release | app/build/outputs/apk/release/app-release-unsigned.apk |
| Host tests, lint and rendered previews | app/build/reports/ |

A new environment generates its own debug certificate. Keep app and tests from the same build. No signing key is included in the export. For a quick check in a fresh emulator, install just the app with `adb install -r app/build/outputs/apk/debug/app-debug.apk`.

## Reproduce IME interactions

The scripts require an **unlocked, disposable emulator** with a named serial. They install APKs. Keyboard suites clear MBoard data, enable the software keyboard and select MBoard. Use synthetic data only. Do not target a physical device. The editor probe is a separate package and UID. The scripts check the emulator property in addition to the serial.

```sh
export ANDROID_SERIAL=emulator-5554   # replace with the disposable guest's serial
bash ci/smoke.sh
bash ci/editors.sh
bash ci/smoke.sh assist
bash ci/smoke.sh editing
bash ci/upgrade.sh /absolute/path/to/rc1-0d36f84
```

Look for `smoke=PASS` and instrumentation code `-1` for each suite. The first covers real IME keys, Myanmar ordering, Delete, language changes, selection and editing in the middle. The second launches the editor after the instrumented IME restarts, then checks that accepting a completion leaves Undo hidden, then tests Done, numbers, email, password and private fields. The third checks that a calculator suggestion leaves Undo hidden, Delete removes one digit, emoji search stays isolated from the host and the grid Delete key removes the inserted emoji. The fourth checks multi-line navigation, selection, clipboard commands and undo/redo in the practice editor. The optional upgrade script requires the RC1 debug pair and a matching signer. It checks versions 7 → 8 → 7 → 8 on the guest. CI remains inactive in `ci/android-ime.yml.template`.

## Verify speech

The smoke test checks the public MP3 before decoding and accepts the pinned PCM output from the original Linux run or FFmpeg 9.0 on arm64 macOS. Both use the same pause and transcript assertions.

The Python tools identify pinned public inputs in their opening comments and check SHA-256. For conversion and timing on Linux use Python 3.12 with onnxruntime 1.24.2, onnx 1.23.2, onnx-ir 1.2.0, numpy 2.5.5 and ffmpeg. A normal APK build uses the committed ORT graph. The evaluation compares the original with that graph. The last command runs the bundled Android decoder on the same public audio without enabling the microphone.

```sh
python tools/prepare_speech.py /path/to/freococo.onnx /tmp/test.ort
python tools/evaluate_speech.py /path/to/freococo.onnx /path/to/example.mp3
bash ci/speech.sh /path/to/example.mp3
```

## Verify translation

On a disposable emulator, use the app to download English ↔ Burmese and Thai. Enable airplane mode and disable Wi-Fi. Run the following after installing the matching instrumentation APK. This checks the installed downloads, the English intermediate step and Thai source detection using synthetic text. It leaves the downloads in place.

```sh
adb shell am instrument -w -e suite downloaded org.eimg.mboard.test/org.eimg.mboard.Smoke
```

For automated tests only, prepare a local fixture from [the pinned Freococo release](https://huggingface.co/freococo/MyanmarTranslator-210M-Pro/tree/a54829110fb5e663fadd427c13270fde8636060c). The packaging tool accepts `--download` for an explicit fetch of missing files. It otherwise works offline and requires a fresh output path. The optional emulator suites need about 1.1 GB of free guest storage and may be slow on software emulation.

```sh
python3 tools/make_model_pack.py /path/to/originals /tmp/MBoard-English-Myanmar.zip
bash ci/translation.sh /tmp/MBoard-English-Myanmar.zip
bash ci/translation.sh /tmp/MBoard-English-Myanmar.zip review
```

The first guest test imports the verified package, translates both ways and deletes its fixture. The second starts from a fresh profile and runs the keyboard review, Add below, Replace and both undos. These suites inject a verified test archive into private test storage. Only the test APK contains the fixture reader. The app always uses the in-app download workflow.

### Rebuild the native decoder on Linux

Use JDK 21, CMake 3.31.6, Ninja and `ANDROID_NDK_HOME` pointing to r28c (28.2.13676358). Download [SentencePiece 0.2.1 source](https://codeload.github.com/google/sentencepiece/tar.gz/refs/tags/v0.2.1) as /tmp/spm.tar.gz. The build verifies its SHA-256. Android mode replaces both JNI libraries in this source tree, so use a separate copy for comparison. Choose an empty build directory outside the tree.

```sh
python3 tools/tensor_layout.py /path/to/originals/model.safetensors | cmp native/layout.inc -
bash tools/build_translator.sh /tmp/spm.tar.gz /tmp/mb-native android
bash tools/build_translator.sh /tmp/spm.tar.gz /tmp/mb-native host
/tmp/mb-native/host/bridge/benchmark /path/to/originals
./gradlew :app:testDebugUnitTest --tests '*HostDecoderTest' \
  -PmodelPack=/tmp/MBoard-English-Myanmar.zip -PnativeTestDir=/tmp/mb-native/host/bridge
```

The optional full-model test is enabled only when both absolute paths are supplied. Rerun the complete check before exporting.

For ARM64 arithmetic and output checks on Linux, use qemu-aarch64 (tested with QEMU user mode 10.0.13) after the two native builds. The following runs the real model with a static Android ARM64 benchmark, redirects test-only protobuf diagnostics to stderr, then compares all 14 raw outputs with the Linux build. Neither the Android UI nor the Java bridge runs in that process. Ignore the software emulator timings.

```sh
bash tools/check_arm64.sh /tmp/mb-native /path/to/originals /tmp/mb-native/host/bridge/benchmark
```

## Recovery and provenance

- To recreate the phone-sized visual guide after the full check, optionally run `python3 ci/review_pdf.py app/build/reports/previews /tmp/MBoard-visual-review.pdf` with ReportLab (tested with 4.4.9). Choose a new PDF path. The 17 images come from Android 15 Robolectric renders. Use the device checklist for interaction testing.
- Verify a download directory with `sha256sum -c SHA256SUMS`. Extract `android-source.zip` into an empty directory. Build there with `bash ci/check.sh`. On the same debug key, compare payloads with `python3 ci/compare_export.py /absolute/path/to/export`. A different key can change signature entries.
- For full local history use `git clone -b codex/android-rc2 /path/to/mboard.bundle /new/path/mboard`. The branch bundle contains repository history. The standalone source ZIP contains only the Android project. The original M1 files and every subsequent export use separate paths.
- After verifying a clean branch checkout, run `EVIDENCE_DIR=/path/to/reports bash ci/export.sh rc3 /existing/output/folder`. Choose a new label. The script refuses to overwrite a prior revision. Keep the large model separate. MBoard-review-kit.zip collects the two test APKs, documentation, lint, previews and verification reports for review. The installable app is separate.
- Run `bash ci/recheck_export.sh /absolute/path/to/export /tmp/fresh-mboard-check --offline` from a trusted source tree with a populated cache and the same debug key. The second path must be new. The check reads the local bundle, verifies Git objects and the exact Android file contents and executable bits, then builds in a fresh directory and compares all four APKs. Leave off `--offline` to allow initial dependency resolution. A different machine or signing key can produce different bytes.
- Layout and composition derive from MBoard at ddc30a8. The regression TSV is an exact copy of Tests/Fixtures/GboardBurmese.tsv. Gboard is a Google trademark. No Google keyboard artwork or proprietary keyboard dictionary ships in the APK. MBoard is MIT licensed. See LICENSE, gradle/LICENSE, gradle/NOTICE and app/src/main/assets/licenses. The launcher exposes the runtime notices in **Help & Info**.
- Read [specification](ANDROID_SPEC.md), [plan](IMPLEMENTATION_PLAN.md), [progress](PROGRESS.md), [test results](RESULTS.md) and [device checklist](DEVICE_CHECKLIST.md) together.
