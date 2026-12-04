package com.flipbookstudio.app

import org.junit.Test

class ScriptCheckTest {
    @Test
    fun check() {
        val en = """Once upon a time, a little red ball named Golu lived in a cozy house.
Every night, Golu looked at the moon and wished to touch it.
Then a tiny bird landed on his window.
Hold on tight, we are going to the stars!
They flew over a tall mountain and a sleepy blue river.
Suddenly, a big grey cloud came and rain began to fall.
Golu felt sad and wanted to go back home.
But the brave bird smiled and said, never give up.
Soon the sun came out and the sky became bright again.
At last, Golu touched the big round moon!
The moon gave him a tiny silver star as a gift.
Golu flew back home and slept with a happy heart.
Remember, if you believe in yourself, you can win anything!
Like and subscribe for more magical stories!"""
        val hi = """बहुत समय पहले, गोलू नाम की एक छोटी लाल गेंद एक प्यारे से घर में रहती थी।
हर रात गोलू चाँद को देखता और उसे छूने का सपना देखता।
फिर एक दिन, एक नन्ही चिड़िया उसकी खिड़की पर आकर बैठी।
चिड़िया बोली, कसकर पकड़ो, अब हम तारे छूने चलेंगे!
वे एक ऊँचे पहाड़ और एक नींद भरी नदी के ऊपर से उड़े।
अचानक एक बड़ा काला बादल आया और बारिश होने लगी।
गोलू डर गया और दुखी होकर घर लौटना चाहता था।
लेकिन बहादुर चिड़िया मुस्कुराई और बोली, हिम्मत मत हारो।
तभी सूरज निकला और आसमान फिर से चमक उठा।
आखिरकार, गोलू ने गोल-मटोल चाँद को छू लिया!
चाँद ने उसे तोहफे में एक छोटा सा चमकता तारा दिया।
गोलू खुश दिल के साथ घर लौट आया और मीठी नींद सो गया।
अगर खुद पर भरोसा हो, तो जीत तुम्हारी है!
ऐसी और जादुई कहानियों के लिए लाइक और सब्सक्राइब करें!"""
        for (script in listOf(en, hi)) {
            val s = AutoDirector.splitScript(script)
            val d = Doodles.pickFor(s)
            s.indices.forEach { println("PICK ${it + 1}. ${d[it].name.padEnd(9)} | ${s[it]}") }
            println("PICK ---- ${s.size} pages, ${script.length} chars")
            val scenes = AutoDirector.buildScenes(s, s.indices.map { it * 3.0 }, s.map { 2.5 })
            com.flipbookstudio.app.anime.StoryPlanner.plan(scenes, script).forEachIndexed { i, b ->
                println("PLAN ${i + 1}. ${b.setting} ${b.time} ${b.weather} ${b.emotion} ${b.action} ${b.shot} ${b.extra} ${b.prop?.name}")
            }
        }
    }
}
