# MBoard on the App Store

| Field | Value |
| --- | --- |
| App Store name | MBoard - Burmese Keyboard |
| App Store Connect | https://appstoreconnect.apple.com/apps/6839504034/distribution |
| Bundle ID | com.eimg.mboard |
| Subtitle | Voice Typing & Translation |
| Previous release | 0.4.1 (27) |
| Release candidate | 0.5.1 (31), app, keyboard and Live Activity extensions · unreleased |
| Submitted version | 0.4.2 (28), app and keyboard extension |
| Support | https://github.com/eimg/mboard/blob/main/SUPPORT.md |
| Privacy policy | https://github.com/eimg/mboard/blob/main/PRIVACY.md |
| Privacy answers for the previous build | Data Not Collected, no tracking |

## Before submitting a build with handwriting

Recheck the archive’s combined privacy report, update App Store Connect disclosures for Google ML Kit and publish the matching policy before submission. The SDK declares unlinked device ID, product interaction, performance, other diagnostic data, other user content and other data types. Complete the [physical-device checks](CONTRIBUTING.md#check-burmese-handwriting) first.

## Local candidate · December 17, 2026

Build 31 includes the original recording controls, revised translation navigation and the saved transcript selector. Keep the archive and symbols in `releases/MBoard-0.5.1-31.xcarchive`. No 0.5.1 upload, submission or release has been made. Check the previous 0.5.0 (30) upload in App Store Connect before choosing a version for review.

The local App Store distribution export is `releases/MBoard-0.5.1-31.ipa` (SHA-256 `d275f67875113ef7bf0ba96f543581bf1a82b6fd01346d19507e12a0f812605b`). The signatures, versions, app groups and matching debug symbols were checked for the app and both extensions. All 229 core tests and 19 selected simulator tests passed. Complete the device review and Apple validation before upload.

Check the current screenshots, microphone behavior, keyboard handoff, privacy answers and distribution validation before submission. Coordinate MBoard availability with MSpeech so users can migrate their shortcuts.

## Previous candidate · December 16, 2026

The 0.5.0 archive contains the app, keyboard and Live Activity extension at build 30. Local signature and debug symbol checks passed. All 229 Swift package tests and 44 selected simulator tests passed, including offline recognition, interrupted notes, shortcuts, keyboard dictation, clipboard translation and reader accessibility. The translation test used a verified local English model. The [physical device checks](#physical-device-checks) and App Store distribution steps remain separate.

## Submission · December 14, 2026

Apple received 0.4.2 (28) with five screenshots each for iPhone and iPad. At submission, App Store Connect showed Waiting for Review, automatic release after approval, no phased rollout and all 175 storefronts enabled. Check [App Store Connect](https://appstoreconnect.apple.com/apps/6839504034/distribution) for live status.

The submitted build passed 207 Swift package tests. The delayed Paste fix and new keyboard tools are included in the [0.5.1 release candidate](CHANGELOG.md). Keep signed archives and debug symbols outside Git.

## Promotional text

Dictate in Burmese, listen to Burmese and English text offline, and save replies you use often. Download the translation model once to translate drafts and messages.

## Description

Write a Burmese greeting and an English reply in the same message. Switch between Burmese and English with a tap or a swipe on Space. MBoard works on iPhone and iPad.

Speak in Burmese
Tap the keyboard microphone, speak and pause to insert a phrase. To use voice typing, enable it in MBoard and allow Microphone and Full Access. Speech recognition runs offline with a built-in model.

Translate a draft
Place the cursor at the end of a Burmese draft and tap Translate Draft. Review the English result, copy it, add it below your draft or replace the original when the entire draft is visible.

Read a reply in Burmese
Copy a message and choose Read in Burmese from the MBoard logo menu. Check the detected language and change it if needed. Reading copied text requires Full Access and leaves your draft untouched.

Download the 266 MB model once in MBoard under Translation. Burmese and English translation then works offline. On iOS 18 or later, additional languages use Apple Translation through English and may need a separate language download.

Keep voice notes
Open the MSpeech tab to record a quick note or tap ∞ for continuous recording, even before installing the keyboard. Pause and resume, or keep recording with the screen locked. Browse transcripts by date, replay recordings, edit a saved note or translate it. Choose how long to keep original audio or turn it off. Notes stay on your device.

Listen offline
Tap the speaker on the keyboard to listen to a draft without changing it. In MSpeech, type or paste Burmese and English text to hear it aloud. Htet Myat is included. Preview three more voices offline and download the ones you want.

Make the keyboard yours
Type the Burmese e vowel before or after the consonant. Hold keys for stacked consonants or English accents. Adjust keyboard height and letter sizes, save reusable replies in Saved Text, search emoji in either language, turn on the number row or choose a color or photo theme. Typing, suggestions, emoji and draft translation work with Full Access off.

## What’s New in 0.5.1

Record a whole conversation as one Burmese note. Tap ∞ in MSpeech Lite to keep recording through pauses, while using another app or with your screen locked. Pause and resume, then search the transcript, edit a paragraph or listen to the note offline. Quick notes now continue past 20 seconds while you speak. Replay original audio from history or while editing. Choose how long to keep it, turn recording storage off or delete just the audio.

Dictate with MBoard and Translate with MBoard are now available directly in MBoard on iOS and iPadOS 18 or later. If you use the MSpeech actions, open Help & Info to update your saved shortcuts and check Back Tap.

Listen to drafts, copied messages and notes in Burmese and English. One voice is included and three more are available to download.

Save your favorite replies, paste a recent copy from the toolbar and edit voice notes in MSpeech Lite. Adjust keyboard height and letter sizes, and hold Burmese keys for more Burmese and Pali combinations.

## What’s New in 0.4.2

Copy a message, open the MBoard logo menu and tap Read in Burmese. Check the detected language or change it yourself. Your draft stays in place while you read.

Shift and Delete are wider. Key vibrations now default to Gentle. Choose Normal in Keyboard Preferences under Haptic Strength for the previous feel.

## App Review notes for 0.5.1

To test continuous notes, open MSpeech in the app, tap ∞ and grant microphone access. No keyboard setup, Full Access or account is needed. Speak in Burmese, switch apps and return. The audio background mode lets this explicitly started note continue through silence, app switches and screen lock. Pause excludes speech and stops the timer. Resume, speak again and tap the red Stop button. Check the save confirmation in history and tap the waveform to hear the original. Open Details to inspect the transcript. Recognition runs locally. The MSpeech menu’s Original Recordings setting controls how long new notes keep audio on this device. The default is until deletion. Delete the sample from its note menu.

To test quick dictation, tap the round microphone instead. A pause in speech, leaving MSpeech or locking the screen ends a quick note. Keyboard dictation and the shortcut below do not add to this history.

Both optional Shortcuts actions require Full Access and a visible MBoard keyboard. Dictate with MBoard uses the app’s microphone permission, Live Activity and background audio for continuous offline dictation. Pause to insert a phrase. Run the action again to stop or wait two idle minutes. Translate with MBoard opens the keyboard’s draft translation preview. Neither action requires standalone MSpeech.

Typing, draft translation and listening to a draft work without Full Access. Try the speaker in the practice field, or tap the speaker above or to the left of the MSpeech microphone before enabling the keyboard. Playback needs no microphone. Optional voices and the translation model download from GitHub in the app. Quick Paste, pasting into Read Aloud and managing Saved Text from the keyboard require Full Access. Keyboard dictation requires Full Access and microphone permission. Read in Burmese requires Full Access and reads copied text only on request. Download the optional 266 MB model in MBoard → Translation.

## Screenshots submitted with 0.4.2

The [iPhone](docs/images/iphone/) and [13-inch iPad](docs/images/ipad/) sets show light typing, direct translation, a translated MSpeech Lite note, dark typing and emoji in that order. The keyboard translated နေကောင်းလား with the installed model on both simulators. The original PNG sizes are 1320 × 2868 and 2064 × 2752.

## Physical device checks

- Compare quick and ∞ notes over a minute. During ∞, scroll up while text arrives, return to live, pause, resume, lock, unlock and stop. Verify one note, the active duration, search, paragraph editing, translation and playback. Interrupt a second test after a checkpoint and reopen. Check for duplicate text and missing sections before deleting the sample.

- With Full Access off, listen to a bilingual draft and insert a saved reply. With access on, try a new copy during Paste, then paste again. Check that the draft survives playback, Stop and switching apps. After using translation and Saved Text, play a long passage, disconnect headphones, stop and start keyboard dictation.
- Preview, download, select and remove a voice. Check that the keyboard and MSpeech Lite use the same voice and fall back to Htet Myat. Edit a sample note, reopen it and verify that its previous translation is gone.
- Check microphone permission denial, interruptions, backgrounding, lock, rapid restart, repeated long phrases, memory use and typing in several host apps on physical devices. A speech fixture checks inference for one recording. Broader accuracy testing needs a held-out multi-speaker corpus.
- On iOS 18 or later, replace saved MSpeech actions with the MBoard actions, verify Double and Triple Back Tap, then test both actions without standalone MSpeech. Check consecutive phrases, Stop, lock and Live Activity dismissal. For Translate with MBoard, check that the target follows Translate Draft. Verify that a selection is refused without editing. Try a cursor inside a Burmese draft, Close, Copy, Add Below, Replace and Undo. Include a length-limited field, a missing Apple language and an installed language in airplane mode.
