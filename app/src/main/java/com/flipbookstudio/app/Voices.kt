package com.flipbookstudio.app

enum class Lang(val code: String, val espeakVoice: String, val label: String) {
    ENGLISH("en", "en-us", "English"),
    HINDI("hi", "hi", "हिंदी Hindi"),
}

/** A Kokoro voice. [id] is the speaker ID inside kokoro-multi-lang-v1_0. */
data class Voice(val id: Int, val label: String) {
    override fun toString() = label
}

object Voices {
    val ENGLISH = listOf(
        Voice(3, "Heart – female, warm (best)"),
        Voice(2, "Bella – female, bright"),
        Voice(6, "Nicole – female, soft"),
        Voice(16, "Michael – male, calm"),
        Voice(14, "Fenrir – male, deep"),
        Voice(18, "Puck – male, playful"),
        Voice(21, "Emma – female, British"),
        Voice(26, "George – male, British"),
    )
    val HINDI = listOf(
        Voice(31, "Alpha – female"),
        Voice(32, "Beta – female"),
        Voice(33, "Omega – male"),
        Voice(34, "Psi – male"),
    )

    fun forLang(lang: Lang) = if (lang == Lang.ENGLISH) ENGLISH else HINDI
}
