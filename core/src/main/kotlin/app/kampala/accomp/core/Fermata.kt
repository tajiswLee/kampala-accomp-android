package app.kampala.accomp.core

import kotlinx.serialization.Serializable

/** 페르마타(늘임표). 곡 파일 fermatas에 적은 박의 음을 extra 박만큼 더 울린 뒤 원래 템포로 이어 간다. 맥 Fermata.swift와 같음 */
@Serializable
data class Fermata(
    val bar: Int,             // 앱의 마디 번호
    val beat: Double,         // 1부터. 반 박 자리면 2.5처럼
    val extra: Double? = null, // 더 울릴 박 수. 없으면 1
)

/** 그 마디의 늘임(박은 0부터, 뒤에 있는 것부터). 범위 밖이나 0 이하로 적힌 것은 무시 */
fun Song.holds(number: Int): List<Hold> {
    val marks = fermatas.orEmpty().filter { it.bar == number }
    if (marks.isEmpty()) return emptyList()
    val bar = bar(number)
    val beats = bar.beats.toDouble()
    val notes = melodyNotes(number)
    return marks.mapNotNull { m ->
        val at = m.beat - 1
        val extra = m.extra ?: 1.0
        if (!(at >= 0 && at < beats && extra > 0)) return@mapNotNull null
        // 늘이는 자리: 그 박에 울리는 멜로디 음. 쉼표면 그 쉼표 전체, 멜로디 없는 곡은 그 박 하나
        var start = at
        var end = at + 1
        val note = notes.firstOrNull { it.start <= at + 1e-9 && at < it.end - 1e-9 }
        if (note != null) {
            start = note.start; end = note.end
        } else if (melody != null) {
            start = notes.lastOrNull { it.end <= at + 1e-9 }?.end ?: 0.0
            end = notes.firstOrNull { it.start > at }?.start ?: beats
        }
        end = minOf(end, beats)
        // 늘이는 음 안에서 코드가 바뀌면 바뀐 코드부터 멈춤
        val chord = bar.segments.map { it.startBeat.toDouble() }.lastOrNull { it < end - 1e-9 } ?: 0.0
        Hold(maxOf(start, chord), end, extra)
    }.sortedByDescending { it.end }
}

/** 늘임 하나: from 박에 울리는 소리를 end 박에서 extra 박만큼 더 끎(박은 마디 안, 0부터) */
data class Hold(val from: Double, val end: Double, val extra: Double) {
    /**
     * from에 울리고 있는 반주는 그대로 붙들고, from 뒤 end 전에 새로 칠 음(드럼 포함)은 쉬고, end부터는 extra만큼 뒤로 민다.
     * 멜로디는 빼지 않고 end까지 울리던 음만 늘인다.
     */
    fun apply(events: List<NoteEvent>): List<NoteEvent> = events.mapNotNull { e ->
        val stop = e.start + e.length
        val melody = e.part == NoteEvent.Part.MELODY
        when {
            e.start >= end - 1e-6 -> e.copy(start = e.start + extra)
            !melody && e.start > from + 1e-6 -> null
            e.part == NoteEvent.Part.DRUMS -> e
            stop > end - 1e-6 -> e.copy(length = e.length + extra)
            !melody && stop > from + 1e-6 -> e.copy(length = end + extra - e.start)
            else -> e
        }
    }
}
