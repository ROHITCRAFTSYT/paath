# Paath: a reading tutor that listens

Proof of concept for the iQOO Builders Cup 2026 (Smart Education track).

**Demo film (1:49):** https://youtu.be/1e8qiEZODK8 &nbsp;·&nbsp; **Pitch deck:** [docs/Paath_pitch_deck.pdf](docs/Paath_pitch_deck.pdf)

Point the phone at any printed page and press **Start reading**. While the child reads aloud,
each word on the photo lights up: **green** = read correctly, **red** = misread, **grey** = skipped.
Paath shows words correct, accuracy and **WCPM** (words correct per minute, the NIPUN Bharat
oral-reading-fluency measure), then lists the words to practise.

Everything runs on the phone. After a one-time voice-model download per language, it works in
airplane mode.

## How it works

1. **Camera → OCR.** CameraX takes a photo. ML Kit's on-device text recognition (Latin or
   Devanagari) finds each word and its box.
2. **Speech, restricted to the page.** Vosk listens with a runtime grammar made of the page's
   words plus `[unk]`. The recogniser only has to *verify* expected words, not transcribe open
   speech, which is far more reliable for children.
3. **Alignment.** A semi-global edit-distance alignment (`align/WordAligner.kt`) matches heard
   words to page words on every speech update, and marks each word correct, misread, skipped or
   not yet reached. Repeats and noise count as extra words and don't mark anything wrong.
4. **Scoring.** `align/Scorer.kt` computes words correct, accuracy and WCPM.
5. **Practice coach (assess → practise → reassess).** After a reading with mistakes, *Practise
   these words* opens the coach (`coach/`). It picks the misread and skipped words the speech
   model can actually hear (`asr/Vocabulary.kt`), leaving out small words like "the" and "का".
   Qwen3-1.7B (int4) runs on the phone through
   LiteRT-LM (`llm/`) and writes one line of praise, one question about the page, and a
   three-sentence story that uses exactly those words. The story is rejected unless it contains
   every target word and only words the speech model knows. If it fails twice, or the AI coach
   isn't downloaded, a built-in story is used instead. The praise is read aloud, and the child
   taps a word to hear it said slowly. English uses a natural Indian voice that runs on the
   phone (Kokoro-82M int8 through sherpa-onnx, `speech/`, a one-time 132 MB download); Hindi,
   and English before the voice is downloaded, use the phone's own text-to-speech. The child then reads the story aloud and
   is re-scored: "Now: 3 of 4 words right". The model loads only when the coach opens and is
   freed when it closes, so reading a page never has it in memory.

## Build

Requires JDK 17 and the Android SDK (API 35).

```
./gradlew testDebugUnitTest      # aligner, normalizer, scorer, grammar and coach tests
./gradlew assembleDebug          # app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

On first run, tap **Get English voice model** (36 MB) or switch to हिंदी and get the Hindi model (42 MB).
The AI coach is a separate one-time download of 977 MB, offered inside the coach. It needs a
64-bit ARM phone. The file is fetched from a pinned Hugging Face revision, resumes if the
connection drops, and is checked against its SHA-256. Without it the coach still works with
built-in stories.

## Testing on a phone

**2026-12-15, OnePlus 15R (Android 16, ColorOS 17):** permissions, camera preview, English model
download, on-device OCR of a printed page, and live green marking of words read aloud all work.
Still to check: the items below from step 2 on.

1. Download the English model, photograph a page of an English book, and read 2–3 sentences
   aloud. Check that words turn green **in sequence**. Vosk should accept a grammar of single
   words as any sequence of them; confirm this.
2. Skip a word and mispronounce one. Check they turn grey and red.
3. Repeat in हिंदी with a Hindi textbook page (Devanagari OCR + Hindi model).
4. Turn on airplane mode and repeat step 1: everything should still work.
5. Note the WCPM against a stopwatch count, and how long the model takes to load on Start.
6. After a reading with mistakes, open the coach. Check the built-in practice first, then
   download the AI coach and time how long the story takes to appear. Read the story and check
   the before/after result.

**Coach prompt check on a PC (2026-12-16, LiteRT-LM CLI, CPU):** English replies follow the
format and use every target word (about 25 s on a laptop CPU). Hindi follows the format once
the prompt includes an example, but its praise sentence is often garbled, so in Hindi the app
keeps the AI story and question and uses its built-in praise line.

**Coach on a phone (2026-12-16, OnePlus 15R, Snapdragon, Adreno 829 GPU):** the model loads in
about 13 s (34 s the very first time, while GPU kernels are compiled and cached) and writes the
plan in about 2 s. The full loop worked: AI story with the two missed words, read back
"Now: 2 of 2 words right". The GPU path needs the phone's `libOpenCL.so`, which Android 12+
only lets an app load when the manifest declares it (`<uses-native-library>`); without it the
first reply fails, so the model now moves to the CPU if a GPU reply ever fails.

**Natural voice on the same phone (2026-12-16):** the voice loads in about 2 s, alongside the
AI model, and the first sound of a praise line comes about 2.5 s after the plan appears. The
practice words are spoken ahead of time and kept, so tapping a word, or replaying the praise,
plays at once. Speech stops the moment practice starts, so the coach's voice never reaches the
microphone.

Known limits: numerals and words missing from the model's vocabulary always show as misread;
the photo is frozen rather than live AR tracking; the coach is tested on one phone, in English
only so far.

## Open-source and third-party components

| Component | Use | Licence |
|---|---|---|
| [Vosk](https://github.com/alphacep/vosk-api) (`vosk-android`) | On-device streaming speech recognition | Apache-2.0 |
| Vosk models `vosk-model-small-en-in-0.4`, `vosk-model-small-hi-0.22` ([alphacephei.com](https://alphacephei.com/vosk/models)) | English (India) and Hindi acoustic and language models | Apache-2.0 |
| [JNA](https://github.com/java-native-access/jna) | Native bridge used by Vosk | Apache-2.0 / LGPL-2.1 |
| [LiteRT-LM](https://github.com/google-ai-edge/LiteRT-LM) (`litertlm-android`) | On-device LLM runtime for the coach | Apache-2.0 |
| [Qwen3-1.7B](https://huggingface.co/litert-community/Qwen3-1.7B) (LiteRT-LM int4 build) | Coach language model, downloaded on demand | Apache-2.0 |
| [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx) (Android library, JitPack) | On-device speech synthesis runtime for the coach's voice | Apache-2.0 |
| [Kokoro-82M](https://huggingface.co/hexgrad/Kokoro-82M) v1.0 int8 ([sherpa-onnx build](https://github.com/k2-fsa/sherpa-onnx/releases/tag/tts-models)), voice `hf_alpha` | Coach's English voice, downloaded on demand | Apache-2.0 |
| [Apache Commons Compress](https://commons.apache.org/proper/commons-compress/) | Unpacks the voice download | Apache-2.0 |
| [Google ML Kit Text Recognition v2](https://developers.google.com/ml-kit/vision/text-recognition/v2) | On-device OCR (Latin + Devanagari) | ML Kit Terms of Service |
| AndroidX (CameraX, Compose, Lifecycle), Kotlin coroutines | App framework | Apache-2.0 |

## Licence

MIT. See `LICENSE`.
