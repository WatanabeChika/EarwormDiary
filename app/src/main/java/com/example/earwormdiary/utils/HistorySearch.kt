package com.example.earwormdiary.utils

import android.content.Context
import java.text.Normalizer
import java.util.Locale

/** An offline index; readings are loaded once, never fetched from a music service. */
class HistorySearch(private val hanReadings: Map<Char, String>) {
    fun terms(title: String, artist: String): List<String> = listOf(title, artist).flatMap { value ->
        // Bounded alternatives cover common polyphonic names without exploding the index.
        var alternatives = listOf(emptyMap<Char, String>())
        value.toSet().forEach { char ->
            alternateHanReadings[char]?.let { readings ->
                alternatives = (alternatives + alternatives.flatMap { overrides ->
                    readings.map { overrides + (char to it) }
                }).distinct().take(32)
            }
        }
        listOf(normalize(value)) + alternatives.flatMap { overrides ->
            val romanized = romanize(value, overrides)
            listOf(normalize(romanized), romanized.split(' ')
                .filter { it.isNotEmpty() }.joinToString("") { it.first().toString() })
                .flatMap { listOf(it, phoneticKey(it)) }
        }
    }.distinct()

    fun matches(terms: List<String>, query: String): Boolean {
        return matcher(query)(terms)
    }

    fun matcher(query: String): (List<String>) -> Boolean {
        val tokens = query.trim().split(Regex("\\s+")).map(::normalize).filter { it.isNotEmpty() }
            .map { it to phoneticKey(it) }
        return { terms -> tokens.all { (token, phonetic) -> terms.any { it.contains(token) || it.contains(phonetic) } } }
    }

    private fun romanize(value: String, overrides: Map<Char, String>): String {
        val kana = buildString {
            Normalizer.normalize(value, Normalizer.Form.NFKC).forEach { char ->
                append(if (char in '\u30A1'..'\u30F6') (char.code - 0x60).toChar() else char)
            }
        }
        return buildString {
            var index = 0
            var doubleNext = false
            while (index < kana.length) {
                val char = kana[index]
                if (char == 'っ') {
                    doubleNext = true
                    index++
                    continue
                }
                if (char == 'ー') {
                    lastOrNull { it in "aeiou" }?.let(::append)
                    index++
                    continue
                }
                val pair = kana.substring(index, (index + 2).coerceAtMost(kana.length))
                val reading = kanaPairs[pair] ?: kanaReadings[char]
                if (reading != null) {
                    if (doubleNext && reading.first() !in "aeioun") {
                        append(if (reading.startsWith("ch")) 't' else reading.first())
                    }
                    append(reading)
                    doubleNext = false
                    index += if (kanaPairs.containsKey(pair)) 2 else 1
                } else {
                    (overrides[char] ?: hanReadings[char])?.let { append(' ').append(it).append(' ') } ?: append(char)
                    doubleNext = false
                    index++
                }
            }
        }
    }

    companion object {
        fun load(context: Context): HistorySearch {
            val readings = context.assets.open("search/han_readings.tsv").bufferedReader().useLines { lines ->
                lines.filter { !it.startsWith('#') }.mapNotNull { line ->
                    val parts = line.split('\t', limit = 2)
                    if (parts.size == 2) parts[0].toInt(16).toChar() to parts[1] else null
                }.toMap()
            }
            return HistorySearch(readings)
        }

        internal fun normalize(value: String): String = Normalizer
            .normalize(value, Normalizer.Form.NFKD)
            .lowercase(Locale.ROOT)
            .filter { Character.getType(it) != Character.NON_SPACING_MARK.toInt() && it.isLetterOrDigit() }

        // Accept common Kunrei/Hepburn variants and omitted long vowels as well as literal romaji.
        private fun phoneticKey(value: String): String = value
            .replace("shi", "si").replace("chi", "ti").replace("tsu", "tu")
            .replace("fu", "hu").replace("ji", "zi")
            .replace("ou", "o").replace(Regex("([aeiou])\\1+"), "$1")

        private val alternateHanReadings = mapOf(
            '乐' to listOf("yue"), '樂' to listOf("yue"), '重' to listOf("chong"),
            '单' to listOf("shan", "chan"), '單' to listOf("shan", "chan"),
            '曾' to listOf("zeng", "ceng"), '长' to listOf("zhang", "chang"),
            '長' to listOf("zhang", "chang"), '行' to listOf("hang", "xing"),
            '藏' to listOf("zang", "cang"), '朴' to listOf("piao", "pu"),
            '都' to listOf("du", "dou"), '翟' to listOf("zhai", "di"),
            '仇' to listOf("qiu", "chou"), '解' to listOf("xie", "jie"),
            '区' to listOf("ou", "qu"), '區' to listOf("ou", "qu"),
            '柏' to listOf("bo", "bai"), '薄' to listOf("bo", "bao"),
            '宿' to listOf("xiu", "su"), '厦' to listOf("xia", "sha")
        )

        private val kanaReadings = (
            "ぁ:a あ:a ぃ:i い:i ぅ:u う:u ぇ:e え:e ぉ:o お:o " +
            "か:ka き:ki く:ku け:ke こ:ko が:ga ぎ:gi ぐ:gu げ:ge ご:go " +
            "さ:sa し:shi す:su せ:se そ:so ざ:za じ:ji ず:zu ぜ:ze ぞ:zo " +
            "た:ta ち:chi つ:tsu て:te と:to だ:da ぢ:ji づ:zu で:de ど:do " +
            "な:na に:ni ぬ:nu ね:ne の:no は:ha ひ:hi ふ:fu へ:he ほ:ho " +
            "ば:ba び:bi ぶ:bu べ:be ぼ:bo ぱ:pa ぴ:pi ぷ:pu ぺ:pe ぽ:po " +
            "ま:ma み:mi む:mu め:me も:mo ゃ:ya や:ya ゅ:yu ゆ:yu ょ:yo よ:yo " +
            "ら:ra り:ri る:ru れ:re ろ:ro ゎ:wa わ:wa ゐ:wi ゑ:we を:wo ん:n ゔ:vu ゕ:ka ゖ:ke"
        ).split(' ').associate { it.substringBefore(':').first() to it.substringAfter(':') }

        private val kanaPairs = buildMap {
            mapOf('き' to "ky", 'ぎ' to "gy", 'し' to "sh", 'じ' to "j", 'ち' to "ch",
                'ぢ' to "j", 'に' to "ny", 'ひ' to "hy", 'び' to "by", 'ぴ' to "py",
                'み' to "my", 'り' to "ry").forEach { (base, stem) ->
                mapOf('ゃ' to "a", 'ゅ' to "u", 'ょ' to "o").forEach { (small, vowel) ->
                    put("$base$small", stem + vowel)
                }
            }
            putAll(mapOf("ふぁ" to "fa", "ふぃ" to "fi", "ふぇ" to "fe", "ふぉ" to "fo",
                "てぃ" to "ti", "でぃ" to "di", "とぅ" to "tu", "どぅ" to "du",
                "しぇ" to "she", "じぇ" to "je", "ちぇ" to "che", "うぃ" to "wi",
                "うぇ" to "we", "うぉ" to "wo", "ゔぁ" to "va", "ゔぃ" to "vi",
                "ゔぇ" to "ve", "ゔぉ" to "vo"))
        }
    }
}
