# MBoard on the App Store

| Field | Value |
| --- | --- |
| App Store name | MBoard - Burmese Keyboard |
| App Store Connect | https://appstoreconnect.apple.com/apps/6839504034/distribution |
| Bundle ID | com.eimg.mboard |
| Subtitle | Voice Typing & Translation |
| Previous release | 0.4.1 (27) |
| Development version | 0.5.0 (30), app and keyboard extension |
| Submitted version | 0.4.2 (28), app and keyboard extension |
| Support | https://github.com/eimg/mboard/blob/main/SUPPORT.md |
| Privacy policy | https://github.com/eimg/mboard/blob/main/PRIVACY.md |
| Privacy answers | Data Not Collected, no tracking |

## Submission · December 14, 2026

Apple received 0.4.2 (28) with five screenshots each for iPhone and iPad. At submission, App Store Connect showed Waiting for Review, automatic release after approval, no phased rollout and all 175 storefronts enabled. Check [App Store Connect](https://appstoreconnect.apple.com/apps/6839504034/distribution) for live status.

The submitted build passed 207 Swift package tests. The delayed Paste fix and new keyboard tools are included in the [0.5.0 development build](CHANGELOG.md). Keep signed archives and debug symbols outside Git.

## Promotional text

Speak in Burmese to write a message, translate your draft or read a copied reply in Burmese. Voice typing works offline. Download the translation model once.

## Description

Write a Burmese greeting and an English reply in the same message. Switch between Burmese and English with a tap or a swipe on Space. MBoard works on iPhone and iPad.

Speak in Burmese
Tap the keyboard microphone, speak and pause to insert a phrase. To use voice typing, enable it in MBoard and allow Microphone and Full Access. Speech recognition runs offline with a built-in model.

Translate a draft
Place the cursor at the end of a Burmese draft and tap Translate. Review the English result, copy it, add it below your draft or replace the original when the entire draft is visible.

Read a reply in Burmese
Copy a message and choose Read in Burmese from the MBoard logo menu. Check the detected language and change it if needed. Reading copied text requires Full Access and leaves your draft untouched.

Download the 424 MB model once in MBoard under Translation. Burmese and English translation then works offline. On iOS 18 or later, additional languages use Apple Translation through English and may need a separate language download.

Keep voice notes
Open the MSpeech tab to record a short note, even before installing the keyboard. Browse transcripts by date, translate a saved note and copy either version. Notes stay on your device.

Make the keyboard yours
Type the Burmese e vowel before or after the consonant. Hold keys for stacked consonants or English accents. Search emoji in either language, turn on the number row or choose a color or photo theme. Typing, suggestions, emoji and draft translation work with Full Access off.

## What’s New in 0.4.2

Copy a message, open the MBoard logo menu and tap Read in Burmese. Check the detected language or change it yourself. Your draft stays in place while you read.

Shift and Delete are wider. Key vibrations now default to Gentle. Choose Normal in Keyboard Preferences under Haptic Strength for the previous feel.

## App Review notes

Typing and draft translation work without Full Access. Keyboard dictation requires Full Access and microphone permission. Read in Burmese requires Full Access and reads copied text only on request. Download the optional 424 MB model in MBoard → Translation.

## Screenshots

The [iPhone](docs/images/iphone/) and [13-inch iPad](docs/images/ipad/) sets show light typing, direct translation, a translated MSpeech Lite note, dark typing and emoji in that order. The keyboard translated နေကောင်းလား with the installed model on both simulators. The original PNG sizes are 1320 × 2868 and 2064 × 2752.

## Physical device checks

- Check microphone permission denial, interruptions, backgrounding, lock, rapid restart, repeated long phrases, memory use and typing in several host apps on physical devices. A speech fixture checks inference for one recording. Broader accuracy testing needs a held-out multi-speaker corpus.
- Check Translate with MBoard on a physical iPhone with MBoard 0.5.0 and the current MSpeech app. Verify that a selection is refused without editing. Try a cursor inside a Burmese draft, Close, Copy, Add Below, Replace and Undo. Include a length-limited field, a missing Apple language and an installed language in airplane mode.
