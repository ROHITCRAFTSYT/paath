package com.paath.app

/** A reading language: which OCR script to use and which offline speech model to load. */
enum class ReadingLanguage(
    val label: String,
    val modelName: String,
    val modelSizeMb: Int,
    val usesDevanagari: Boolean,
) {
    ENGLISH(label = "English", modelName = "vosk-model-small-en-in-0.4", modelSizeMb = 36, usesDevanagari = false),
    HINDI(label = "हिंदी", modelName = "vosk-model-small-hi-0.22", modelSizeMb = 42, usesDevanagari = true);

    val modelUrl: String get() = "https://alphacephei.com/vosk/models/$modelName.zip"
}
