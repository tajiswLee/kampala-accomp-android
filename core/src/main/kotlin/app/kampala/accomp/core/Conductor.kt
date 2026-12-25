package app.kampala.accomp.core

/**
 * 연주 순서를 따라가며 다음 마디를 정한다. 리더의 이동·구간 반복·엔딩 요청을 마디 경계에서 반영한다.
 * 재생기는 마디가 시작되기 조금 전에 next()를 부른다. 그 뒤에 들어온 요청은 다음 경계에 반영된다.
 * 맥 Conductor.swift와 같은 규칙(Q3·Q8·Q10·Q14-1).
 */
class Conductor(val song: Song, intro: Boolean = false) {
    sealed interface Step {
        /** 마디 번호(엔딩이면 null) */
        val bar: Int? get() = when (this) { is Bar -> number; is Partial -> number; Ending -> null }

        data class Bar(val number: Int) : Step                  // 마디 번호
        data class Partial(val number: Int, val from: Int) : Step // 시작 지점: 마디를 그 박(0부터)부터만. 1박(0)이어도 이것(앞 쉼표를 건너뜀)
        data object Ending : Step                                 // 으뜸화음으로 마무리
    }

    data class Jump(
        val index: Int,            // 연주 순서(order) 안의 위치
        val atPhraseEnd: Boolean,  // false: 현재 마디 끝에서, true: 현재 프레이즈 끝에서
        val fromBeat: Int? = null, // 시작 지점이면 그 마디를 이 박(0부터)부터
    )

    val order: List<Int> = song.playOrder
    /** 마지막으로 내준 마디의 연주 순서 위치. 시작 전 -1 */
    var index = -1
        private set
    var pending: Jump? = null
        private set
    var loop = false
    var endingRequested = false
        private set
    private val intro = ArrayDeque<Int>()
    private var finished = false

    init {
        val r = song.introBars
        if (intro && r != null && r.size == 2) this.intro.addAll(r[0]..r[1])
    }

    /** 다음에 연주할 것. 곡이 끝났으면 null */
    fun next(): Step? {
        if (finished) return null
        if (endingRequested) { finished = true; return Step.Ending }
        val p = pending
        if (p != null && (intro.isNotEmpty() || index < 0 || !p.atPhraseEnd || isPhraseEnd(order[index]))) {
            intro.clear()
            pending = null
            index = p.index
            return p.fromBeat?.let { Step.Partial(order[index], it) } ?: Step.Bar(order[index])
        }
        if (intro.isNotEmpty()) return Step.Bar(intro.removeFirst())
        if (loop && index >= 0 && isSectionEnd(order[index])) {
            index = sectionRunStart(index)
            return Step.Bar(order[index])
        }
        index += 1
        if (index >= order.size) { finished = true; return null }
        return Step.Bar(order[index])
    }

    /**
     * 마디로 이동 예약. 같은 마디가 순서에 여러 번 있으면 지금보다 뒤에 나오는 가장 가까운 것, 없으면 마지막 것.
     * 이미 같은 곳으로 예약돼 있으면 취소한다.
     */
    fun request(bar: Int, atPhraseEnd: Boolean, fromBeat: Int? = null) {
        val hits = order.indices.filter { order[it] == bar }
        val target = hits.firstOrNull { it > index } ?: hits.lastOrNull() ?: return
        if (pending?.index == target && pending?.fromBeat == fromBeat) { pending = null; return }
        pending = Jump(target, atPhraseEnd, fromBeat)
    }

    /** 지금 마디(마지막으로 내준 마디)가 끝나면 이동·엔딩이 일어나는지 (드럼 필인용) */
    val willJumpAfterCurrent: Boolean
        get() {
            if (endingRequested) return true
            val p = pending ?: return false
            if (index < 0) return false
            return !p.atPhraseEnd || isPhraseEnd(order[index])
        }

    /** 지금 마디가 끝나면 시작 지점으로 넘어가는지 (재생기가 지금 마디 끝 쉼표를 잘라 냄) */
    val willJumpToCueAfterCurrent: Boolean
        get() = !endingRequested && pending?.fromBeat != null && willJumpAfterCurrent

    fun cancel() { pending = null }
    fun requestEnding() { endingRequested = true; pending = null }

    /** 예약된 이동 뒤에 이어질 구간 이름(예: 후렴으로 가면 "2절" 또는 "브리지"). 끝이면 "끝" */
    fun after(jump: Jump): String {
        var i = jump.index
        val section = song.sectionName(order[i])
        while (i + 1 < order.size && order[i + 1] == order[i] + 1 && song.sectionName(order[i + 1]) == section) i += 1
        return if (i + 1 < order.size) song.sectionName(order[i + 1]) else "끝"
    }

    /** 연주 순서에서 지금 마디 뒤에 처음 나오는 다른 구간의 마디(없으면 null). 페달 "다음 구간으로" */
    val nextSectionBar: Int?
        get() {
            if (index < 0) return order.firstOrNull()
            if (index >= order.size) return null
            val now = song.sectionName(order[index])
            return order.drop(index + 1).firstOrNull { song.sectionName(it) != now }
        }

    // 구간·프레이즈

    fun sectionRange(bar: Int): IntRange {
        val starts = song.sections.map { it.start }
        val start = starts.lastOrNull { it <= bar } ?: 1
        val end = (starts.firstOrNull { it > bar } ?: (song.bars.size + 1)) - 1
        return start..end
    }

    fun isSectionEnd(bar: Int): Boolean = sectionRange(bar).last == bar

    /** 프레이즈 = 구간 안에서 4마디씩. 구간의 마지막 마디도 프레이즈 끝. */
    fun isPhraseEnd(bar: Int): Boolean {
        val r = sectionRange(bar)
        return (bar - r.first + 1) % 4 == 0 || bar == r.last
    }

    /** 연주 순서에서 지금 구간이 시작된 위치(구간 반복용) */
    fun sectionRunStart(i: Int): Int {
        var j = i
        val r = sectionRange(order[i])
        while (j > 0 && order[j - 1] == order[j] - 1 && order[j - 1] in r) j -= 1
        return j
    }
}
