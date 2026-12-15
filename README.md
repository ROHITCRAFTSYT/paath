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

## Build

Requires JDK 17 and the Android SDK (API 35).

```
./gradlew testDebugUnitTest      # aligner, normalizer, scorer, grammar tests
./gradlew assembleDebug          # app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

On first run, tap **Get English voice model** (36 MB) or switch to हिंदी and get the Hindi model (42 MB).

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

Known limits: numerals and words missing from the model's vocabulary always show as misread;
the photo is frozen rather than live AR tracking; there's no LLM coaching yet (planned for the prototype round).

## Open-source and third-party components

| Component | Use | Licence |
|---|---|---|
| [Vosk](https://github.com/alphacep/vosk-api) (`vosk-android`) | On-device streaming speech recognition | Apache-2.0 |
| Vosk models `vosk-model-small-en-in-0.4`, `vosk-model-small-hi-0.22` ([alphacephei.com](https://alphacephei.com/vosk/models)) | English (India) and Hindi acoustic and language models | Apache-2.0 |
| [JNA](https://github.com/java-native-access/jna) | Native bridge used by Vosk | Apache-2.0 / LGPL-2.1 |
| [Google ML Kit Text Recognition v2](https://developers.google.com/ml-kit/vision/text-recognition/v2) | On-device OCR (Latin + Devanagari) | ML Kit Terms of Service |
| AndroidX (CameraX, Compose, Lifecycle), Kotlin coroutines | App framework | Apache-2.0 |

## Licence

MIT. See `LICENSE`.
