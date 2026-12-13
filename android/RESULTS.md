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
