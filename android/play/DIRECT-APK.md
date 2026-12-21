# MBoard 0.7.0 for Android · GitHub release

[Google Play](https://play.google.com/store/apps/details?id=org.eimg.mboard) is recommended for automatic updates. Without Play access, [download MBoard.apk](https://github.com/eimg/mboard/releases/download/v0.7.0/MBoard.apk) · [SHA256SUMS](https://github.com/eimg/mboard/releases/download/v0.7.0/SHA256SUMS) · [Release notes](https://github.com/eimg/mboard/releases/tag/v0.7.0)

Install over the existing official app and choose **Update**. If Android asks you to uninstall, stop and [contact support](https://eimg.github.io/mboard/android/). Uninstalling deletes local data.

## Verification for build 18

- `org.eimg.mboard` 0.7.0 (18), Android 8+, ARM64 and x86_64. Universal APK size 140,968,864 bytes. SHA-256 `fa30ea22242064c8f25b665732fba690ea23472935a6638f839075e908f75128`.
- Play signing certificate SHA-256 `6e7c40ad42a3cdcf5c221cd7818903cf7275e3dcbbea46da9c96b3a00d4de0ff`, matching 0.6.0. Verified Play source stamp, 16 KB alignment and absence of the Play installer check. The APK’s DEX files, native libraries, profiles and assets match the uploaded bundle.
- Google Play build 17 and standalone build 18 differ only in version code before signing. Build 18 is for direct distribution. Keep the next Play version code above 18.
- On an offline Android 15 ARM64 emulator, a clean install and an upgrade from the public 0.6.0 APK passed. The upgrade preserved the original install time, selected keyboard, microphone permission, pinned Saved Text, number row, clipboard preference and saved Htet Myat audio. Host tests covered MSpeech note migration. The emulator check did not include a live recording.

## Previous release · 0.6.0

[Download MBoard.apk](https://github.com/eimg/mboard/releases/download/v0.6.0/MBoard.apk) · [SHA256SUMS](https://github.com/eimg/mboard/releases/download/v0.6.0/SHA256SUMS) · [Release notes](https://github.com/eimg/mboard/releases/tag/v0.6.0)

Published December 18, 2026 from [8ff8ba8](https://github.com/eimg/mboard/commit/8ff8ba831d9de86e20c16776aed0e2fdf955658e). The standalone Play bundle library signed version 16 without a track release or submission. Installer check was restored after upload.

### Verification for build 16

- `org.eimg.mboard` 0.6.0 (16), Android 8+, ARM64 and x86_64. The universal APK is 208,139,036 bytes. GitHub and local SHA-256: `1c48e8e3b4e4d251e3bce0aceccd58851bc22ddc42b40c7cde814077924eaa6a`.
- Signing certificate SHA-256: `6e7c40ad42a3cdcf5c221cd7818903cf7275e3dcbbea46da9c96b3a00d4de0ff`, matching 0.5.1. Verified the Play source stamp, absence of installer restrictions, 16 KB alignment and identical code, assets, native libraries and baseline profiles against the upload bundle.
- All 249 host tests, lint and packaging checks passed. On an offline ARM64 emulator, a clean install and an in-place upgrade from 0.5.1 both launched and typed Burmese. The upgrade retained the first install timestamp, keyboard selection and microphone permission.

## Previous release · 0.5.1

[Download MBoard.apk](https://github.com/eimg/mboard/releases/download/v0.5.1/MBoard.apk) · [SHA256SUMS](https://github.com/eimg/mboard/releases/download/v0.5.1/SHA256SUMS) · [Release notes](https://github.com/eimg/mboard/releases/tag/v0.5.1)

The GitHub release on December 17, 2026 updates [0.4.3 (13)](https://github.com/eimg/mboard/releases/tag/v0.4.3) directly to 0.5.1 (15). Version 0.5.0 (14) stayed internal. The standalone Play bundle library signed build 15 without a track release. Installer check was restored after the upload. This APK can be installed outside Play.

### Verification for build 15

- The tag points to [3a4b429](https://github.com/eimg/mboard/commit/3a4b42976ab0b40d13b999c7661ccf99526fd776). The APK contains `org.eimg.mboard` for Android 8 or later on ARM64 and x86_64.
- APK SHA-256 is `cc35bb97f58bd600d057f47232be495d70f2adbfe61e2da2625acbc3cac7b8d0`.
- Signing certificate SHA-256 is `6e7c40ad42a3cdcf5c221cd7818903cf7275e3dcbbea46da9c96b3a00d4de0ff`, the same as 0.4.3. The Play source stamp, 16 KB alignment, code, native libraries and model assets were verified.
- A clean offline install and an in-place upgrade passed on an Android 15 ARM64 emulator. The upgrade preserved the first install timestamp, keyboard selection, number row setting and microphone permission. Burmese typing worked in both installs.
- Continuous recording started, paused, resumed and stopped with a silent audio source. Live speech, migration of existing notes and translations, physical phones and x86_64 execution were outside this emulator pass.

## Future direct downloads

Follow the [packaging checks](../README.md#build). Keep debug APKs, unsigned APKs and upload bundles private. Verify each universal APK against the signing certificate above, check the manifest for installer restrictions and test a clean offline install and an upgrade over the latest public APK. Publish only `MBoard.apk` and `SHA256SUMS` so the stable download link keeps working.
