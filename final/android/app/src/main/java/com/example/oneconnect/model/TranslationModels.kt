package com.example.oneconnect.model

import com.google.gson.annotations.SerializedName

enum class TranslationLanguage(val code: String, val label: String) {
    ENGLISH("en", "English"),
    SIMPLIFIED_CHINESE("zh-Hans", "Simplified Chinese"),
    SPANISH("es", "Spanish"),
    FRENCH("fr", "French"),
    JAPANESE("ja", "Japanese"),
    KOREAN("ko", "Korean")
}

data class TranslationRequest(
    val text: String,
    @SerializedName("target_language") val targetLanguage: String
)

data class TranslationResponse(
    @SerializedName("translated_text") val translatedText: String?
)

data class MessageTranslation(
    val language: TranslationLanguage,
    val text: String
)