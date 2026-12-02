package app.kampala.accomp.core

/**
 * 연주 순서에서 한 걸음씩 꺼내 그 마디의 음을 만든다. 맥 Player.tick()·drumNotes()의 음 만들기 부분과 같다.
 * 사람처럼 흔들기, 멜로디가 켜졌을 때 피아노 여리게, "없음" 악기 빼기, 예약 시각 계산은 재생기(앱)가 맡는다.
 */
class Sequencer(
    val song: Song,
    val conductor: Conductor,
    var dynamics: Dynamics = Dynamics.NORMAL,
    var transpose: Int = 0,
    var melodyOn: Boolean = false,
    /** 멜로디만 듣기(받아 적은 멜로디 확인용) */
    var melodyOnly: Boolean = false,
) {
    /**
     * 한 걸음. bar는 마디 번호(엔딩이면 0), beats는 이 걸음의 박 수(시작 지점은 앞 쉼표를 뺀 소수일 수 있음).
     * cue: 시작 지점 걸음(앞 마디 끝 쉼표를 잘라 낼 수 있음), trailingRest: 이 마디 끝 멜로디 쉼표(박)
     */
    data class Step(val bar: Int, val beats: Double, val events: List<NoteEvent>, val ending: Boolean,
                    val cue: Boolean = false, val trailingRest: Double = 0.0)

    private val arranger = Arranger()
    private var lastBar: Int? = null

    /** 곡이 끝났으면 null */
    fun step(): Step? {
        return when (val s = conductor.next() ?: return null) {
            is Conductor.Step.Bar -> {
                val bar = song.bar(s.number)
                val accompaniment = arranger.notes(bar, transpose, dynamics) + drumNotes(s.number, bar)
                val melody = arranger.melody(song.melodyNotes(s.number), transpose) // 꺼져 있어도 붙임줄 상태는 따라감
                val events = (if (melodyOnly) emptyList() else accompaniment) +
                    melody.filter { melodyOn || melodyOnly || !it.attack } // 떼기만 하는 음은 항상 보냄
                Step(s.number, bar.beats.toDouble(), events, ending = false, trailingRest = song.trailingRest(s.number))
            }
            is Conductor.Step.Partial -> {
                // 마디 전체를 만든 뒤 from 박 이전은 버리고, 걸쳐 울리던 음은 from부터 다시 울림.
                // from 박에서 멜로디가 쉬면 그 쉼표도 건너뛰어 첫 음부터(예: "r:8 D4:8 …" → 반 박 뒤 D4부터)
                val bar = song.bar(s.number)
                val accompaniment = arranger.notes(bar, transpose, dynamics) + drumNotes(s.number, bar)
                val melody = arranger.melody(song.melodyNotes(s.number), transpose)
                val all = (if (melodyOnly) emptyList() else accompaniment) + melody.filter { melodyOn || melodyOnly }
                val f = s.from + song.leadingRest(s.number, s.from.toDouble())
                val events = all.mapNotNull { n ->
                    if (n.start + n.length <= f + 1e-6) return@mapNotNull null
                    var m = n
                    if (m.start < f) m = m.copy(length = m.length - (f - m.start), start = f, attack = true)
                    m.copy(start = m.start - f)
                }
                Step(s.number, bar.beats - f, events, ending = false, cue = true, trailingRest = song.trailingRest(s.number))
            }
            Conductor.Step.Ending -> {
                val events = arranger.ending(song.key, transpose) +
                    (if (dynamics == Dynamics.SOFT) emptyList() else Arranger.drumEnding()) // 마지막 화음에 크래시
                Step(0, 4.0, events, ending = true)
            }
        }
    }

    /** 드럼 한 마디. 구간이 바뀌어 들어온 마디 첫 박에 크래시, 구간 끝·이동 직전·엔딩 직전 마디 마지막 박에 필인 */
    private fun drumNotes(number: Int, bar: Bar): List<NoteEvent> {
        val last = lastBar
        lastBar = number
        val crash = last != null && (song.sectionName(last) != song.sectionName(number) || last + 1 != number)
        val fill = conductor.isSectionEnd(number) || conductor.willJumpAfterCurrent
        return Arranger.drums(bar.beats, dynamics, fill, crash)
    }
}
