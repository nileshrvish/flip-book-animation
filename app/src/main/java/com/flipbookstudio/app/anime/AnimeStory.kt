package com.flipbookstudio.app.anime

import com.flipbookstudio.app.Doodle
import com.flipbookstudio.app.Doodles
import com.flipbookstudio.app.Scene
import java.text.Normalizer

enum class Setting { MEADOW, STATION, CITY, ROOM, FOREST, SKY, SEA, MOUNTAIN, SCHOOL }
enum class TimeOfDay { DAY, EVENING, NIGHT }
enum class Weather { CLEAR, RAIN, FOG }
enum class Emotion { NEUTRAL, HAPPY, SAD, SCARED, SURPRISED, ANGRY, SLEEPY, THINKING, LOVE }
enum class Action { IDLE, WALK, RUN, WAVE, PHONE, POINT, JUMP, SIT, SLEEP, THINK, LOOK_AROUND, FLY }
enum class Shot { WIDE, MEDIUM, CLOSE }
enum class Extra { NONE, FRIEND, GHOST, BIRD }

/** Everything the renderer needs to draw one sentence. */
class Beat(
    val scene: Scene,
    val setting: Setting,
    val time: TimeOfDay,
    val weather: Weather,
    val emotion: Emotion,
    val action: Action,
    val shot: Shot,
    val extra: Extra,
    /** An object from the sentence shown floating next to the character (or held, for a phone). */
    val prop: Doodle?,
    val sudden: Boolean,
    val vibrate: Boolean,
    /** +1 or -1: which way the camera drifts. */
    val panDir: Int,
)

/**
 * Reads the story and decides, sentence by sentence, where it happens, the time of day,
 * the weather, how the hero feels and what they do, the camera shot and extra effects.
 * Places, time and weather carry over to the next sentences until the story changes them.
 */
object StoryPlanner {

    private fun n(s: String) = Normalizer.normalize(s.lowercase(), Normalizer.Form.NFC)

    private fun words(vararg w: String) = w.map { n(it) }

    private val settingWords: List<Pair<Setting, List<String>>> = listOf(
        Setting.STATION to words("station", "railway", "train", "trains", "platform", "metro", "track", "tracks",
            "स्टेशन", "ट्रेन", "रेल", "प्लेटफॉर्म", "प्लेटफार्म"),
        Setting.SCHOOL to words("school", "class", "classroom", "teacher", "exam", "college", "homework",
            "स्कूल", "कक्षा", "क्लास", "टीचर", "कॉलेज", "परीक्षा"),
        Setting.ROOM to words("room", "bed", "bedroom", "home", "house", "inside", "kitchen", "office", "door", "window",
            "कमरा", "कमरे", "घर", "बिस्तर", "दरवाज़ा", "दरवाजा", "खिड़की", "ऑफिस"),
        Setting.CITY to words("city", "street", "streets", "road", "market", "traffic", "building", "town", "shop", "car", "bus",
            "शहर", "सड़क", "बाजार", "बाज़ार", "गली", "दुकान", "गाड़ी"),
        Setting.FOREST to words("forest", "jungle", "woods", "tree", "trees", "park", "garden",
            "जंगल", "पेड़", "बगीचा", "पार्क"),
        Setting.SEA to words("sea", "ocean", "beach", "river", "lake", "boat", "ship", "island", "waves", "shore",
            "समुद्र", "समंदर", "नदी", "झील", "किनारे", "नाव"),
        Setting.MOUNTAIN to words("mountain", "mountains", "hill", "hills", "climb", "climbed", "peak", "valley",
            "पहाड़", "पर्वत", "पहाड़ी", "घाटी"),
        Setting.SKY to words("sky", "fly", "flew", "flying", "cloud", "clouds", "space", "heaven",
            "आसमान", "उड़", "बादल", "अंतरिक्ष"),
        Setting.MEADOW to words("field", "meadow", "village", "grass", "farm", "outside",
            "मैदान", "गाँव", "गांव", "खेत"),
    )

    private val nightWords = words("night", "midnight", "dark", "darkness", "moon", "tonight", "stars",
        "रात", "आधी", "अंधेरा", "अँधेरा", "चाँद", "चांद", "तारे")
    private val eveningWords = words("evening", "sunset", "dusk", "शाम", "सूर्यास्त")
    private val dayWords = words("morning", "day", "sunny", "sun", "noon", "afternoon", "sunrise", "today",
        "सुबह", "दिन", "दोपहर", "धूप", "सूरज")

    private val rainWords = words("rain", "raining", "rained", "storm", "thunder", "lightning", "बारिश", "तूफान", "तूफ़ान", "बरसात")
    private val fogWords = words("fog", "foggy", "mist", "misty", "कोहरा", "धुंध")
    private val clearWords = words("sun", "sunshine", "clear", "stopped", "rainbow", "सूरज", "धूप", "इंद्रधनुष")

    private val emotionWords: List<Pair<Emotion, List<String>>> = listOf(
        Emotion.SURPRISED to words("suddenly", "shocked", "shock", "surprise", "surprised", "unexpected", "scream", "screamed",
            "wow", "अचानक", "हैरान", "चौंक", "चीख"),
        Emotion.SCARED to words("scared", "afraid", "fear", "horror", "ghost", "creepy", "terrified", "shiver", "trembling",
            "nervous", "haunted", "abandoned", "डर", "भूत", "डरावना", "कांप", "काँप", "सुनसान", "वीरान"),
        Emotion.ANGRY to words("angry", "mad", "shouted", "furious", "yelled", "गुस्सा", "गुस्से", "चिल्ला"),
        Emotion.SAD to words("sad", "cry", "cried", "crying", "tears", "lonely", "alone", "miss", "missed", "lost",
            "दुखी", "दुःख", "रो", "आँसू", "आंसू", "अकेला", "अकेली", "उदास"),
        Emotion.LOVE to words("love", "loved", "heart", "kiss", "crush", "प्यार", "दिल", "प्रेम"),
        Emotion.SLEEPY to words("sleep", "slept", "sleepy", "tired", "yawn", "asleep", "नींद", "सो", "थक"),
        Emotion.THINKING to words("think", "thought", "wonder", "wondered", "idea", "remember", "remembered", "maybe",
            "why", "how", "सोच", "सोचा", "याद", "शायद", "क्यों", "कैसे"),
        Emotion.HAPPY to words("happy", "smile", "smiled", "smiling", "laugh", "laughed", "joy", "glad", "excited", "fun",
            "yay", "great", "win", "won", "hello", "welcome", "subscribe", "like",
            "खुश", "ख़ुश", "मुस्कुरा", "मुस्कुराई", "मुस्कुराया", "हँस", "हंस", "मज़ा", "मजा", "जीत", "नमस्ते", "स्वागत"),
    )

    private val actionWords: List<Pair<Action, List<String>>> = listOf(
        Action.PHONE to words("phone", "call", "called", "calling", "message", "text", "vibrated", "vibrating", "rang", "ring",
            "फोन", "फ़ोन", "कॉल", "मैसेज"),
        Action.RUN to words("run", "ran", "running", "rush", "rushed", "escape", "escaped", "chase", "hurry",
            "दौड़", "भाग", "भागा", "भागी"),
        Action.JUMP to words("jump", "jumped", "win", "won", "celebrate", "yay", "hooray", "bounced",
            "कूद", "जीत", "जीता"),
        Action.WAVE to words("hello", "hi", "bye", "goodbye", "wave", "waved", "welcome", "greet", "subscribe",
            "नमस्ते", "नमस्कार", "अलविदा", "सब्सक्राइब"),
        Action.SLEEP to words("=sleep", "sleeping", "slept", "asleep", "=sleeps", "सो", "सोया", "सोई", "नींद"),
        Action.SIT to words("sit", "sat", "sitting", "wait", "waited", "waiting", "bench", "seat",
            "बैठ", "बैठा", "बैठी", "इंतज़ार", "इंतजार"),
        Action.THINK to words("think", "thought", "wonder", "wondered", "remember", "remembered", "idea",
            "सोच", "सोचा", "याद"),
        Action.LOOK_AROUND to words("around", "behind", "turned", "nobody", "empty", "abandoned", "nothing", "noise", "sound",
            "पीछे", "मुड़", "सुनसान", "वीरान", "आवाज़", "आवाज"),
        Action.POINT to words("look", "looked", "saw", "see", "there", "pointed", "show", "showed", "watch", "found", "touch", "touched",
            "देख", "देखा", "देखी", "वहाँ", "वहां", "दिखा"),
        Action.WALK to words("walk", "walked", "walking", "go", "went", "came", "come", "enter", "entered", "left", "reached", "travel",
            "चल", "चला", "चली", "गया", "गई", "आया", "आई", "पहुँच", "पहुंच"),
    )

    private val ghostWords = words("ghost", "shadow", "figure", "stranger", "someone", "voice", "spirit", "monster", "whisper",
        "भूत", "साया", "परछाई", "कोई", "अजनबी", "आत्मा", "फुसफुस")
    private val birdWords = words("bird", "birds", "parrot", "sparrow", "चिड़िया", "चिड़ियाँ", "तोता", "पक्षी")
    private val friendWords = words("friend", "friends", "mother", "mom", "father", "dad", "sister", "brother", "teacher",
        "grandma", "grandpa", "girl", "boy", "woman", "man", "lady", "bird", "king", "queen",
        "दोस्त", "माँ", "मां", "पापा", "पिता", "बहन", "भाई", "टीचर", "दादी", "नानी", "दादा", "चिड़िया")

    private val maleWords = words("he", "him", "his", "man", "boy", "father", "king", "prince", "brother", "himself",
        "लड़का", "आदमी", "राजा", "था", "गया", "रहा", "बोला", "देखा")
    private val femaleWords = words("she", "her", "woman", "girl", "mother", "queen", "princess", "sister", "herself", "lady",
        "लड़की", "औरत", "रानी", "थी", "गई", "रही", "बोली", "देखी")

    /** Props that the scene already shows as scenery, so they are not shown again as an item. */
    private val sceneryProps = setOf("sun", "moon", "cloud", "tree", "house", "mountain", "globe", "car", "fish", "bird",
        // feelings and signs are shown on the character's face instead
        "sad", "smile", "check", "question", "arrow", "bubble", "person")

    fun tokens(text: String): List<String> =
        n(text).split(Regex("[\\s\\p{Punct}।॥“”‘’…–—]+")).filter { it.isNotEmpty() }

    private fun hit(tokens: List<String>, list: List<String>): Int =
        tokens.indexOfFirst { t ->
            list.any { k -> if (k.startsWith("=")) t == k.substring(1) else if (k.length <= 3) t == k else t.startsWith(k) }
        }

    private fun <T> firstOf(tokens: List<String>, table: List<Pair<T, List<String>>>): T? =
        table.firstOrNull { hit(tokens, it.second) >= 0 }?.first

    /** The place named first in the text; the open sky only when no other place is named. */
    private fun settingOf(tokens: List<String>): Setting? {
        val found = settingWords.map { it.first to hit(tokens, it.second) }.filter { it.second >= 0 }
        return found.filter { it.first != Setting.SKY }.minByOrNull { it.second }?.first ?: found.firstOrNull()?.first
    }

    /** "Suddenly" always wins; otherwise the feeling mentioned first. */
    private fun emotionOf(tokens: List<String>): Emotion {
        val found = emotionWords.map { it.first to hit(tokens, it.second) }.filter { it.second >= 0 }
        found.firstOrNull { it.first == Emotion.SURPRISED }?.let { return it.first }
        return found.minByOrNull { it.second }?.first ?: Emotion.NEUTRAL
    }

    /** "12:09 AM" style times in the text, as a time of day. */
    private fun clockTime(text: String): TimeOfDay? {
        val m = Regex("(\\d{1,2})(?::\\d{2})?\\s*([ap])\\.?\\s*m\\b", RegexOption.IGNORE_CASE).find(text) ?: return null
        val h = m.groupValues[1].toInt() % 12
        val pm = m.groupValues[2].lowercase() == "p"
        val hour24 = if (pm) h + 12 else h
        return when (hour24) {
            in 5..16 -> TimeOfDay.DAY
            in 17..19 -> TimeOfDay.EVENING
            else -> TimeOfDay.NIGHT
        }
    }

    private fun timeOf(text: String, tokens: List<String>): TimeOfDay? {
        clockTime(text)?.let { return it }
        val night = hit(tokens, nightWords); val eve = hit(tokens, eveningWords); val day = hit(tokens, dayWords)
        return listOf(TimeOfDay.NIGHT to night, TimeOfDay.EVENING to eve, TimeOfDay.DAY to day)
            .filter { it.second >= 0 }.minByOrNull { it.second }?.first
    }

    /** True when the story's hero reads as female. */
    fun heroIsFemale(script: String): Boolean {
        val t = tokens(script)
        val m = t.count { w -> maleWords.any { it == w } }
        val f = t.count { w -> femaleWords.any { it == w } }
        return f > m
    }

    fun plan(scenes: List<Scene>, script: String): List<Beat> {
        // Opening place and time: the first ones the story mentions anywhere.
        var setting = scenes.firstNotNullOfOrNull { settingOf(tokens(it.text)) } ?: Setting.MEADOW
        var time = scenes.firstNotNullOfOrNull { timeOf(it.text, tokens(it.text)) } ?: TimeOfDay.DAY
        var weather = Weather.CLEAR
        val beats = mutableListOf<Beat>()
        val shotCycle = listOf(Shot.MEDIUM, Shot.CLOSE, Shot.MEDIUM, Shot.WIDE)
        var cycle = 0
        var lastShot: Shot? = null

        for ((i, sc) in scenes.withIndex()) {
            val tk = tokens(sc.text)
            val newSetting = settingOf(tk)
            val settingChanged = newSetting != null && newSetting != setting
            if (newSetting != null) setting = newSetting
            timeOf(sc.text, tk)?.let { time = it }
            when {
                hit(tk, rainWords) >= 0 -> weather = Weather.RAIN
                hit(tk, fogWords) >= 0 -> weather = Weather.FOG
                hit(tk, clearWords) >= 0 -> weather = Weather.CLEAR
            }
            var emotion = emotionOf(tk)
            var action = firstOf(tk, actionWords) ?: Action.IDLE
            val flying = hit(tk, words("fly", "flew", "flying", "उड़", "उड़े", "उड़ी", "उड़ा", "उड़ते")) >= 0
            val canFly = action in setOf(Action.WALK, Action.RUN, Action.JUMP, Action.IDLE) ||
                (action == Action.SLEEP && !Backdrop.isIndoor(setting))
            if ((setting == Setting.SKY || flying) && canFly) action = Action.FLY
            val sudden = hit(tk, words("suddenly", "अचानक", "achanak")) >= 0
            val vibrate = hit(tk, words("vibrated", "vibrating", "vibrate", "rang", "ringing", "buzzed")) >= 0
            val extra = when {
                hit(tk, ghostWords) >= 0 -> Extra.GHOST
                hit(tk, birdWords) >= 0 -> Extra.BIRD
                hit(tk, friendWords) >= 0 && i > 0 -> Extra.FRIEND
                else -> Extra.NONE
            }
            if (extra == Extra.GHOST && emotion in setOf(Emotion.NEUTRAL, Emotion.HAPPY, Emotion.THINKING)) emotion = Emotion.SCARED
            if (action == Action.SLEEP && emotion == Emotion.NEUTRAL) emotion = Emotion.SLEEPY
            val shot = when {
                i == 0 || settingChanged -> Shot.WIDE
                extra != Extra.NONE && beats.lastOrNull()?.extra != extra -> Shot.WIDE
                sudden || emotion in setOf(Emotion.SCARED, Emotion.SURPRISED, Emotion.LOVE, Emotion.SAD) -> Shot.CLOSE
                action in setOf(Action.WALK, Action.RUN, Action.JUMP, Action.FLY) || extra != Extra.NONE -> Shot.WIDE
                else -> {
                    var s = shotCycle[cycle++ % shotCycle.size]
                    if (s == lastShot) s = shotCycle[cycle++ % shotCycle.size]
                    s
                }
            }
            val prop = Doodles.strong(sc.text).firstOrNull { it.name !in sceneryProps }
            beats += Beat(sc, setting, time, weather, emotion, action, shot, extra, prop, sudden, vibrate,
                if (i % 2 == 0) 1 else -1)
            lastShot = shot
        }
        return beats
    }
}
