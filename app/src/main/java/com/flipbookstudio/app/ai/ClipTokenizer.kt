package com.flipbookstudio.app.ai

import java.io.File

/**
 * The CLIP byte-pair tokenizer used by Stable Diffusion 1.5, for plain English prompts.
 * Reads vocab.json and merges.txt; gives 77 token ids padded with the end token.
 */
class ClipTokenizer(vocabFile: File, mergesFile: File) {
    private val vocab: Map<String, Int> = parseVocab(vocabFile.readText())
    private val ranks: Map<String, Int> = HashMap<String, Int>().also { m ->
        mergesFile.readLines().drop(1).filter { it.isNotBlank() }.forEachIndexed { i, l -> m[l.trim()] = i }
    }
    private val pattern = Regex("""<\|startoftext\|>|<\|endoftext\|>|'s|'t|'re|'ve|'m|'ll|'d|[a-zA-Z]+|[0-9]|[^\sa-zA-Z0-9]+""")
    private val cache = HashMap<String, List<String>>()

    companion object {
        const val BOS = 49406
        const val EOS = 49407
        const val LENGTH = 77

        /** Minimal parser for a flat JSON object of string → int. */
        fun parseVocab(json: String): Map<String, Int> {
            val out = HashMap<String, Int>(60000)
            var i = json.indexOf('{') + 1
            val sb = StringBuilder()
            while (i < json.length) {
                while (i < json.length && json[i] != '"' && json[i] != '}') i++
                if (i >= json.length || json[i] == '}') break
                i++
                sb.setLength(0)
                while (json[i] != '"') {
                    var ch = json[i]
                    if (ch == '\\') {
                        i++
                        ch = json[i]
                        when (ch) {
                            'n' -> sb.append('\n'); 't' -> sb.append('\t'); 'r' -> sb.append('\r')
                            'b' -> sb.append('\b'); 'f' -> sb.append('\u000C')
                            'u' -> { sb.append(json.substring(i + 1, i + 5).toInt(16).toChar()); i += 4 }
                            else -> sb.append(ch)
                        }
                    } else sb.append(ch)
                    i++
                }
                i++
                while (json[i] == ':' || json[i].isWhitespace()) i++
                val start = i
                while (i < json.length && (json[i].isDigit() || json[i] == '-')) i++
                out[sb.toString()] = json.substring(start, i).toInt()
            }
            return out
        }
    }

    private fun bpe(token: String): List<String> {
        cache[token]?.let { return it }
        var word = token.dropLast(1).map { it.toString() } + (token.last() + "</w>")
        while (word.size > 1) {
            var best = -1; var bestRank = Int.MAX_VALUE
            for (k in 0 until word.size - 1) {
                val r = ranks[word[k] + " " + word[k + 1]] ?: continue
                if (r < bestRank) { bestRank = r; best = k }
            }
            if (best < 0) break
            val a = word[best]; val b = word[best + 1]
            val merged = ArrayList<String>(word.size)
            var k = 0
            while (k < word.size) {
                if (k < word.size - 1 && word[k] == a && word[k + 1] == b) { merged += a + b; k += 2 } else { merged += word[k]; k++ }
            }
            word = merged
        }
        cache[token] = word
        return word
    }

    fun encode(text: String): IntArray {
        // the model only understands plain English text; anything else is dropped
        val clean = text.lowercase().replace(Regex("[^\\x20-\\x7E]"), " ").replace(Regex("\\s+"), " ").trim()
        val ids = ArrayList<Int>()
        ids += BOS
        for (m in pattern.findAll(clean)) {
            for (piece in bpe(m.value)) ids += vocab[piece] ?: continue
            if (ids.size >= LENGTH - 1) break
        }
        while (ids.size > LENGTH - 1) ids.removeAt(ids.size - 1)
        ids += EOS
        while (ids.size < LENGTH) ids += EOS
        return ids.toIntArray()
    }
}
