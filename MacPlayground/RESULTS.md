# Nara Mini comparison on Apple M3 Pro

## INT4 Windowed and bundling

**Mixed Windowed has the lower memory peak. INT4 Windowed has the smaller pack.** Before choosing a mobile default, both need a native runtime and tests of physical keyboard memory alongside dictation, translation and Saved Text.

The follow-up benchmark rotated the order of three profiles across four voices and two passages. Each cell below summarizes 12 fresh workers on the same Mac, with 72 runs in total. Peak memory is the median of per-worker peak RSS. Total time includes loading the model and writing the WAV.

| Profile | Pack on disk | ZIP per voice | Conversation peak | Paragraph peak | Paragraph total |
| --- | ---: | ---: | ---: | ---: | ---: |
| 4-bit | 45.6 MiB | 39.1 MB | 282 MiB | 379 MiB | 1.97 s |
| Windowed (Mixed 4/8) | 64.5 MiB | 58.4 MB | 183 MiB | 188 MiB | 1.88 s |
| INT4 Windowed | 45.6 MiB | 39.1 MB | 221 MiB | 232 MiB | 2.46 s |

All three versions matched in recording length for all 24 comparisons. The two windowed variants produced identical MBoard ASR transcripts for all eight speaker and passage pairs in the last trial. This does not establish whether pitch or audible joins differ. Use **Play selected** in Nara Lab to compare them.

Windowing reuses the same files as the respective single-pass model. On a long passage it reduced INT4 peak RSS by 39%. The 4-bit decoder still reconstructs quantized convolution weights during inference. Its smaller files come with a higher runtime cost than Mixed Windowed.

ZIP sizes include the Nara model files, voice metadata, license and notice. Per-file XZ preset 1 gave 39.6 MB for INT4. ZIP Deflate level 5 gave 39.1 MB, compared with 74.8 MB for MBoard's existing Freococo voice asset alone. Replacing just that asset with one INT4 voice would save about 35.7 MB of compressed data before accounting for the different runtime and shared pronunciation resources. No mobile build or store download was measured. The [benchmark instructions](README.md#benchmark) describe how to reproduce the tests.

## Original seven-profile benchmark

Results from 15 December 2026 on macOS 27.3, ONNX Runtime CPU 1.24.2 and four inference threads. Each cell is the median across four voices and three runs per voice. All 168 runs used a fresh worker. Windowed was tested in a separate batch after the other six profiles. Small differences in timing may reflect other work on the Mac.

| Profile | Pack per voice | Conversation peak | Paragraph peak | Paragraph total time | Paragraph recording |
| --- | ---: | ---: | ---: | ---: | ---: |
| Original | 181.2 MiB | 479 MiB | 581 MiB | 1.78 s | 12.25 s |
| External | 181.2 MiB | 337 MiB | 446 MiB | 1.94 s | 12.25 s |
| 8-bit | 79.7 MiB | 280 MiB | 378 MiB | 1.81 s | 12.26 s |
| Mixed 4/8 | 64.5 MiB | 267 MiB | 366 MiB | 1.81 s | 12.24 s |
| 4-bit | 45.6 MiB | 282 MiB | 380 MiB | 2.09 s | 12.24 s |
| Short phrases | 64.5 MiB | 179 MiB | 185 MiB | 2.10 s | 16.09 s |
| Windowed | 64.5 MiB | 183 MiB | 188 MiB | 1.83 s | 12.24 s |

The largest observed Windowed peak was 189.38 MiB. Original reached 606.03 MiB. Peak RSS includes Python and ONNX Runtime. The 4-bit pack needs working memory to unpack its weights, so the smallest pack did not give the lowest peak.

## Listening checks

Select Original, Mixed 4/8 and Windowed in Nara Lab. Listen to both the [conversation](Sample.txt) and the [paragraph](Paragraph.txt) with your preferred speaker. Compare the same words in each version, especially pitch changes mid-phrase, skipped syllables and pauses.

All 24 paired Windowed and Mixed runs had identical sample counts. MBoard's speech recognizer transcribed the final trial of each speaker and passage. Across 1,000 reference Unicode code points after removing spaces and Burmese punctuation, the Original transcripts had 14 edits, Mixed had 18 and Windowed had 19. These counts include recognizer errors. They provide a rough check on wording and cannot establish sound quality.

See the [benchmark instructions](README.md#benchmark) for the procedure and raw CSV locations. The interface displays the current recording's measurements, which can differ from these medians.
