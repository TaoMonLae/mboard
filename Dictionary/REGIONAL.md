# Shan, Mon and S’gaw Karen keyboards

These opt-in keyboards work with no network connection or model download. In Keyboard Preferences, open **တိုင်းရင်းသားဘာသာကီးဘုတ်များ** and enable the keyboards you use. Tap the globe beside Space or swipe left on Space for the next layout. Swipe right for the previous one. Hold the globe to jump to a layout. The name on Space identifies the active keyboard.

## Layout and composition

We checked the base and Shift rows against Gboard on an Android phone emulator. The base rows keep the same positions. MBoard uses repeated Shift positions for extra letters, puts the shifted character first on holds when it differs from the base, and keeps the top-row digit last when Number Row is off. Shan has its own digits. Try ႑+႒= on the first symbols page to get ႓. Mon has a dedicated virama. S’gaw Karen keeps frequent combinations such as ၢ် and ၣ် on single keys. The shared punctuation and emoji keys stay in place.

On Shan, keep holding the key until the full menu opens, then slide to the character and lift. Hold **ၸ** for Shan Za (**ၹ**), **ၺ** for the Shan exclamation symbol (**႟**) or **။** for the reduplication mark (**ꧦ**). Lifting without sliding still types **ꩡ**, **ၾ** or `.` respectively.

| Keyboard | Try typing | With Word Suggestions on |
| --- | --- | --- |
| Shan · တႆး | ၵ + ◌ႂ + ◌ႃ + ◌ႇ → ၵႂႃႇ | မ → မႂ်ႇသုင် |
| Mon · မန် | တ + ◌္ + ၚ + ◌ဲ → တ္ၚဲ | တ → တ္ၚဲ |
| S’gaw Karen · ကညီ | အ + ◌ိ + ◌ၣ် → အိၣ် | တ → တၢ်ဘျုး |

The dotted circle illustrates a combining mark. It is absent from inserted text. Prefer logical Unicode order, especially between consecutive unspaced syllables. A leading ေ, Shan ႄ or medial ြ can wait for its base at the start of a composition. A tone, asat or virama added to an already committed word stays with that word when typing continues. A medial or stack entered immediately after a prebase vowel moves before it. See [Unicode Technical Note 11](https://www.unicode.org/notes/tn11/UTN11_4.pdf) for Myanmar encoding background. Burmese spelling rules are confined to the Burmese layout.

## Sources and reproduction

| Language | Upstream input | Retained | License supplied by upstream |
| --- | --- | ---: | --- |
| Shan | [ShanNLP, words_shn.txt](https://github.com/NoerNova/ShanNLP/blob/a9aa288863fcc7482ae63a6d5928f8d218f35bf3/shannlp/corpus/words_shn.txt) | 28,857 | Apache 2.0 |
| Mon | [MonDictDB, word_1.js through word_3.js](https://github.com/Barnista/MonDictDB/tree/a112735f8800694a6adc8d14c4d9d3f4a4833caf/docs/assets/database) | 23,363 | MIT |
| S’gaw Karen | [Myanmar Karen Word Lists, sgaw-word-list.txt](https://github.com/dangerchitthu/myanmar-karen-word-lists/blob/7f8dae1889c874f08a547f19ad4a84b95b043935/sgaw-word-list.txt) | 10,558 | BSD 3-Clause |

The [builder](../Scripts/build-regional-words.py) pins commits and verifies every input against a SHA-256 digest. Run from the repository root with Python 3.

```sh
# Audit checked-in platform copies without network access.
python3 Scripts/build-regional-words.py --check
# Rebuild from pinned sources. Optionally supply an existing cache directory.
python3 Scripts/build-regional-words.py
```

The builder reads headwords only. For Mon it parses text rows marked `mnw`, removes numbered sense suffixes and never executes JavaScript or SQL. The Karen input excludes Pwo lists and generated syllable combinations. Each entry must have 2–40 Unicode scalars, start with a base, use the permitted repertoire and end without an isolated virama. Exact duplicates collapse. The tests check that the layouts expose the resulting character sets. Both apps ship [the notices](../Core/Resources/RegionalWords-LICENSE.txt).

## What suggestions can do

A short manually chosen list puts familiar examples first when they occur in the source. Remaining words rank by how many longer entries start with them, then by length and scalar order. This ranks headwords without relying on a conversation corpus. It can overvalue dictionary compounds and miss everyday spellings. No language-specific spellcheck or next-word prediction is included.

At a word end the keyboard checks up to 40 scalars of adjacent text. It prefers the longest prefix that can be completed and tries progressively shorter suffixes for unspaced text. For example, အိၣ်တ can continue an existing compound. In ကညီတ the final တ can start a fresh suggestion. Mark sequences must match exactly. iOS appends the missing scalars and Android verifies and replaces the matching prefix as a unit. Changing keyboards discards stale suggestions.

The keyboard keeps only the most recent extra dictionary in its cache. Accepted completions can move up within their language under the existing learning controls. On iOS one accepted choice can affect the order. Android Word learning starts off and requires three picks for these entries when enabled. The keyboards never learn an arbitrary passage as a new regional word. Clear Learned Words includes these choices.

### Offline sanity check

For each isolated headword, find the shortest prefix that offers it among the first three longer entries. Count one step to accept and one step per scalar to type. Clamp savings to zero when typing the whole word costs less. Each entry counts once.

| Keyboard | Entries with a shorter path | Median steps saved across all entries |
| --- | ---: | ---: |
| Shan | 26,658 | 3 |
| Mon | 19,107 | 2 |
| S’gaw Karen | 8,810 | 3 |

This checks the built-in ranking against its own vocabulary. It cannot predict how often a person will see a useful suggestion. It ignores unknown words, multi-character keys, Shift, holds, preceding words and personal ranking.

## Native-speaker pilot

Before promoting any of these keyboards as ready for daily use, ask regular writers of each language to try familiar greetings, names, dates, a long unspaced message and a sentence that switches to Burmese and English. Compare a second pass with suggestions off. Use invented or public examples and collect no private conversations. Check both platforms for the following.

- Which everyday letters are awkward to find or require a hold too often?
- For Shan writers, is **။** a natural place to find **ꧦ**? Try it after a word and check how it appears in another app.
- Does each stack, vowel and tone survive copy and paste into a different app? Does deletion remove the intended mark?
- For 20 everyday words chosen by the writer, how many appear early enough to save taps? Track missing entries separately from poor ranking and incorrect word boundaries.
- Can the writer reach emoji and punctuation, return to the original language, and type comfortably with the other keyboards disabled?

Review corrections with native writers before changing the priority list. Keep additions traceable to a source that permits redistribution.

## Pa’O feasibility

Pa’O remains an option on the Burmese keyboard. The [Pa’O–Myanmar dictionary app](https://github.com/KhunHtetzNaing/pao-myanmar-dictionary/tree/e7a403c3129c0556546d8dc07ff18af00cf69954/assets/db) includes a topical word database. Its 3,113 rows contain 3,038 distinct trimmed Pa’O strings. Of the rows, 2,726 include ႏ or ꩻ. Redistribution permission for the dictionary data remains unverified. The [CC BY 4.0 sentence collection](https://huggingface.co/datasets/paodigitalhub/blk-text-corpus) has 471 parallel rows and needs word segmentation and review. Neither resource ships in the builds.

A pilot could start with a licensed, reviewed word list and test Pa’O candidates when a tone mark appears. Also test words where the tone comes late or is absent. Preserve Burmese suggestions for bilingual writers who leave Pa’O keys enabled.
