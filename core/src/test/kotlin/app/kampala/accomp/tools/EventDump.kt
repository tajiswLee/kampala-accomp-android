package app.kampala.accomp.tools

import app.kampala.accomp.core.Dynamics
import app.kampala.accomp.core.Scheduler
import app.kampala.accomp.core.Song
import java.io.File
import kotlin.random.Random

/**
 * 측정용: 곡을 재생기와 같은 계산(Scheduler)으로 샘플 시각 사건 목록으로 뽑는다. tools/measure가 이것을 소리로 만든다.
 * 인자: 곡.json 출력파일 초 반주법(0~2) 멜로디(0/1) 카운트인(0/1)
 */
fun main(args: Array<String>) {
    val song = Song.parse(File(args[0]).readText())
    val rate = 48000.0
    val s = Scheduler(song, rate, startFrame = 0.1 * rate, countIn = args[5] == "1", dynamics = Dynamics.entries[args[3].toInt()],
        melodyOn = args[4] == "1", random = Random(1))
    val events = s.due(args[2].toDouble() * rate)
    File(args[1]).printWriter().use { w -> for (e in events) w.println("${e.frame} ${e.channel} ${e.status} ${e.data1} ${e.data2}") }
}
