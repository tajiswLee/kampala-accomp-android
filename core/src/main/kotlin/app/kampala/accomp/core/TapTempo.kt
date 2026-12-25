package app.kampala.accomp.core

/** 탭 템포: 박에 맞춰 두드린 시각으로 템포를 셈. 2초 넘게 쉬면 새로 셈. 맥 TapTempo.swift와 같음 */
class TapTempo {
    private val taps = ArrayDeque<Double>()

    /** 두드린 시각(초)을 넣음. 세 번째부터 템포(BPM)를 돌려줌. 최근 8번의 간격 가운데값이라 한 번 어긋나도 크게 안 튐 */
    fun tap(time: Double): Double? {
        taps.lastOrNull()?.let { if (time - it > 2 || time <= it) taps.clear() }
        taps += time
        if (taps.size > 9) taps.removeFirst()
        if (taps.size < 3) return null
        val gaps = taps.zipWithNext { a, b -> b - a }.sorted()
        val mid = gaps.size / 2
        return 60 / (if (gaps.size % 2 == 1) gaps[mid] else (gaps[mid - 1] + gaps[mid]) / 2)
    }
}
