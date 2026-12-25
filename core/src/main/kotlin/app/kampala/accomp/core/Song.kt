package app.kampala.accomp.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlin.math.floor

/** 곡 파일(format 1, 마디 묶음 measures 또는 목록 셋). 형식 기준: 맥 저장소 skills/score-to-song/SKILL.md. 맥 Song.swift와 같은 필드·규칙. */
@Serializable
data class Song(
    val format: Int,
    val title: String,
    val subtitle: String? = null,
    val source: String? = null,
    val key: String,
    val tempo: Double,
    val transpose: Int,
    val sections: List<Section>,
    val bars: List<String>,
    val order: List<List<Int>>,
    val introBars: List<Int>? = null,
    val introOn: Boolean? = null,
    val melody: List<String>? = null,
    val melodyOn: Boolean? = null,
    /** 마디마다 악보 그림 속 칸 [x0, y0, x1, y1] (그림 크기 대비 0~1) */
    val barBoxes: List<List<Double>>? = null,
    /** 길게 눌러 시작할 수 있는 지점(사용자가 곡 파일에 적은 것만) */
    val cues: List<Cue>? = null,
    /** 페르마타(늘임표)가 붙은 박. 동작은 Fermata.kt */
    val fermatas: List<Fermata>? = null,
) {
    @Serializable
    data class Section(val name: String, val start: Int)

    @Serializable
    data class Cue(
        val bar: Int,          // 앱의 마디 번호
        val beat: Int? = null, // 1부터. 없으면 그 마디 멜로디의 "마지막 쉼표 다음 음"이 든 박
        val name: String? = null,
    )

    /** 그 마디의 시작 지점(없으면 null) */
    fun cue(atBar: Int): Cue? = cues?.firstOrNull { it.bar == atBar }

    /** 시작 지점의 시작 박(0부터). beat가 있으면 그대로, 없으면 멜로디의 마지막 쉼표 다음 음이 든 박 */
    fun startBeat(cue: Cue): Int {
        val beats = bar(cue.bar).beats
        cue.beat?.let { return minOf(maxOf(it - 1, 0), beats - 1) }
        val melody = melody ?: return 0
        if (cue.bar > melody.size) return 0
        var pos = 0.0
        var afterRest: Double? = null
        var sawRest = false
        for (token in words(melody[cue.bar - 1])) {
            val (pitch, len, _) = MelodyNote.parse(token) ?: continue
            if (pitch == null) { sawRest = true; afterRest = null } else if (sawRest && afterRest == null) afterRest = pos
            pos += len
        }
        return minOf(floor(afterRest ?: 0.0).toInt(), beats - 1)
    }

    /**
     * 시작 지점에서 건너뛸 박 수: 그 마디의 from 박(0부터)에서 멜로디가 쉬고 있으면 다음 음이 나올 때까지의 길이.
     * 그 자리에 음이 울리고 있거나, 뒤에 음이 없거나, 멜로디가 없으면 0 (예: "r:8 D4:8 …"의 1박 → 0.5). 맥 Song.leadingRest
     */
    fun leadingRest(bar: Int, from: Double): Double {
        val notes = melodyNotes(bar)
        if (notes.any { it.start <= from + 1e-9 && from < it.end - 1e-9 }) return 0.0
        val next = notes.firstOrNull { it.start >= from - 1e-9 } ?: return 0.0
        return next.start - from
    }

    /** 시작 지점으로 넘어가기 전 마디에서 잘라 낼 박 수: 마지막 음이 끝난 뒤 마디 끝까지의 쉼표(예: "G4:2. r:4" → 1). 맥 Song.trailingRest */
    fun trailingRest(bar: Int): Double {
        val last = melodyNotes(bar).lastOrNull() ?: return 0.0
        return maxOf(0.0, bar(bar).beats - last.end)
    }

    /** 마디 번호(1부터)의 박 수와 코드 구간. */
    fun bar(number: Int): Bar = Bar.parse(bars[number - 1])

    /** 마디 번호의 멜로디 음들. 마디 안의 붙임줄은 합치고, 마지막 음이 다음 마디로 이어지면 tieOut. */
    fun melodyNotes(number: Int): List<MelodyNote> {
        val melody = melody ?: return emptyList()
        if (number > melody.size) return emptyList()
        val out = mutableListOf<MelodyNote>()
        var pos = 0.0
        var tiePending = false
        for (token in words(melody[number - 1])) {
            val (pitch, beats, tie) = MelodyNote.parse(token) ?: continue
            if (pitch != null) {
                val last = out.lastOrNull()
                if (tiePending && last != null && last.pitch == pitch && last.end == pos) {
                    out[out.lastIndex] = last.copy(length = last.length + beats)
                } else {
                    out += MelodyNote(pitch, pos, beats)
                }
                out[out.lastIndex] = out.last().copy(tieOut = tie)
            }
            tiePending = tie
            pos += beats
        }
        return out
    }

    /** 곡의 박자 = 가장 많은 마디 박 수 */
    val meter: Int
        get() = bars.indices.groupingBy { bar(it + 1).beats }.eachCount().entries
            .maxWithOrNull(compareBy({ it.value }, { it.key }))?.key ?: 4

    /**
     * 그 마디부터 시작할 때 셀 카운트인 박 수: 박자만큼. 못갖춘마디는 남은 박만(4/4에서 1박짜리 첫 마디면 3).
     * 못갖춘마디 = 첫 마디, 또는 바로 앞 마디와 합쳐 한 마디가 되는 짧은 마디(중간에 2/4로 바뀐 마디는 아님)
     */
    fun countInBeats(number: Int): Int {
        val n = bar(number).beats
        val m = meter
        if (n < m && (number == 1 || bar(number - 1).beats + n == m)) return m - n
        return maxOf(n, m)
    }

    /** 연주나 화면 표시 중에 앱이 멈출 수 있는 내용을 열 때 걸러 이유를 알림(자세한 검사는 check_song.py) */
    private fun validated(): Song {
        fun fail(why: String): Nothing = throw IllegalArgumentException(why)
        val n = bars.size
        fun inRange(r: List<Int>) = r.size == 2 && 1 <= r[0] && r[0] <= r[1] && r[1] <= n
        if (n == 0) fail("마디가 없습니다.")
        bars.indexOfFirst { words(it).isEmpty() }.let { if (it >= 0) fail("${it + 1}마디가 비어 있습니다.") }
        if (order.isEmpty()) fail("연주 순서(order)가 비어 있습니다.")
        order.firstOrNull { !inRange(it) }?.let { fail("연주 순서(order)의 ${it}가 맞지 않습니다. 곡은 1~${n}마디입니다.") }
        introBars?.let { if (!inRange(it)) fail("인트로(introBars) ${it}가 맞지 않습니다. 곡은 1~${n}마디입니다.") }
        val starts = sections.map { it.start }
        if (starts.any { it !in 1..n } || starts.zipWithNext().any { (a, b) -> a >= b })
            fail("구간(sections) 시작 마디 ${starts}가 순서대로가 아니거나 1~${n}마디를 벗어납니다.")
        barBoxes?.indexOfFirst { it.size != 4 }?.let { if (it >= 0) fail("${it + 1}마디 칸(box)은 숫자 4개여야 합니다.") }
        if (tempo !in 20.0..300.0) fail("템포 ${tempo}가 20~300을 벗어납니다.")
        cues?.firstOrNull { it.bar !in 1..n }?.let { fail("시작 지점(cues)의 ${it.bar}마디가 없습니다. 곡은 1~${n}마디입니다.") }
        return this
    }

    /** 기본 연주 순서를 마디 번호 목록으로 펼친다. */
    val playOrder: List<Int> get() = order.flatMap { (it[0]..it[1]).toList() }

    /** 그 마디가 속한 구간 이름. */
    fun sectionName(ofBar: Int): String = sections.lastOrNull { it.start <= ofBar }?.name ?: ""

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        /**
         * 곡 파일 읽기(맥 Song.decode와 같은 규칙). 두 형식을 받는다.
         * - 마디 묶음: "measures": [{ "n": 1, "bar": "A . . .", "melody": "…", "box": [x0, y0, x1, y1] }, …]
         *   n은 화면 칸 번호, 1부터 빠짐없이 차례대로여야 함. 읽을 때 bars·melody·barBoxes로 풂
         * - 목록 셋: "bars", "melody", "barBoxes"
         */
        fun parse(text: String): Song {
            val obj = json.parseToJsonElement(text).jsonObject
            val measures = obj["measures"] as? JsonArray ?: return json.decodeFromJsonElement(serializer(), obj).validated()
            val ms = measures.map { it.jsonObject }
            ms.forEachIndexed { i, m ->
                val n = (m["n"] as? JsonPrimitive)?.intOrNull
                if (n != i + 1) throw IllegalArgumentException(
                    "곡 파일 measures의 ${i + 1}번째 마디 번호(n)가 ${i + 1}가 아니라 ${m["n"] ?: "없음"}입니다. n은 1부터 빠짐없이 차례대로 적어야 합니다.")
            }
            fun str(m: JsonObject, k: String) = (m[k] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: ""
            val out = obj.toMutableMap()
            out.remove("measures")
            out["bars"] = JsonArray(ms.map { JsonPrimitive(str(it, "bar")) })
            val melody = ms.map { str(it, "melody") }
            if (melody.any { it.isNotEmpty() }) out["melody"] = JsonArray(melody.map(::JsonPrimitive)) // 전부 비면 멜로디 없는 곡
            val boxes = ms.mapNotNull { it["box"] as? JsonArray }
            if (boxes.size == ms.size) out["barBoxes"] = JsonArray(boxes)                              // 하나라도 없으면 마디 칸 목록 화면
            return json.decodeFromJsonElement(serializer(), JsonObject(out)).validated()
        }

        /**
         * 사용자가 바꾼 값 하나(tempo·transpose·introOn)만 바꾼 글을 돌려준다. 다른 값은 파일에 적힌 그대로 둠(다른 곳에서 고쳤을 수 있음).
         * 맥 Song.save와 같은 치환. 파일 읽기·쓰기는 앱(저장소 접근 방식)이 맡는다.
         */
        fun withValue(text: String, key: String, value: String): String {
            val found = Regex("\"$key\"\\s*:\\s*(-?[0-9.]+|true|false)").find(text)
            val brace = text.indexOf('{')
            val out = when {
                found != null -> text.replaceRange(found.range, "\"$key\": $value")
                brace >= 0 -> text.substring(0, brace + 1) + "\n  \"$key\": $value," + text.substring(brace + 1) // 없던 항목은 맨 앞에
                else -> text
            }
            parse(out) // 잘못된 파일을 쓰지 않게 먼저 읽어 봄
            return out
        }
    }
}

/** Swift split(separator: " ")처럼 빈 칸은 버리고 나눔 */
fun words(s: String): List<String> = s.split(' ').filter { it.isNotEmpty() }

/** 멜로디 음 하나(쉼표는 담지 않음). 시간은 마디 안의 박 단위. */
data class MelodyNote(
    val pitch: Int,      // MIDI 음 번호
    val start: Double,
    val length: Double,
    val tieOut: Boolean = false, // 다음 마디 첫 음으로 이어짐
) {
    val end: Double get() = start + length

    data class Parsed(val pitch: Int?, val beats: Double, val tie: Boolean)

    companion object {
        /** "C#4:8.~" → (61, 0.75, true), "r:4" → (null, 1, false) */
        fun parse(token: String): Parsed? {
            val parts = token.split(":", limit = 2)
            if (parts.size != 2) return null
            var dur = parts[1]
            val tie = dur.endsWith("~"); if (tie) dur = dur.dropLast(1)
            val triplet = dur.endsWith("t"); if (triplet) dur = dur.dropLast(1)
            val dotted = dur.endsWith("."); if (dotted) dur = dur.dropLast(1)
            val den = dur.toDoubleOrNull() ?: return null
            if (!(den > 0)) return null
            val beats = 4 / den * (if (dotted) 1.5 else 1.0) * (if (triplet) 2.0 / 3 else 1.0)
            if (parts[0] == "r") return Parsed(null, beats, tie)
            val octave = parts[0].lastOrNull()?.digitToIntOrNull() ?: return null
            val (pc, rest) = Chord.note(parts[0].dropLast(1)) ?: return null
            if (rest.isNotEmpty()) return null
            // B#·Cb처럼 옥타브 경계를 넘는 표기는 쓰지 않음
            return Parsed((octave + 1) * 12 + pc, beats, tie)
        }
    }
}

/** 마디 하나: 박 수와 코드 구간 목록. */
data class Bar(val beats: Int, val segments: List<Segment>) {
    data class Segment(val startBeat: Int, val beats: Int, val chord: Chord)

    companion object {
        /** "A . E/G# F#m7" → 4박, [A 0~2, E/G# 2~3, F#m7 3~4] */
        fun parse(text: String): Bar {
            val cells = words(text)
            val starts = mutableListOf<Pair<Int, Chord>>()
            for ((i, cell) in cells.withIndex()) {
                if (cell == ".") continue
                val chord = Chord.parse(cell) ?: continue
                starts += i to chord
            }
            val segments = starts.mapIndexed { i, (start, chord) ->
                val end = if (i + 1 < starts.size) starts[i + 1].first else cells.size
                Segment(start, end - start, chord)
            }
            return Bar(cells.size, segments)
        }
    }
}
