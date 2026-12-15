# MBoard Voice Lab

This local Mac playground compares Burmese read-aloud voices. It runs independently of both keyboards. Keep **MBoard Voice Lab.app** inside this directory so it can find its workers and model files.

## Listen

1. Open **MBoard Voice Lab.app**. The example opens with locally generated WAV clips and measurements. Nothing plays automatically.
2. Press a row's play button to listen. For a direct comparison, click **None**, check the voices to audition, then click **Play selected**. The transport arrows switch between all available clips. Drag across the waveform to seek.
3. Paste Burmese text or pick an example. Click **Generate selected** or press Command-Return. A single row's waveform button generates that clip and plays it. The three-dot menu can regenerate or save one clip.
4. Adjust **Freococo · Brisk** to shorten predicted durations by 5–35%. Only Brisk needs regenerating. The model assigns each token at least one frame, so the reduction in the final recording is approximate. Playback uses the WAV's original sample rate.

The passage limit is 600 Unicode scalars. All workers receive the same passage through standard input. Each uses its own pronunciation rules, sentence boundaries and normalization. The models may skip or misread Latin words, digits and punctuation. Listen for missing syllables, pauses, names, and how a question ends. The largest models start unchecked to keep short comparisons quick.

Custom recordings go into a private temporary folder. Editing the passage or quitting normally removes them. Use **Save WAV** to keep one. The sample recordings in `.build/samples` persist. A crash or force quit may leave temporary files. There is no server or upload step.

## Nara Lab

Choose **Nara Lab** in the title bar, or run `open -n "MBoard Voice Lab.app" --args --nara`. Choose a speaker on the left. The default selection plays 4-bit, Windowed and INT4 Windowed in that order. The menus below the table compare two profiles. Percentages are relative to the right-hand selection, initially Windowed. All voices and profiles share the editor. Changing the text clears generated audio across all tabs and speakers.

| Profile | Files and inference |
| --- | --- |
| Original | Nara Mini v1 mobile ONNX release. FP32 encoder and a partly INT8 decoder. |
| External | Same weight values stored in external ONNX data files. Controls for the effect of file layout and lets ONNX Runtime map the weights. |
| 8-bit | Large floating-point weight matrices converted to signed INT8. Original INT8 weights retained. |
| Mixed 4/8 | Large floating-point weights stored as INT4. Original quantized convolution weights remain INT8. |
| 4-bit | Also packs large INT8 convolution weights into INT4. Reconstructs their INT8 inputs for the original convolution operations. |
| Short phrases | Uses Mixed 4/8. Splits text into phrases of up to 42 code points, encodes them, releases the encoder and then loads the decoder. Extra pauses can affect rhythm. |
| Windowed | Uses Mixed 4/8 with separate encoder and decoder lifetimes. Preserves Mixed's text boundaries and predicted durations. Decodes 88 frames at a time with up to 10 frames of context on each side. A 20 ms crossfade joins adjacent sections. Listen for changes in pitch and timbre at the joins. |
| INT4 Windowed | Same 4-bit pack and timing as 4-bit, using the overlapping audio sections and separate encoder and decoder lifetimes of Windowed. |

The compact profiles use symmetric, group-wise **weight-only** quantization on matrices and kernels of at least 16 KiB. The conversion uses 256 weights per scale for INT8 and 64 for INT4, or smaller groups when needed for alignment. Small parameters and activations retain their original types. The INT4 graphs use ONNX opset 21. All converted graphs use external weights. Compact profiles disable the runtime memory pattern planner for changing sequence lengths. These are Mac experiments using the full CPU runtime. The reduced mobile runtime needs separate operator support and hardware testing. Windowed bounds decoder input size, but the Mac worker still assembles a whole WAV before playback.

The Pack column sums ONNX graphs, external weights and voice metadata for one voice. Shared text processing files, licenses and runtime libraries are excluded. Short phrases and Windowed reuse the same files as Mixed 4/8. INT4 Windowed reuses the files for 4-bit. The playground keeps all packs on this Mac for comparison. Setup retains the publisher's license and notice and identifies modified graphs in the ONNX documentation field.

## Benchmark

Run from this directory after setup.

```sh
.build/py/bin/python benchmark.py --repeats 3
```

This produces `.build/comparison/runs.csv`, `medians.csv` and WAVs of the last trial. Each passage and profile has 12 runs across four speakers at the default three repeats. The scripts use the same workers as the app and rotate profile order. Add `--asr` when the Android speech recognition assets are available to transcribe the final clips locally to `transcripts.csv`. Recognition errors can occur even in clear speech. Use the WAVs to evaluate cadence and pronunciation by ear. The Mac interface displays one run for the current clip, so its figures can differ from the benchmark medians.

For the bundling comparison, run these two checks.

```sh
.build/py/bin/python benchmark.py --window-test --asr
.build/py/bin/python bundle_sizes.py
```

The first check compares 4-bit, Windowed and INT4 Windowed in fresh workers under `.build/window-test`. Omit `--asr` if the Android recognition assets are unavailable. The second checks one voice at a time, including the license and notice, saving only measurements to `.build/bundle-sizes.csv`. It uses ZIP Deflate level 5 and also tries per-file XZ preset 1 for INT4. Both are verified by decoding and comparing the original bytes. These estimates exclude the shared front end and runtime. App Store and Play Store downloads can differ.

## Measurements

| Column | Meaning |
| --- | --- |
| Audio | Final WAV duration, including pauses |
| Synthesis | Time spent turning text into samples after loading the model, including text processing and any first-use compilation. Staged profiles subtract the time spent loading the decoder |
| Total | Wall time from launching a fresh worker through writing the WAV and exiting |
| Peak RSS | Peak resident memory of that worker on macOS, in MiB, including its runtime and resident weights |

One worker runs at a time and exits after each recording. Repeated runs may benefit from cached files or GPU kernels. Metal allocations may fall outside RSS. These measurements cannot establish the iOS keyboard's memory headroom. The native baseline uses the iOS decoder stride and MBoard voice pack. Android uses a different stride. The keyboard itself streams shorter chunks and manages its other resources separately.

## Sources and limits

| Voice | Implementation |
| --- | --- |
| Freococo Original and Brisk | [MyanmarTTS](https://huggingface.co/freococo/MyanmarTTS), MBoard's packed sample 0 and Voice Lab Accelerate renderer. See [MBoard notices](../THIRD_PARTY_NOTICES.md). |
| Shoon, Thazin, Ko Banyar, Htet Myat | [Nara Mini v1](https://huggingface.co/YeeNyunn/nara-mini-v1) by Nara contributors. Kokoro-based Burmese and English speech synthesis, ONNX CPU. Apache 2.0. Setup retains LICENSE and NOTICE with the model. |
| MMS | [Meta MMS Burmese](https://huggingface.co/facebook/mms-tts-mya), [ONNX conversion](https://huggingface.co/233contentisContent/mms-tts-mya-onnx), CC BY-NC 4.0. Only characters in its vocabulary are spoken. |
| F5 Myanmar | [Freococo F5 Myanmar v2](https://huggingface.co/freococo/F5-Myanmar-TTS), CC BY-NC 4.0. Uses the published reference clip and transcript, 24 sampling steps and [Vocos](https://huggingface.co/charactr/vocos-mel-24khz). |
| VoxCPM2 | [MLX 4-bit](https://huggingface.co/mlx-community/VoxCPM2-4bit), Apache 2.0. Experimental multilingual generation, 7 steps. |

Use F5 and MMS for noncommercial evaluation only. Review all relevant licenses before considering distribution. Model files are excluded from Git.

## Rebuild

Use Apple Silicon, macOS 14 or later, current Xcode command line tools and [uv](https://docs.astral.sh/uv/). Allow about 10 GB of free space for installed assets and working files, plus package caches. Run from this directory.

```sh
./setup.sh
open "MBoard Voice Lab.app"
```

Setup requires network access to fetch missing dependencies and weights. It prepares the Freococo comparison pack at `.build/Burmese.mbt` if absent, installs three isolated Python 3.12 environments, verifies the files pinned in `models.json`, creates the experimental Nara packs, builds an ad hoc signed app, and renders the example. The inference environments use different Transformers versions. Conversion uses an isolated ONNX environment. Rerun setup to resume an interrupted download. No phone build or installation is involved.

For incremental work, quit the app, then use the individual steps below.

```sh
.build/quant/bin/python compress.py --voice thazin
./build.sh
.build/py/bin/python samples.py thazin thazin-mapped thazin-int8 thazin-mixed thazin-int4 thazin-short thazin-window thazin-window4
./test.sh normal brisk shoon thazin ko-banyar htet-myat mms f5 vox
```

Run `samples.py` without arguments to regenerate every example in both views. Pass any row ID to see worker errors directly. The test uses muted AVAudioPlayer playback, checks that each listed example exists, generates a new short passage with the mobile baseline and Nara workers, checks cancellation and cleanup, and renders the window to `.build/preview.png` and `.build/nara.png`.
