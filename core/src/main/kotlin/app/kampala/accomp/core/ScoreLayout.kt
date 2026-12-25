package app.kampala.accomp.core

import kotlin.math.abs

/** 악보 맞춤(맥 ScoreFit) */
enum class ScoreFit(val label: String) { WIDTH("너비 맞춤"), PAGE("한눈에"), COLUMNS("두 단") }

/**
 * 악보 배치 계산(맥 ScoreLayout). 그림의 위아래 조각을 왼쪽부터 놓는다(두 단이면 둘, 아니면 하나). 길이 단위는 부르는 쪽이 정함.
 * @param ratio 그림 높이 ÷ 너비, @param split 두 단으로 나눌 높이([split])
 */
class ScoreLayout(fit: ScoreFit, ratio: Double, viewWidth: Double, viewHeight: Double, split: Double?) {
    /** top·bottom은 그림 높이 대비 0~1, x는 놓을 자리(위는 늘 0) */
    data class Column(val top: Double, val bottom: Double, val x: Double)
    data class Box(val x: Double, val y: Double, val width: Double, val height: Double)

    val width: Double          // 그림 전체를 그릴 크기
    val height: Double
    val columns: List<Column>
    val contentHeight: Double  // 스크롤 안의 높이

    init {
        fun centered(w: Double) = maxOf(0.0, (viewWidth - w) / 2)
        when {
            fit == ScoreFit.WIDTH -> {
                width = viewWidth; height = width * ratio
                columns = listOf(Column(0.0, 1.0, 0.0))
            }
            fit == ScoreFit.COLUMNS && split != null -> {
                width = minOf((viewWidth - GAP) / 2, viewHeight / (maxOf(split, 1 - split) * ratio)); height = width * ratio
                val x = centered(width * 2 + GAP)
                columns = listOf(Column(0.0, split, x), Column(split, 1.0, x + width + GAP))
            }
            else -> { // 한눈에(두 단으로 나눌 자리가 없을 때도)
                width = minOf(viewWidth, viewHeight / maxOf(ratio, 0.01)); height = width * ratio
                columns = listOf(Column(0.0, 1.0, centered(width)))
            }
        }
        contentHeight = if (fit == ScoreFit.WIDTH) height else viewHeight
    }

    /** 마디 칸 [x0, y0, x1, y1]이 놓일 자리 */
    fun box(b: List<Double>): Box {
        val mid = (b[1] + b[3]) / 2
        val c = columns.lastOrNull { mid >= it.top } ?: columns[0]
        return Box(c.x + b[0] * width, (b[1] - c.top) * height, (b[2] - b[0]) * width, (b[3] - b[1]) * height)
    }

    companion object {
        private const val GAP = 12.0

        /**
         * 두 단으로 나눌 높이(0~1): 마디 칸을 가르지 않는 줄 사이 가운데 악보 한가운데에 가장 가까운 곳에서, 가사·코드가 없는 빈 줄.
         * 한 줄뿐이거나 칸이 없으면 null. 그림을 훑으므로 곡을 열 때 한 번만 부름
         * @param gray 그림의 가로줄 y0부터 count줄의 밝기(0~255, 너비 w씩). 읽지 못하면 null
         */
        fun split(boxes: List<List<Double>>, w: Int, h: Int, gray: (y0: Int, count: Int) -> IntArray?): Double? {
            val rows = boxes.map { it[1] to it[3] }.sortedBy { it.first }
            if (rows.size < 2) return null
            val gaps = mutableListOf<Pair<Double, Double>>()
            var bottom = rows[0].second
            for (r in rows.drop(1)) {
                if (r.first >= bottom - 0.02) gaps += minOf(r.first, bottom) to maxOf(r.first, bottom) // 위아래 줄의 칸이 조금 겹치는 악보도 있음
                bottom = maxOf(bottom, r.second)
            }
            val g = gaps.minByOrNull { abs(it.first + it.second - 1) } ?: return null
            val middle = (g.first + g.second) / 2
            // 400×1200으로 줄여(칸마다 평균) 가로줄마다 잉크 양을 셈
            val gw = 400; val gh = 1200
            val first = maxOf(0, (g.first * gh).toInt() - 6)
            val last = minOf(gh - 1, (g.second * gh).toInt() + 6)
            val y0 = first * h / gh
            val y1 = minOf(h, maxOf(y0 + 1, (last + 1) * h / gh))
            val px = gray(y0, y1 - y0) ?: return middle
            val ink = (first..last).map { line ->
                val a = (line * h / gh).coerceIn(y0, y1 - 1)
                val b = ((line + 1) * h / gh).coerceIn(a + 1, y1)
                (0 until gw).count { x ->
                    val l = (x * w / gw).coerceAtMost(w - 1)
                    val r = ((x + 1) * w / gw).coerceIn(l + 1, w)
                    var sum = 0L
                    for (yy in a until b) for (xx in l until r) sum += px[(yy - y0) * w + xx]
                    sum < 190L * (b - a) * (r - l)
                }
            }
            // 잉크가 가장 적은 줄들이 가장 길게 이어진 곳의 가운데
            val least = ink.min() + 1
            var bestStart = 0; var bestEnd = 0; var start = 0
            for (i in 0..ink.size) if (i == ink.size || ink[i] > least) {
                if (i - start > bestEnd - bestStart) { bestStart = start; bestEnd = i }
                start = i + 1
            }
            return (first + (bestStart + bestEnd) / 2).toDouble() / gh
        }
    }
}
