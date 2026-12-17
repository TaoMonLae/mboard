# MBoard 0.5.1 for Android · Direct APK preparation

The next direct download is 0.5.1 (15) for `org.eimg.mboard`. Skip the internal 0.5.0 (14) candidate. Keep [0.4.3 (13)](https://github.com/eimg/mboard/releases/tag/v0.4.3) as the upgrade baseline and the current public download until release.

## Checks before publication

1. Run the [packaging checks](../README.md#build) and validate the release AAB with bundletool. Keep the debug APK, unsigned APK and upload bundle private.
2. When authorized for Play signing, use the registered upload key for the bundle and obtain the Play-signed universal APK for direct installation. Check the version code is still unused before uploading. If another upload used it, increment the code and repeat the checks.
3. Verify the APK with `apksigner verify --print-certs`. The SHA-256 certificate digest must match the public 0.4.3 APK, `6e7c40ad42a3cdcf5c221cd7818903cf7275e3dcbbea46da9c96b3a00d4de0ff`. Check the manifest for installer restrictions, confirm ARM64 and x86_64 coverage, and check 16 KB alignment.
4. On a disposable device, test a clean offline install and an in-place upgrade from the public 0.4.3 APK. Verify keyboard selection, settings, microphone permission, old notes and translations. Record a new note, check playback and delete only its audio.
5. After release approval, publish the verified `MBoard.apk` and its `SHA256SUMS` under `v0.5.1`. Keep the existing direct download link stable. Do not publish a 0.5.0 APK or tag.

## Draft release notes

MBoard 0.5.1 brings continuous recording, original audio playback and a taller note editor to MSpeech Lite. Tap ∞ to keep recording while your screen is locked. Stop saves the note in history. Tap a paragraph to replay it. Original recordings stay on your device by default. Use Original Recordings to change retention, turn it off or delete audio separately.

Listen to Burmese and English offline, float or resize your keyboard, save replies and use Quick Paste. Optional clipboard history is off by default.

**Updating from 0.4.3 or earlier** — Install MBoard.apk over your existing copy to keep notes and preferences. If Android reports a signing conflict, keep your installed copy and contact support. Android 8 or later is required on ARM64 or x86_64.
