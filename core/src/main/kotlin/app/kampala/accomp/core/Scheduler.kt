package app.kampala.accomp.core

import kotlin.random.Random

/**
 * 맥 Player.start()·scheduleCountIn()·tick()의 예약 계산 부분. 마디를 꺼내 음을 샘플 시각의 MIDI 사건으로 바꾼다.
 * 재생기(안드로이드 AAudio, 맥 측정 도구)는 [due]로 곧 울릴 사건만 받아 소리 엔진에 넘긴다.
 * 사람처럼 흔들기(피아노·드럼 ±6ms, 세기 ±6), 멜로디가 켜지면 피아노 세기 -12, "없음" 악기 빼기도 여기서 한다.
 */
class Scheduler(
    val song: Song,
    val sampleRate: Double,
    /** 연주를 시작할 샘플 시각(지금 + 0.1초) */
    startFrame: Double,
    /** null이면 처음부터(인트로가 켜져 있으면 인트로부터), 아니면 그 마디부터 */
    fromBar: Int? = null,
    fromBeat: Int? = null,
    intro: Boolean = false,
    loop: Boolean = false,
    countIn: Boolean = true,
    var tempo: Double = song.tempo,
    dynamics: Dynamics = Dynamics.NORMAL,
    transpose: Int = song.transpose,
    melodyOn: Boolean = false,
    melodyOnly: Boolean = false,
    /** 연주하지 않는 악기("없음") */
    var off: Set<NoteEvent.Part> = emptySet(),
    private val random: Random = Random.Default,
) {
    /** 소리 엔진으로 보낼 사건. channel은 [Channel] */
    data class Event(val frame: Double, val channel: Int, val status: Int, val data1: Int, val data2: Int)

    /** 소리 엔진의 채널 번호(악기마다 하나, 카운트인은 잔향 없는 따로 된 소리) */
    object Channel {
        const val PIANO = 0; const val BASS = 1; const val PAD = 2; const val MELODY = 3; const val DRUMS = 4; const val CLICK = 5
        fun of(part: NoteEvent.Part) = when (part) {
            NoteEvent.Part.PIANO -> PIANO; NoteEvent.Part.BASS -> BASS; NoteEvent.Part.PAD -> PAD
            NoteEvent.Part.MELODY -> MELODY; NoteEvent.Part.DRUMS -> DRUMS
        }
    }

    val conductor = Conductor(song, intro = fromBar == null && intro).also { c ->
        c.loop = loop
        if (fromBar != null) c.request(fromBar, atPhraseEnd = false, fromBeat = fromBeat)
    }
    private val sequencer = Sequencer(song, conductor, dynamics, transpose, melodyOn, melodyOnly)
    var dynamics by sequencer::dynamics
    var transpose by sequencer::transpose
    var melodyOn by sequencer::melodyOn
    var melodyOnly by sequencer::melodyOnly

    var finished = false
        private set
    /** 마지막 음이 울린 뒤 정지할 샘플 시각(정해지기 전 null) */
    var endFrame: Double? = null
        private set
    private var nextBarFrame = startFrame
    private val pending = ArrayList<Event>()        // 아직 안 보낸 사건, 시각 순
    private val barStarts = ArrayDeque<Pair<Double, Int>>() // 화면 표시용 (-1 카운트인, 0 엔딩)
    private var lastTrailingRest = 0.0   // 직전 마디 끝 멜로디 쉼표(샘플). 시작 지점으로 넘어갈 때 잘라 냄
    private var sentUntil = 0.0          // 이미 꺼내 준 시각(그 앞은 못 바꿈)

    init {
        if (countIn) scheduleCountIn(if ((fromBeat ?: 0) > 0) fromBeat!! else 4) // 시작 지점은 남은 박만 셈
    }

    /** 카운트인 딸깍(기본 4박). 첫 박은 높은 우드블록 */
    private fun scheduleCountIn(beats: Int) {
        val spb = 60 / tempo * sampleRate
        for (beat in 0 until beats) {
            val at = nextBarFrame + beat * spb
            val note = if (beat == 0) 76 else 77
            pending += Event(at, Channel.CLICK, 0x90, note, 100)
            pending += Event(at + spb / 2, Channel.CLICK, 0x80, note, 0)
        }
        barStarts += nextBarFrame to -1
        nextBarFrame += beats * spb
    }

    /**
     * horizon(샘플 시각)보다 먼저 울릴 사건을 시각 순으로 꺼낸다. 필요한 만큼 마디를 더 만든다.
     * 다음이 시작 지점이면 지금 마디 끝 쉼표만큼 일찍 시작(이미 꺼내 준 사건 앞으로는 못 당김). 맥 Player.tick()과 같음
     */
    fun due(horizon: Double): List<Event> {
        while (!finished) {
            val cut = if (conductor.willJumpToCueAfterCurrent) lastTrailingRest else 0.0
            val boundary = maxOf(nextBarFrame - cut, minOf(sentUntil, nextBarFrame))
            if (boundary >= horizon) break
            makeNextBar(boundary)
        }
        var n = 0
        while (n < pending.size && pending[n].frame < horizon) n++
        val out = pending.subList(0, n).toList()
        pending.subList(0, n).clear()
        sentUntil = maxOf(sentUntil, horizon)
        return out
    }

    /**
     * 시작 지점으로 넘어가며 앞 마디를 at에서 끊음: 그 뒤에 누를 음은 버리고, 뗄 음은 at 조금 전에 뗌
     * (새 마디의 같은 음을 흔든 시작(±6ms)보다 먼저 떼려고 20ms 앞, 이미 꺼내 준 시각보다는 뒤)
     */
    private fun cutTail(at: Double) {
        val off = maxOf(sentUntil, at - 0.02 * sampleRate)
        val kept = pending.mapNotNull { e ->
            when {
                e.frame < off -> e
                e.status and 0xF0 == 0x90 -> null // 끊는 곳(흔든 ±6ms 포함)부터 누를 음은 버림
                else -> e.copy(frame = off)
            }
        }
        pending.clear(); pending += kept.sortedBy { it.frame }
        nextBarFrame = at
    }

    /** 지금(샘플 시각) 소리 나는 것: 마디 번호, -1 카운트인, 0 엔딩. 시작 전 null */
    fun labelAt(now: Double): Int? {
        var label: Int? = null
        while (barStarts.isNotEmpty() && barStarts.first().first <= now) label = barStarts.removeFirst().second
        return label
    }

    private fun makeNextBar(boundary: Double) {
        val step = sequencer.step()
        if (step == null) {
            finished = true
            endFrame = nextBarFrame + sampleRate // 마지막 음 1초 울린 뒤 정지
            return
        }
        val spb = 60 / tempo * sampleRate
        if (step.cue && boundary < nextBarFrame) cutTail(boundary)
        lastTrailingRest = step.trailingRest * spb
        if (step.ending) {
            finished = true
            endFrame = nextBarFrame + step.beats * spb + 1.5 * sampleRate // 1.5초 여운
        }
        for (n in step.events) {
            if (n.part in off) continue
            val ch = Channel.of(n.part)
            // 사람처럼: 피아노·드럼은 시작을 ±6ms, 세기를 ±6 흔듦
            val human = n.part == NoteEvent.Part.PIANO || n.part == NoteEvent.Part.DRUMS
            val on = nextBarFrame + n.start * spb + if (human) random.nextDouble(-0.006, 0.006) * sampleRate else 0.0
            // 멜로디가 켜져 있으면 피아노를 조금 여리게 해 멜로디 자리를 비움
            val duck = if (n.part == NoteEvent.Part.PIANO && (melodyOn || melodyOnly)) -12 else 0
            val velocity = if (human) (n.velocity + duck + random.nextInt(-6, 7)).coerceIn(0, 255) else n.velocity
            if (n.attack) pending += Event(on, ch, 0x90, n.note, minOf(velocity, 127))
            // 같은 음을 다시 누를 때 흔든 시작이 앞 음의 끝보다 먼저 오지 않게, 피아노는 15ms 일찍 뗌
            val release = if (human) 0.015 * sampleRate else 1.0
            if (n.release) pending += Event(nextBarFrame + (n.start + n.length) * spb - release, ch, 0x80, n.note, 0)
        }
        pending.sortBy { it.frame }
        barStarts += nextBarFrame to step.bar
        nextBarFrame += step.beats * spb
    }
}
