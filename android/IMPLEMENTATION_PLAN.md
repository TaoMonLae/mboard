# MBoard Android release plan

Independent Kotlin application and Android IME under android/. Preserve the M1 branch checkpoint and its three signed or archived artifacts. Subsequent local checkpoints include standalone source and a self-contained Git bundle. No remote CI, publishing or production keys.

1. **Foundation** (delivered in 522ba2f). System IME, practice field, signed debug build, 458 exact regression cases. Keep these as gates at every checkpoint.
2. **Typing.** Separate JVM rules from InputConnection. Test composition ownership, selection and editor changes, literal fields, mixed text, AA choice, capitalization, deletion, commands, compact layouts, gesture cancellation and accessible alternates.
3. **Writing assistance.** Licensed bilingual data, next words, suggestions, opt-in learning with user erasure, local replacements, calculator and verified undo. Measure host lookup cost. Enforce sensitive-field exclusions at the editor boundary.
4. **Experience.** Android setup, practice, tips, settings, contrast and adaptive sizing, photo and palette themes, licensed bilingual emoji search, variants and recents. Check layout and interactions on available Android runtimes.
5. **Burmese speech.** Explicit opt-in and runtime permission, offline Freococo, in-memory native recording, review and safe insertion, MSpeech Lite saved text notes with deletion. Test model conversion and decoding on a public recording.
6. **Translation.** Shared offline English ↔ Burmese model, verified installation and removal, explicit paste, note and draft review, guarded apply and undo. Test real inference, memory and latency on host.
7. **Candidate.** Regression, lint, signing and package checks, device-independent Android tests, license and privacy review, clean standalone export rebuild and a later hardware checklist. Keep the workflow under ci/ inactive. Do not claim unrun device or store validation.
