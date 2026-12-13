# MBoard Android • မြန်မာ / English

Standalone native system keyboard and practice app for Android 8 or later. Install the debug APK on a test system, launch MBoard, tap **Enable MBoard in Settings**, enable it and return. Tap **Choose keyboard**, select MBoard and tap the practice box. Android displays its standard warning for system keyboards. Use only synthetic text while evaluating this build.

**Typing.** Hold a key and slide to choose an alternate. Swipe Space to switch languages, hold and drag to move. Open Keyboard preferences for number row, height, AA spelling, capitalization, alternate hints and feedback.

## Build from this directory

Use JDK 21, Android SDK Platform 35, Build Tools 35.0.0 and Platform Tools. Set JAVA_HOME and ANDROID_HOME and put platform-tools on PATH. Supply an SDK you are authorized to use. No automatic SDK installation. The first build fetches Gradle and Maven dependencies. Subsequent builds can use --offline with a populated cache.

```sh
./gradlew testDebugUnitTest lintDebug assembleDebug assembleDebugAndroidTest
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Only the first command is needed to build and run host checks. A fresh machine signs with a different debug key. Use a clean test profile for installation. The app has no runtime download or network permission.

## IME checks

* On a **disposable emulator only**, use a fresh booted API 35 image with an unlocked screen and one adb target. Run the build above, then `bash ci/smoke.sh`. The script checks for an emulator, installs both APKs, clears MBoard data, enables the software keyboard with a hardware keyboard, and enables and selects MBoard. Discard the image afterward. Expect smoke=PASS and instrumentation code -1. The test clicks actual IME nodes and checks the practice editor after vowel-first typing, deletion, language changes and selection replacement.
* Manual cross-app check on a test image with MBoard selected. In a second multiline editor type ေ က ျ ာ ့ and expect ကျော့. Tap abc, Space, h, i and Return. Expect a single mixed line and a newline. Switch back with ကခ. Try က ္ က for က္က and hold ုံ then tap က for င်္က. Hold Delete, release, and verify deletion stops. Move the cursor during a syllable and change fields. Verify neighboring text stays intact. Try Search once in a search field. Test only fake data in password fields and verify no composition or preview.
* The proposed workflow in ci/android-ime.yml.template is inactive. Review runner access, action versions, SDK terms and emulator configuration before enabling. It assumes an authorized SDK on the runner.

## Provenance

Burmese.kt adapts Core/BurmeseComposition.swift. Key positions and holds follow Core/KeyboardLayout.swift and references/gboard-burmese/character-keys.md in eimg/mboard at ddc30a8. The test resource is a byte-for-byte copy of Tests/Fixtures/GboardBurmese.tsv. See LICENSE for MBoard's MIT terms. Gboard is a Google trademark. No screenshots, dictionaries, speech models or artwork from Gboard are bundled.

Gradle wrapper 8.10.2 and Kotlin standard library 2.1.10 (JetBrains) use Apache 2.0. See gradle/LICENSE and gradle/NOTICE. JUnit is test-only. See ANDROID_SPEC.md, IMPLEMENTATION_PLAN.md, PROGRESS.md and RESULTS.md for scope and verification.

### Offline writing assistance

Open Keyboard preferences for suggestions, personal learning and automatic expansion. Shortcuts and learned words lets you save, delete or review records. Try typing `helo`, `how are `, `မနက်ဖြန် ` or `၃×4=`. Tap the suggested word, calculation or exact spelling. After a verified edit, tap Undo before moving the cursor. Learning and automatic expansion are opt-in. See ANDROID_SPEC.md for privacy limits. Test dependencies include Robolectric 4.15.1 and an API 35 test runtime resolved by Gradle.

## Offline speech

The bundled graph is ready for Gradle. No conversion or model network access occurs in the app. For reproducible evaluation use Python 3.12 with onnxruntime==1.24.2, onnx==1.23.2, onnx-ir==1.2.0, numpy==2.5.5 and ffmpeg. The two Python tools list the exact pinned public URLs and check SHA-256 before model or recording evaluation.

    python tools/prepare_speech.py /path/to/freococo.onnx /tmp/test.ort
    python tools/evaluate_speech.py /path/to/freococo.onnx /path/to/example.mp3
    bash ci/speech.sh /path/to/example.mp3

The last command uses a disposable emulator with the debug APKs. It verifies a deterministic PCM conversion and compares the Android transcript to the host reference. It does not request microphone access. The standalone app path is MSpeech Lite → microphone permission → Record → Stop → review → Save. To test IME dictation, also enable Keyboard microphone there.

## Optional English ↔ Burmese model

The APK and source ZIP exclude the large model. In MBoard → Translation → Translation model, choose Import model ZIP and select MBoard-English-Myanmar.zip. Alternatively open the publisher links there and import both original files separately. A browser performs those downloads. The app has no internet permission.

For local packaging with Python 3.11+ and a folder containing the pinned tokenizer.model and model.safetensors, use the first command below. Add --download to explicitly fetch missing originals from Hugging Face. Both files are verified before packaging. The second and third commands need a disposable test emulator. The review suite clears the test app and selects MBoard before running.

    python3 tools/make_model_pack.py /path/to/originals /tmp/MBoard-English-Myanmar.zip
    bash ci/translation.sh /tmp/MBoard-English-Myanmar.zip
    bash ci/translation.sh /tmp/MBoard-English-Myanmar.zip review

The JNI libraries are checked in for offline builds. To rebuild on Linux, use JDK 21, CMake 3.31.6, Ninja and ANDROID_NDK_HOME pointing to NDK r28c (28.2.13676358). Obtain https://codeload.github.com/google/sentencepiece/tar.gz/refs/tags/v0.2.1 as /tmp/spm.tar.gz. The tool verifies its SHA-256. The host benchmark uses an already verified folder of original files. Run the optional JNI test with absolute paths.

    bash tools/build_translator.sh /tmp/spm.tar.gz /tmp/mb-native android
    bash tools/build_translator.sh /tmp/spm.tar.gz /tmp/mb-native host
    /tmp/mb-native/host/bridge/benchmark /path/to/originals
    ./gradlew testDebugUnitTest --tests '*HostDecoderTest' -PmodelPack=/tmp/MBoard-English-Myanmar.zip -PnativeTestDir=/tmp/mb-native/host/bridge

tools/tensor_layout.py emits native/layout.inc from the exact pinned weights. No generated layout needs to be refreshed during a normal build.
