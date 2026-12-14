# MBoard

Read [the product specification](PROJECT_SPEC.md) before changing keyboard behavior. Keep it aligned with implementation decisions and limitations. Use [the contributing guide](CONTRIBUTING.md) for tests.

On the maintainer’s Mac, follow `~/AGENTS.md` for developer network access and restoration. Preserve optional PATH settings. The iOS project uses Swift and UIKit. The native Android project uses Kotlin and Gradle. Neither requires Fairway services. See [the Android specification](android/ANDROID_SPEC.md) and [test guide](android/README.md#build) for Android changes.

Use a simulator or disposable Android emulator for routine validation. Install on a physical device when the maintainer requests it.

On iOS, WebKit microphone capture is a required part of direct keyboard dictation. Preserve and test this path when changing dictation; keep the offline embedded model and in-keyboard experience working. MSpeech is an additional supported workflow.

Finish commit-and-push work on `main` with a clean working tree and verify that `origin/main` matches.
