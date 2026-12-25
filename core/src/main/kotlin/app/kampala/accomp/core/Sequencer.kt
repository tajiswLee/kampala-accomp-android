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
    /** 연주 중에 올린 조(반음). 이번 연주에만 쓰고 곡 파일에는 저장하지 않음 */
    var liveShift = 0
        private set
    /** 올리기로 예약한 반음 수. 다음 구간에 들어가거나 이동할 때 적용 */
    var pendingShift = 0
    /** 지금 마디의 드럼(필인을 나중에 고칠 때 씀). 필인을 고칠 수 없는 마디면 null */
    data class DrumBar(val beats: Int, val dynamics: Dynamics, val natural: Boolean, val fill: Boolean)
    var lastDrums: DrumBar? = null

    /** 곡이 끝났으면 null */
    fun step(): Step? {
        val s = conductor.next() ?: return null
        // 예약한 조 올리기: 새 구간에 들어가거나 이동해 온 마디부터
        val n = s.bar
        val last = lastBar
        if (pendingShift != 0 && n != null && last != null && (n != last + 1 || song.sections.any { it.start == n })) {
            liveShift += pendingShift
            pendingShift = 0
        }
        val transpose = this.transpose + liveShift
        return when (s) {
            is Conductor.Step.Bar -> {
                val bar = song.bar(s.number)
                val accompaniment = arranger.notes(bar, transpose, dynamics) + drumNotes(s.number, bar)
                val melody = arranger.melody(song.melodyNotes(s.number), transpose) // 꺼져 있어도 붙임줄 상태는 따라감
                val holds = song.holds(s.number)
                val events = holds.fold((if (melodyOnly) emptyList() else accompaniment) +
                    melody.filter { melodyOn || melodyOnly || !it.attack }) { e, h -> h.apply(e) } // 떼기만 하는 음은 항상 보냄
                Step(s.number, bar.beats + holds.sumOf { it.extra }, events, ending = false, trailingRest = song.trailingRest(s.number))
            }
            is Conductor.Step.Partial -> {
                // 마디 전체를 만든 뒤 from 박 이전은 버리고, 걸쳐 울리던 음은 from부터 다시 울림.
                // from 박에서 멜로디가 쉬면 그 쉼표도 건너뛰어 첫 음부터(예: "r:8 D4:8 …" → 반 박 뒤 D4부터)
                val bar = song.bar(s.number)
                val accompaniment = arranger.notes(bar, transpose, dynamics) + drumNotes(s.number, bar)
                val melody = arranger.melody(song.melodyNotes(s.number), transpose)
                val f = s.from + song.leadingRest(s.number, s.from.toDouble())
                val holds = song.holds(s.number).filter { it.end > f } // 이미 지난 페르마타는 뺌
                val all = holds.fold((if (melodyOnly) emptyList() else accompaniment) + melody.filter { melodyOn || melodyOnly }) { e, h -> h.apply(e) }
                val events = all.mapNotNull { n ->
                    if (n.start + n.length <= f + 1e-6) return@mapNotNull null
                    var m = n
                    if (m.start < f) m = m.copy(length = m.length - (f - m.start), start = f, attack = true)
                    m.copy(start = m.start - f)
                }
                Step(s.number, bar.beats - f + holds.sumOf { it.extra }, events, ending = false, cue = true, trailingRest = song.trailingRest(s.number))
            }
            Conductor.Step.Ending -> {
                lastDrums = null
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
        val held = song.holds(number).any { it.end > bar.beats - 1 } // 마지막 박이 페르마타면 필인 없이 멈춤
        val natural = conductor.isSectionEnd(number)
        val fill = !held && (natural || conductor.willJumpAfterCurrent)
        lastDrums = if (held || melodyOnly || dynamics == Dynamics.SOFT || bar.beats < 2) null else DrumBar(bar.beats, dynamics, natural, fill)
        return Arranger.drums(bar.beats, dynamics, fill, crash)
    }
}
