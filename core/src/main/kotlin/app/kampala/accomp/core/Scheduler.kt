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
    val liveShift by sequencer::liveShift
    val pendingShift by sequencer::pendingShift

    var finished = false
        private set
    /** 마지막 음이 울린 뒤 정지할 샘플 시각(정해지기 전 null) */
    var endFrame: Double? = null
        private set
    private var nextBarFrame = startFrame
    private val pending = ArrayList<Event>()        // 아직 안 보낸 사건, 시각 순
    private val barStarts = ArrayDeque<Pair<Double, Int>>() // 화면 표시용 (-1 카운트인, 0 엔딩)
    private var lastTrailingRest = 0.0   // 직전 마디 끝 멜로디 쉼표(샘플). 시작 지점으로 넘어갈 때 잘라 냄
    /** 이미 꺼내 준 시각(그 앞은 못 바꿈) */
    var sentUntil = startFrame
        private set
    private var drumSpb = 0.0            // 지금 마디의 1박 길이(필인을 고칠 때 씀)
    private val held = LinkedHashMap<Pair<Int, Int>, Int>() // 꺼내 준 음 가운데 아직 떼지 않은 것(채널·음)과 세기: 일시 정지 뒤 다시 울리려고

    init {
        if (countIn) { // 박자에 맞춰 셈. 시작 지점은 남은 박만(3박 + "주가")
            val first = fromBar ?: (if (intro) song.introBars?.firstOrNull() else null) ?: song.order[0][0]
            scheduleCountIn(if ((fromBeat ?: 0) > 0) fromBeat!! else song.countInBeats(first))
        }
    }

    /** 카운트인 딸깍. 첫 박은 높은 우드블록 */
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
        for (e in out) when (e.status and 0xF0) {
            0x90 -> held[e.channel to e.data1] = e.data2
            0x80 -> held.remove(e.channel to e.data1)
        }
        return out
    }

    private fun shift(by: Double, after: Double) {
        for (i in pending.indices) pending[i] = pending[i].copy(frame = pending[i].frame + by)
        for (i in barStarts.indices) if (barStarts[i].first > after) barStarts[i] = barStarts[i].first + by to barStarts[i].second
        nextBarFrame += by
        endFrame = endFrame?.plus(by)
    }

    /** 앱이 오래 멈춰 예약이 늦었으면 밀린 음을 한꺼번에 내지 않고, 멈춘 만큼 뒤로 밀어 이어 감. [due]를 부르기 전에 지금 시각으로 부름 */
    fun catchUp(now: Double) {
        if (now <= sentUntil) return
        shift(now - sentUntil + 0.02 * sampleRate, sentUntil)
        sentUntil = now
    }

    /** 일시 정지: 이미 꺼내 준 음(150ms 앞까지)은 그대로 울리고 그 자리에서 떼는 사건을 돌려줌. 무엇이 울렸는지는 기억함 */
    fun pause(): List<Event> = held.keys.map { (ch, note) -> Event(sentUntil, ch, 0x80, note, 0) }

    /** 멈춘 박에서 [start](샘플 시각)부터 이어 감. 울리던 화음·멜로디는 다시 울림(드럼·딸깍은 제외) */
    fun resume(start: Double) {
        val from = sentUntil
        for ((key, velocity) in held) {
            val (ch, note) = key
            if (ch == Channel.DRUMS || ch == Channel.CLICK || (ch == Channel.MELODY && !melodyOn && !melodyOnly)) continue
            // 곧 떼거나 다시 칠 음은 건너뜀
            if (pending.any { it.channel == ch && it.data1 == note && it.frame < from + 0.1 * sampleRate }) continue
            pending += Event(from, ch, 0x90, note, velocity)
        }
        held.clear()
        pending.sortBy { it.frame }
        val at = maxOf(start, from + 0.02 * sampleRate)
        shift(at - from, from)
        sentUntil = at
    }

    /** 이동·엔딩 예약이 바뀐 뒤: 지금 마디 끝 필인을 새 예약에 맞춤(마지막 박을 이미 꺼내 줬으면 그대로) */
    fun requestChanged() {
        val d = sequencer.lastDrums ?: return
        if (NoteEvent.Part.DRUMS in off) return
        val fill = d.natural || conductor.willJumpAfterCurrent
        val from = nextBarFrame - drumSpb
        val slack = 0.007 * sampleRate // 흔든 ±6ms 포함
        if (fill == d.fill || from - slack <= sentUntil) return
        pending.removeAll { it.channel == Channel.DRUMS && it.frame >= from - slack && it.status and 0xF0 == 0x90 }
        val last = (d.beats - 1).toDouble()
        enqueue(Arranger.drums(d.beats, d.dynamics, fill, crash = false).filter { it.start >= last }.map { it.copy(start = it.start - last) }, from, drumSpb)
        sequencer.lastDrums = d.copy(fill = fill)
    }

    /** 가이드 멜로디를 바로 끔: 이 마디에 남은 음도 버림(이미 꺼내 준 음은 재생기가 끔) */
    fun muteMelody() { pending.removeAll { it.channel == Channel.MELODY && it.status and 0xF0 == 0x90 } }

    /** 다음 구간부터 반음 수만큼 조를 올림(이번 연주에만). 같은 값을 다시 부르면 취소 */
    fun raiseKey(semitones: Int) {
        if (finished) return
        sequencer.pendingShift = if (pendingShift == semitones || kotlin.math.abs(transpose + liveShift + semitones) > 11) 0 else semitones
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
        drumSpb = spb
        enqueue(step.events, nextBarFrame, spb)
        barStarts += nextBarFrame to step.bar
        nextBarFrame += step.beats * spb
    }

    /** 음들을 예약 목록에 넣음. base: 박 0의 샘플 시각 */
    private fun enqueue(events: List<NoteEvent>, base: Double, spb: Double) {
        for (n in events) {
            if (n.part in off) continue
            val ch = Channel.of(n.part)
            // 사람처럼: 피아노·드럼은 시작을 ±6ms, 세기를 ±6 흔듦
            val human = n.part == NoteEvent.Part.PIANO || n.part == NoteEvent.Part.DRUMS
            val on = base + n.start * spb + if (human) random.nextDouble(-0.006, 0.006) * sampleRate else 0.0
            // 멜로디가 켜져 있으면 피아노를 조금 여리게 해 멜로디 자리를 비움
            val duck = if (n.part == NoteEvent.Part.PIANO && (melodyOn || melodyOnly)) -12 else 0
            val velocity = if (human) (n.velocity + duck + random.nextInt(-6, 7)).coerceIn(0, 255) else n.velocity
            if (n.attack) pending += Event(on, ch, 0x90, n.note, minOf(velocity, 127))
            // 같은 음을 다시 누를 때 흔든 시작이 앞 음의 끝보다 먼저 오지 않게, 피아노는 15ms 일찍 뗌
            val release = if (human) 0.015 * sampleRate else 1.0
            if (n.release) pending += Event(base + (n.start + n.length) * spb - release, ch, 0x80, n.note, 0)
        }
        pending.sortBy { it.frame }
    }
}
