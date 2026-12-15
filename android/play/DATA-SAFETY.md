# Android Data safety worksheet

These answers were submitted to Google Play for org.eimg.mboard 0.4.2 (11). The iOS policy applies only to iPhone and iPad. Recheck the answers whenever SDKs, data handling or the publisher’s arrangements change.

## Candidate review

In 0.5.0 (14), Read Aloud runs locally. Optional voice downloads add GitHub and its delivery service to the providers to review. Requests include the voice file name, IP address and any resume position. Check the downloads separately from offline playback. Reassess the disclosures below before submission.

Saved Text persists only entries the user saves. Optional Clipboard history is off by default. While enabled, it can read new plain text copies even when the keyboard is hidden. It keeps up to ten copies in memory for up to an hour and clears them on disable or service shutdown. Verify the notice, exclusions and deletion controls with synthetic data.

## Submitted Play answers · 0.4.2 (11)

MBoard uses encrypted connections for optional model downloads and translation SDK data. There are no accounts or external sign-ins. The optional data deletion badge was left unclaimed. Local deletion instructions, support contact and provider links appear in the [Android privacy policy](https://eimg.github.io/mboard/android/privacy.html).

| Type | Purposes for both collection and sharing | Basis |
| --- | --- | --- |
| Approximate location | Analytics and security | Hugging Face lists session location and IP addresses in its automatic logs. This is a precautionary disclosure for download providers. MBoard requests no location permission. |
| App interactions | App functionality, analytics and security | Model requests, feature events and selected or detected languages. |
| Diagnostics | Analytics and security | ML Kit operation timing, configuration, input and output sizes and error codes. |
| Device or other IDs | App functionality, analytics and security | Installation identifiers used in model services and diagnostics. |

All four types are marked collected and shared, optional and not ephemeral. Typing, suggestions, dictation and recording voice notes work without translation. The release manifest removes the ML Kit automatic initializer. The translation code initializes the SDK for requested language operations. Provider retention can extend beyond a single request.

Google and Hugging Face describe their own service improvement and security uses. We counted transfers to these operators as sharing instead of assuming a service-provider exemption. ML Kit’s statement about onward transfers by Google addresses a different question. Session location is inferred from published provider practices. No server-side logs were inspected.

Typed text, clipboard contents, audio, notes and theme photos are processed locally. Inserting into a host editor and intentionally sharing with another app are user actions. There is no advertising or advertising ID use.

## Signed bundle checks · version 11

The signed AAB identifies org.eimg.mboard 0.4.2 (11), min SDK 26, target SDK 36. The manifest disables backup and lists RECORD_AUDIO, ACCESS_NETWORK_STATE, INTERNET and the app’s own dynamic receiver permission. There is no AD_ID permission.

The release dependency reports for codes 10 and 11 match. The AAB and dependency report agree on ML Kit Translate 17.0.3, Language ID 17.0.6, Data Transport runtime 2.2.6 and CCT 2.3.3. Firebase Components and Encoders are present. The Gradle report has no separate Firebase Analytics, Installations or Remote Config artifacts. [Google’s Translate disclosure](https://developers.google.com/ml-kit/android-data-disclosure) still covers remote configuration diagnostics and per-installation identifiers. Keep these in the assessment until verified against actual network behavior.

## Release checks

- After any dependency change, recheck the signed manifest and runtime dependency report. Check current GitHub, Google and Hugging Face terms for use, retention, deletion and derived data. Record the final purpose, sharing and optionality selections.
- Test in a fresh profile with synthetic text. Observe destinations and timing separately for first open, typing, voice, English pack download, Read in Burmese and an additional language. Verify consent and microphone explanations in both entry points. Review whether separate disclosure and consent are needed for any unexpected collection before release.
- The [support page](https://eimg.github.io/mboard/android/) and policy are live on GitHub Pages. Both pages, the stylesheet and the icon matched their source files over signed-out HTTPS. Keep the in-app policy and site in sync.

## Sources

- [Google Play Data safety definitions and exceptions](https://support.google.com/googleplay/android-developer/answer/10787469?hl=en) and [User Data policy](https://support.google.com/googleplay/android-developer/answer/10144311?hl=en)
- [ML Kit data disclosures](https://developers.google.com/ml-kit/android-data-disclosure), [ML Kit terms and privacy](https://developers.google.com/ml-kit/terms) and [Firebase Android data disclosures](https://firebase.google.com/docs/android/play-data-disclosure)
- [GitHub privacy statement](https://docs.github.com/en/site-policy/privacy-policies/github-general-privacy-statement), [Hugging Face privacy policy](https://huggingface.co/privacy) and [Google privacy policy](https://policies.google.com/privacy)
- Local sources include AndroidManifest.xml, res/xml/backup.xml, ModelTransfer.kt, ModelPack.kt, Offline.kt, Languages.kt, WordStore.kt, Notebook.kt and Help.kt.
