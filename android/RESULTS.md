# M6 verification

The native model suite passed on the unaccelerated Android 8.1 x86_64 guest. It imported the verified pack, translated “Thank you.” both ways through the packaged JNI decoder and removed the fixture. The host C++ benchmark and ASan/UBSan run passed projection checks, limits, cancellation, repeat and two-way script coverage. Original raw output echoed four of 14 prompts. The Kotlin/JNI integration check installed and verified the 424 MB pack in 2.76 s and got Burmese for all four with a disclosed punctuation retry. Raw host range 120–411 ms per prompt in one run, peak 430,264 KiB RSS including mapped weights. These numbers are not device performance estimates or a linguistic quality score.

The five EditText review tests passed separately and exercise stale cursor, selection, field generation, same-length external edits, one-shot undo, URI refusal, clipboard isolation, cancellation and dictation. Automated Android 15 checks use Robolectric. Run hardware checks before shipping.

# M5 verification

43 of 43 host tests passed, including native Android 15 rendering, SQLite note edit/delete, CTC, pause, audio limit and sample conversion. Both debug APKs built. Android lint found zero errors and 13 warnings (mostly localizable text). API 27 system IME passed twice at M4. The emulator has software CPU emulation only.

The 3.132 s published recording decoded to the exact same 79-frame transcript with the original 78,115,082-byte model and the converted 17,073,528-byte model on Linux x86_64, ORT 1.24.2. Five runs, p50 41.0 / 29.7 ms excluding load. The Android x86_64 APK also matched this transcript via instrumentation with an exact PCM hash. Fixed the guest file transfer using non-TTY adb after an initial hash failure. No microphone recording or accuracy claims beyond this fixture.

# M4 verification

38 host tests passed. Both debug APKs built and lintDebug finished with 0 errors and 3 warnings. Checked native raster previews at 360 dp and a narrower 320 dp board. Switched to measured Myanmar ink bounds and recolored the toolbar on palette changes. Android 8.1 x86_64 under unaccelerated emulation accepted both APKs and selected MBoard. Android 15 booted under software emulation but system processes and instrumentation exceeded Android timeouts. These runs are separate from the simulated Android 15 EditText and keyboard tests.

# M3 verification

33 tests passed. Robolectric drove an Android EditText and IME for bilingual selection edits, password restart, replacements and Undo. Host cold indexing 73 ms and 600 lookups p50/p95 53/269 µs in one integrated run. Android lint found only the AGP update notice. Debug and instrumentation builds passed. An AOSP software guest installed both M2 APKs and selected the IME. First instrumentation launch timed out during process startup.

# M2 verification

21 host tests passed including 458 exact fixture rows. Both debug APKs built. Native Android interaction still pending on the Cloud AOSP guest. M1 results below are historical.

# Milestone 1 verification

Hosted Linux x86_64, Android API 35. Gradle wrapper 8.10.2 and AGP 8.8.2.

| Check | Outcome |
| --- | --- |
| testDebugUnitTest | 9 passed, 0 skipped. Includes 458/458 exact Unicode fixture comparisons with surrounding text, failed-write handling, mixed input, repeated deletion, changed fields, selections and privacy |
| Plain JVM | 8 engine/session tests passed using Kotlin compiler 1.9.24 and JUnit 4.13.2 without Android classes. The separate Android policy test ran under Gradle |
| Fixture integrity | cmp against Tests/Fixtures/GboardBurmese.tsv passed. No intentional differences |
| assembleDebug and assembleDebugAndroidTest | Passed. Both APKs verified with apksigner v2 and the same debug certificate |
| aapt | org.eimg.mboard, launcher Practice, provides IME, min API 26, target 35, no requested permissions |
| lintDebug | 0 errors. Online run warned that a newer Android Gradle plugin exists. Pinned tested 8.8.2 |
| Smoke harness | Shell syntax and template YAML parsed. Instrumentation compiled. No device execution |

Debug APK SHA-256 from the Cloud build

```
4d0ebb67e171e479e17eb8cc41b6bde32e45344df7579f059ba27963c1f4b542
```

## Open validation

No /dev/kvm or configured emulator. Installation, IME selection, real InputConnection behavior, cross-app editing, action dispatch, held keys, Burmese glyph fit and orientation changes remain unverified. JVM tests use a simulated editor. Device checks and the proposed hosted workflow have not run. See README.md for the smoke procedure. This debug build is for evaluation.

## Portable build check

Unzipped the source outside the repository, then ran `./gradlew --offline testDebugUnitTest assembleDebug assembleDebugAndroidTest lintDebug` with the prepared SDK and Gradle cache. All 74 tasks executed successfully. Offline lint found no issues. The extracted APK files matched the handoff build byte-for-byte. The overall APK hashes differed, so use the checksum above only for the supplied download.
