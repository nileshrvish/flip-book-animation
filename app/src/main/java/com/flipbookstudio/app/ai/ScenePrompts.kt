package com.flipbookstudio.app.ai

import com.flipbookstudio.app.anime.Action
import com.flipbookstudio.app.anime.Beat
import com.flipbookstudio.app.anime.Emotion
import com.flipbookstudio.app.anime.Extra
import com.flipbookstudio.app.anime.Look
import com.flipbookstudio.app.anime.Setting
import com.flipbookstudio.app.anime.Shot
import com.flipbookstudio.app.anime.TimeOfDay
import com.flipbookstudio.app.anime.Weather

/**
 * Turns each sentence of the story into a picture description for the AI: the same main
 * character every time, what the sentence says (English scripts), and the place, time,
 * weather, feeling and action the story planner found (these also work for Hindi scripts).
 */
object ScenePrompts {
    const val STYLE = "anime key visual, 2d cel shading, clean lineart, vibrant colors, detailed anime background"
    /** Shorter style words for the on-phone model, which reads only the first ~75 word pieces. */
    const val SHORT_STYLE = "anime key visual, 2d cel shading, vibrant colors"

    private fun place(s: Setting) = when (s) {
        Setting.MEADOW -> "in a green meadow with flowers"
        Setting.STATION -> "on a railway station platform"
        Setting.CITY -> "on a city street"
        Setting.ROOM -> "in a cozy bedroom"
        Setting.FOREST -> "in a forest"
        Setting.SEA -> "on a beach by the sea"
        Setting.MOUNTAIN -> "in the mountains"
        Setting.SKY -> "high in the sky among clouds"
        Setting.SCHOOL -> "in a school classroom"
    }

    private fun time(t: TimeOfDay) = when (t) {
        TimeOfDay.DAY -> "daytime"
        TimeOfDay.EVENING -> "at sunset"
        TimeOfDay.NIGHT -> "at night"
    }

    private fun weather(w: Weather) = when (w) {
        Weather.CLEAR -> ""
        Weather.RAIN -> "heavy rain"
        Weather.FOG -> "thick fog"
    }

    private fun feeling(e: Emotion) = when (e) {
        Emotion.NEUTRAL -> ""
        Emotion.HAPPY -> "smiling happily"
        Emotion.SAD -> "sad with tears"
        Emotion.SCARED -> "looking scared"
        Emotion.SURPRISED -> "shocked and surprised"
        Emotion.ANGRY -> "angry"
        Emotion.SLEEPY -> "sleepy"
        Emotion.THINKING -> "thinking"
        Emotion.LOVE -> "blushing"
    }

    private fun doing(a: Action) = when (a) {
        Action.IDLE -> ""
        Action.WALK -> "walking"
        Action.RUN -> "running fast"
        Action.WAVE -> "waving"
        Action.PHONE -> "holding a smartphone"
        Action.POINT -> "pointing"
        Action.JUMP -> "jumping"
        Action.SIT -> "sitting"
        Action.SLEEP -> "sleeping"
        Action.THINK -> "with a hand on the chin"
        Action.LOOK_AROUND -> "looking back over the shoulder"
        Action.FLY -> "flying through the air"
    }

    private fun extra(e: Extra) = when (e) {
        Extra.NONE -> ""
        Extra.FRIEND -> "with a friend"
        Extra.GHOST -> "a dark ghostly shadow behind"
        Extra.BIRD -> "with a small cute bird"
    }

    private fun shot(s: Shot) = when (s) {
        Shot.WIDE -> "wide shot, full body"
        Shot.MEDIUM -> "medium shot"
        Shot.CLOSE -> "close-up portrait"
    }

    /** Sentences that only talk to the viewer ("like and subscribe") get a cheerful wave. */
    private val outro = Regex("(?i)\\b(subscribe|like and share|follow for more|comment below)\\b|सब्सक्राइब|लाइक")

    /**
     * One description per beat. [english] is the sentence text when the script is English
     * (or the English sentence of the same story), else null. [short] keeps the most important words
     * first for the on-phone model, which only reads about 75 words-pieces.
     */
    fun build(beat: Beat, hero: Look, english: String?, short: Boolean): String {
        val talkToViewer = english?.let { outro.containsMatchIn(it) } == true || outro.containsMatchIn(beat.scene.text)
        val sentence = english
            ?.replace(Regex("[\"“”‘’]"), "")
            ?.replace(Regex("(?i)\\b(once upon a time|suddenly|at last|finally|then|soon|but)\\b,?"), "")
            ?.trim()?.trimEnd('.', '!', '?')
            .takeUnless { talkToViewer }
        val who = buildList {
            add(hero.description)
            if (talkToViewer) add("smiling and waving at the viewer") else {
                feeling(beat.emotion).takeIf { it.isNotEmpty() }?.let(::add)
                doing(beat.action).takeIf { it.isNotEmpty() }?.let(::add)
            }
        }.joinToString(", ")
        val where = listOf(place(beat.setting), time(beat.time), weather(beat.weather), extra(beat.extra))
            .filter { it.isNotEmpty() }.joinToString(", ")
        val thing = beat.prop?.name?.takeIf { beat.action != Action.PHONE }?.let { "a $it" } ?: ""
        val parts = if (short)
            listOf(SHORT_STYLE, sentence ?: "", where, who, thing, shot(beat.shot))
        else
            listOf(STYLE, "vertical 9:16 frame", shot(beat.shot), "scene: ${sentence ?: "a moment of the story"}",
                "main character (keep exactly the same in every scene): $who", "setting: $where", thing,
                "family-friendly, modest clothing, no text, no speech bubbles, no watermark")
        return parts.filter { it.isNotBlank() }.joinToString(", ")
    }
}
