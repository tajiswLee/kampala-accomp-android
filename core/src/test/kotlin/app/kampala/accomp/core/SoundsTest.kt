package app.kampala.accomp.core

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** 맥 soundMenusHaveNone 등을 옮긴 것과, 예약 계산(Scheduler) 확인 */
class SoundsTest {
    @Test fun soundMenusHaveNone() {
        // 베이스·패드·드럼은 "없음"으로 뺄 수 있고, 건반·멜로디는 항상 연주
        assertTrue(Sounds.basses.last().off && Sounds.pads.last().off && Sounds.drumKits.last().off)
        assertTrue(Sounds.pianos.none { it.off } && Sounds.leads.none { it.off })
        // 메뉴 크기는 맥과 같음(맥 내장 자리는 GeneralUser로)
        assertEquals(listOf(12, 12, 7, 8, 9), listOf(Sounds.pianos, Sounds.pads, Sounds.leads, Sounds.basses, Sounds.drumKits).map { it.size })
        // 첫 음원(파일이 없을 때 대신 쓰는 것)은 모두 앱에 든 GeneralUser
        assertTrue(Sounds.menus.values.all { it[0].file == null && !it[0].off })
        assertEquals(listOf("피아노 (YDP 그랜드)", "Salamander 그랜드 (sfz)", "핑거 베이스 (GeneralUser)", "느린 스트링 (MuseScore)", "스탠다드 (GeneralUser)"),
            listOf(NoteEvent.Part.MELODY, NoteEvent.Part.PIANO, NoteEvent.Part.BASS, NoteEvent.Part.PAD, NoteEvent.Part.DRUMS).map { Sounds.defaults.getValue(it).name })
    }

    @Test fun schedulerTimesBarsAndCountIn() {
        val song = TestSongs.load("주님의 선하심.json")
        val rate = 48000.0
        val s = Scheduler(song, rate, startFrame = 1000.0, countIn = true, tempo = 60.0, melodyOn = true, random = Random(3))
        val ev = s.due(1000.0 + 4 * rate + 1)  // 카운트인 4박(60bpm = 1초씩) + 첫 마디 첫 박
        val clicks = ev.filter { it.channel == Scheduler.Channel.CLICK && it.status == 0x90 }
        assertEquals(listOf(1000.0, 49000.0, 97000.0, 145000.0), clicks.map { it.frame })
        assertTrue(ev.zipWithNext().all { (a, b) -> a.frame <= b.frame }, "시각 순")
        // 첫 마디 음은 카운트인 뒤(피아노·드럼은 ±6ms 흔듦)
        val firstBar = ev.filter { it.channel != Scheduler.Channel.CLICK && it.status == 0x90 }
        assertTrue(firstBar.isNotEmpty() && firstBar.all { it.frame >= 193000.0 - 0.006 * rate - 1e-6 })
        assertEquals(null, s.labelAt(999.0)); assertEquals(-1, s.labelAt(1000.0)); assertEquals(1, s.labelAt(193000.0))
        // "없음" 악기는 보내지 않음
        val off = Scheduler(song, rate, 0.0, countIn = false, off = setOf(NoteEvent.Part.BASS)).due(10 * rate)
        assertTrue(off.none { it.channel == Scheduler.Channel.BASS } && off.any { it.channel == Scheduler.Channel.PIANO })
    }
}
