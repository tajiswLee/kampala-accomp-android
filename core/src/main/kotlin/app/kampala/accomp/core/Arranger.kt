package app.kampala.accomp.core

import kotlin.math.abs

/** 음 하나. 시간은 마디 안의 박 단위. note·velocity는 0~255(맥 UInt8과 같게 자름) */
data class NoteEvent(
    val part: Part,
    val note: Int,
    val velocity: Int,
    val start: Double,
    val length: Double,
    /** false면 누르지 않음(앞 마디에서 붙임줄로 이어진 음) */
    val attack: Boolean = true,
    /** false면 떼지 않음(다음 마디로 붙임줄로 이어짐) */
    val release: Boolean = true,
) {
    enum class Part { PIANO, BASS, PAD, MELODY, DRUMS }
}

/** 반주 세기(Q11). 다음 마디부터 적용 */
enum class Dynamics(val label: String) {
    SOFT("소프트 · 길게, 베이스 쉼"), NORMAL("보통 · 기본 반주"), FULL("풀 · 매 박, 세게");
}

private fun clampByte(v: Int) = v.coerceIn(0, 255)

/**
 * 발라드 반주. 맥 Arranger.swift와 같은 음을 만든다(기준 음 목록 시험으로 확인).
 * - 보통: 피아노 왼손 근음·5도·옥타브 8분음 펼침, 오른손 화음 2박마다, 베이스 근음, 패드
 * - 소프트: 피아노 화음을 코드 길이만큼 길게, 왼손 근음 한 번, 베이스 쉼, 패드 조금 크게
 * - 풀: 오른손 화음 매 박, 베이스 4박 마지막 8분에 옥타브 위로 밀어 줌, 모두 세게
 * 오른손 화음은 앞 화음에서 가장 가깝게 이어지는 자리(보이스 리딩)라 연주 순서대로 한 마디씩 부른다.
 */
class Arranger {
    /** 직전 오른손 화음(MIDI 음 번호, 낮은 음부터) */
    var voicing: List<Int> = emptyList()
        private set
    /** 앞 마디에서 붙임줄로 이어져 아직 울리고 있는 멜로디 음 */
    var heldMelody: Int? = null
        private set

    fun notes(bar: Bar, transpose: Int, dynamics: Dynamics = Dynamics.NORMAL): List<NoteEvent> {
        val out = mutableListOf<NoteEvent>()
        val lift = intArrayOf(-14, 0, 14)[dynamics.ordinal]
        fun add(part: NoteEvent.Part, note: Int, velocity: Int, start: Double, length: Double) {
            out += NoteEvent(part, note, clampByte(velocity + if (part == NoteEvent.Part.PAD) 0 else lift), start, length)
        }
        for (seg in bar.segments) {
            val c = seg.chord
            val root = (c.root + transpose + 120) % 12
            val bassPc = (c.bass + transpose + 120) % 12
            val start = seg.startBeat.toDouble()
            val end = (seg.startBeat + seg.beats).toDouble()
            voicing = voice(c.handIntervals.map { (root + it) % 12 }, voicing)
            val lh = 45 + (root + 3) % 12             // 왼손 근음 A2~G#3

            // 패드: 소프트에서 조금 크게
            for (n in voicing) add(NoteEvent.Part.PAD, n - 12, if (dynamics == Dynamics.SOFT) 66 else 56, start, end - start)

            if (dynamics == Dynamics.SOFT) {
                for (n in voicing) add(NoteEvent.Part.PIANO, n, 70, start, end - start)
                add(NoteEvent.Part.PIANO, lh, 66, start, end - start)
                continue
            }

            // 베이스(A1~G#2): 4박 이상이면 2박마다. 풀이면 마디 끝 8분에 옥타브 위
            val bassNote = 33 + (bassPc + 3) % 12
            var t = start
            while (t < end) {
                val len = minOf(end - t, if (seg.beats >= 4) 2.0 else end - t)
                add(NoteEvent.Part.BASS, bassNote, if (t == start) 92 else 80, t, len)
                t += len
            }
            if (dynamics == Dynamics.FULL && seg.beats >= 2) add(NoteEvent.Part.BASS, bassNote + 12, 78, end - 0.5, 0.5)

            // 오른손 화음: 보통 2박마다, 풀 매 박
            val every = if (dynamics == Dynamics.FULL) 1.0 else 2.0
            var hit = start
            while (hit < end) {
                val len = minOf(every, end - hit)
                for (n in voicing) add(NoteEvent.Part.PIANO, n, if (hit == start) 74 else 64, hit, len)
                hit += len
            }

            // 왼손 8분음 펼침: 근음·5도·옥타브·5도
            val pattern = intArrayOf(lh, lh + 7, lh + 12, lh + 7)
            for (k in 0 until seg.beats * 2) {
                val pos = start + k.toDouble() / 2
                add(NoteEvent.Part.PIANO, pattern[k % 4], if (k == 0) 66 else if (k % 2 == 0) 56 else 48, pos, minOf(end - pos, 1.0))
            }
        }
        return out
    }

    /** 엔딩: 곡의 으뜸화음을 길게(4박) 울리고 끝낸다. 멜로디가 이어지고 있으면 뗀다. */
    fun ending(key: String, transpose: Int): List<NoteEvent> {
        val chord = Chord.parse(key) ?: Chord.parse("C")!!  // "A", "F#m" 모두 코드로 읽힘
        val out = notes(Bar.parse(chord.name + " . . ."), transpose, Dynamics.SOFT).toMutableList()
        val bassNote = 33 + ((chord.root + transpose + 120) % 12 + 3) % 12
        out += NoteEvent(NoteEvent.Part.BASS, bassNote, 84, 0.0, 4.0)
        heldMelody?.let {
            out += NoteEvent(NoteEvent.Part.MELODY, it, 0, 0.0, 0.0, attack = false)
            heldMelody = null
        }
        return out
    }

    /**
     * 가이드 멜로디(한 옥타브 위). 붙임줄이 마디를 넘으면 다시 누르지 않고 이어서 울린다.
     * 이동으로 다음 마디 첫 음이 다르면 이어진 음은 그 마디 시작에서 뗀다.
     */
    fun melody(notes: List<MelodyNote>, transpose: Int): List<NoteEvent> {
        val out = mutableListOf<NoteEvent>()
        var list = notes.map { clampByte(it.pitch + transpose + 12) to it }
        val held = heldMelody
        if (held != null) {
            val first = list.firstOrNull()
            if (first != null && first.second.start == 0.0 && first.first == held) {
                out += NoteEvent(NoteEvent.Part.MELODY, held, 0, 0.0, first.second.length, attack = false, release = !first.second.tieOut)
                if (first.second.tieOut) return out // 마디 전체를 이어서 울림
                list = list.drop(1)
            } else {
                out += NoteEvent(NoteEvent.Part.MELODY, held, 0, 0.0, 0.0, attack = false)
            }
            heldMelody = null
        }
        for ((i, pair) in list.withIndex()) {
            val (note, n) = pair
            val tied = n.tieOut && i == list.lastIndex
            out += NoteEvent(NoteEvent.Part.MELODY, note, 96, n.start, n.length, release = !tied)
            if (tied) heldMelody = note
        }
        return out
    }

    companion object {
        /**
         * 드럼 한 마디(일반 MIDI 드럼 음 번호). 소프트는 치지 않음.
         * - 보통: 하이햇 8분, 킥 1·3박, 사이드 스틱 2·4박 (발라드)
         * - 풀: 라이드 8분, 킥 1·3·3.5박, 스네어 2·4박, 모두 세게
         * - 3박: 킥 1, 스네어 3 / 2박: 킥 1, 스네어 2 / 6박(6/8): 킥 1, 스네어 4, 하이햇 박마다
         * - crash: 첫 박 크래시 심벌(구간이 바뀔 때) / fill: 마지막 박을 16분 필인(스네어·탐)으로
         */
        fun drums(beats: Int, dynamics: Dynamics, fill: Boolean, crash: Boolean): List<NoteEvent> {
            if (dynamics == Dynamics.SOFT || beats <= 0) return emptyList()
            val full = dynamics == Dynamics.FULL
            val out = mutableListOf<NoteEvent>()
            fun hit(note: Int, velocity: Int, at: Double) {
                out += NoteEvent(NoteEvent.Part.DRUMS, note, clampByte(velocity + if (full) 14 else 0), at, 0.25)
            }
            val b = beats.toDouble()
            val fillFrom = if (fill && beats >= 2) b - 1 else b
            val step = if (beats == 6) 1.0 else 0.5
            var at = 0.0
            while (at < fillFrom - 1e-9) {
                hit(if (full) 51 else 42, if (at % 1.0 == 0.0) 60 else 44, at)
                at += step
            }
            val (kicks, snares) = when (beats) {
                4 -> (if (full) listOf(0.0, 2.0, 2.5) else listOf(0.0, 2.0)) to listOf(1.0, 3.0)
                3 -> listOf(0.0) to listOf(2.0)
                2 -> listOf(0.0) to listOf(1.0)
                6 -> listOf(0.0) to listOf(3.0)
                else -> listOf(0.0) to emptyList()
            }
            for (k in kicks) if (k < fillFrom) hit(36, if (k == 0.0) 86 else 74, k)
            for (s in snares) if (s < fillFrom) hit(if (full) 38 else 37, 76, s)
            if (crash) hit(49, 80, 0.0)
            if (fillFrom < b) {
                val toms = if (full) listOf(50, 47, 45, 43) else listOf(38, 38, 47, 43)  // 높은 탐 → 바닥 탐
                for ((i, n) in toms.withIndex()) hit(n, 58 + i * 7, fillFrom + i * 0.25)
            }
            return out
        }

        /** 엔딩 화음에 맞춰 킥과 크래시 한 번 */
        fun drumEnding(): List<NoteEvent> = listOf(
            NoteEvent(NoteEvent.Part.DRUMS, 36, 86, 0.0, 1.0),
            NoteEvent(NoteEvent.Part.DRUMS, 49, 84, 0.0, 2.0),
        )

        /**
         * 피치 클래스들을 G3(55)~E5(76) 안의 밀집 화음으로 쌓되, 앞 화음에서 가장 적게 움직이는 자리를 고른다.
         * 앞 화음이 없으면 가운데(E4 근처)에 둔다.
         */
        fun voice(pitchClasses: List<Int>, previous: List<Int>): List<Int> {
            val pcs = mutableListOf<Int>()
            for (pc in pitchClasses) if (pc !in pcs) pcs += pc
            if (pcs.size > 4) pcs.removeAt(2) // 9화음 등은 5음을 뺌
            var best: List<Int> = emptyList()
            var bestScore = Int.MAX_VALUE
            for (inversion in pcs.indices) {
                val order = pcs.subList(inversion, pcs.size) + pcs.subList(0, inversion)
                for (low in 55..66) {
                    if (low % 12 != order[0]) continue
                    val notes = mutableListOf(low)
                    for (pc in order.drop(1)) {
                        var n = notes.last() + 1
                        while (n % 12 != pc) n += 1
                        notes += n
                    }
                    if (notes.last() > 76) continue
                    val score = if (previous.isEmpty()) abs(notes.sum() / notes.size - 64)
                    else notes.sumOf { n -> previous.minOf { abs(it - n) } } + previous.sumOf { p -> notes.minOf { abs(it - p) } }
                    if (score < bestScore) { best = notes; bestScore = score }
                }
            }
            // 9·13화음 등은 적힌 순서대로 쌓으면 음역을 넘을 수 있음 → 음 이름 순으로 촘촘히
            if (best.isEmpty() && pcs != pcs.sorted()) return voice(pcs.sorted(), previous)
            return best
        }
    }
}
