package app.kampala.accomp.core

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** 1.0에서 맥(12/25)으로부터 옮긴 기능: 페르마타, 코드 종류, 카운트인, 일시 정지, 늦은 필인, 조 올리기, 탭 템포, 악보 맞춤, 곡 파일 점검 */
class UpdateTest {
    private fun song(bars: List<String>, melody: List<String>? = null, sections: List<Song.Section> = listOf(Song.Section("절", 1)), fermatas: List<Fermata>? = null) =
        Song(format = 1, title = "t", key = "C", tempo = 60.0, transpose = 0, sections = sections, bars = bars,
            order = listOf(listOf(1, bars.size)), melody = melody, fermatas = fermatas)
    private fun Scheduler.Event.on() = status == 0x90
    private fun sched(s: Song, d: Dynamics = Dynamics.FULL, melody: Boolean = true) =
        Scheduler(s, 1000.0, startFrame = 0.0, countIn = false, dynamics = d, melodyOn = melody, random = Random(1))

    @Test fun chordKinds() {
        fun iv(s: String) = Chord.parse(s)!!.intervals
        assertEquals(listOf(0, 4, 7, 11), iv("CM7")); assertEquals(listOf(0, 4, 7, 14), iv("C2")); assertEquals(listOf(0, 7), iv("C5"))
        assertEquals(listOf(0, 4, 7, 10, 13), iv("G7(b9)")); assertEquals(listOf(0, 3, 6, 9), iv("Bdim7")); assertEquals(listOf(0, 5, 7), iv("Gsus"))
        assertEquals(listOf(4, 10, 14, 21), Chord.parse("G9(13)")!!.handIntervals)
        for (c in listOf("G9(13)", "Dm11", "C13", "B7(#9)")) for (t in 0..11)
            assertTrue(Arranger().notes(Bar.parse("$c . . ."), t).any { it.part == NoteEvent.Part.PIANO && it.note >= 55 }, "$c +$t 오른손이 비지 않음")
    }

    @Test fun fermataPlacement() {
        fun h(bar: String, melody: String?, vararg f: Fermata) = song(listOf(bar), melody?.let { listOf(it) }, fermatas = f.toList()).holds(1)
        assertEquals(listOf(Hold(1.0, 2.0, 1.0)), h("Ab . Db", "C5:4 Eb5:4 Db5:4", Fermata(1, 2.0)))
        assertEquals(listOf(Hold(2.0, 3.0, 2.0)), h("Ab . Db", "C5:2.", Fermata(1, 2.0, 2.0)))
        assertEquals(listOf(Hold(0.0, 3.0, 1.0)), h("C . .", "r:2.", Fermata(1, 1.0)))
        assertEquals(listOf(Hold(2.0, 3.0, 1.0), Hold(0.0, 1.0, 1.0)),
            h("Ab . Db", null, Fermata(1, 1.0), Fermata(1, 3.0), Fermata(1, 9.0), Fermata(1, 2.0, 0.0), Fermata(7, 1.0)))
    }

    @Test fun countInFollowsMeter() {
        assertEquals(3, song(listOf("C . .", "C . .", "C . .")).countInBeats(1))
        assertEquals(3, song(listOf("C", "C . . .", "C . . .")).countInBeats(1))
        assertEquals(4, song(listOf("C . . .", "C .", "C . . .", "C . . .")).countInBeats(2)) // 중간에 2/4로 바뀐 마디
        val s = Scheduler(song(listOf("C . .", "C . .")), 1000.0, startFrame = 0.0)
        assertEquals(3, s.due(3000.0).count { it.channel == Scheduler.Channel.CLICK && it.on() })
    }

    @Test fun pauseAndResumeKeepTheBeat() {
        val s = sched(song(listOf("C . . .", "F . . ."), listOf("C5:1", "A4:1")))
        val sounding = HashSet<Pair<Int, Int>>()
        fun play(events: List<Scheduler.Event>) = events.forEach { val k = it.channel to it.data1; if (it.on()) sounding += k else sounding -= k }
        play(s.due(1500.0))
        val before = sounding.filter { it.first != Scheduler.Channel.DRUMS }.toSet()
        assertTrue(before.any { it.first == Scheduler.Channel.MELODY } && before.any { it.first == Scheduler.Channel.PAD })
        play(s.pause())
        assertTrue(sounding.isEmpty(), "멈추면 남는 음이 없음: $sounding")
        s.resume(9000.0) // 1.5박에서 멈췄다가 9000에서 이어 감
        s.catchUp(9000.0)
        val rest = s.due(20000.0)
        val again = rest.filter { it.on() && it.frame == 9000.0 }.map { it.channel to it.data1 }
        assertTrue(again.any { it.first == Scheduler.Channel.MELODY } && again.any { it.first == Scheduler.Channel.PAD }, "화음·멜로디가 다시 울림")
        assertFalse(again.any { it.first == Scheduler.Channel.DRUMS })
        assertEquals(4000.0 + 7500, rest.first { it.channel == Scheduler.Channel.MELODY && it.data1 == 81 && it.on() }.frame) // 2마디 A5
        play(rest)
        assertTrue(sounding.isEmpty(), "끝나면 남는 음이 없음: $sounding")
    }

    @Test fun lateTickShiftsInsteadOfBursting() {
        val s = sched(song(List(4) { "C . . ." }, List(4) { "C5:4 D5:4 E5:4 F5:4" }))
        s.due(1100.0)
        s.catchUp(5000.0) // 4초 멈춤
        val next = s.due(5150.0) + s.due(6200.0)
        assertTrue(next.all { it.frame >= 5000 }, "밀린 음을 한꺼번에 내지 않음")
        assertEquals(1, next.count { it.channel == Scheduler.Channel.MELODY && it.on() && it.data1 == 88 }) // 3박 E5(한 옥타브 위)가 한 번
    }

    @Test fun lateRequestAddsFillAndCancelRemovesIt() {
        val s = sched(song(List(8) { "C . . ." }))
        val toms = setOf(50, 47, 45, 43)
        s.due(1000.0)
        s.conductor.request(5, atPhraseEnd = false); s.requestChanged()
        s.conductor.request(5, atPhraseEnd = false); s.requestChanged() // 취소
        assertFalse(s.due(3990.0).any { it.channel == Scheduler.Channel.DRUMS && it.on() && it.data1 in toms })
        val t = sched(song(List(8) { "C . . ." }))
        t.due(1000.0)
        t.conductor.request(5, atPhraseEnd = false); t.requestChanged()
        val hits = t.due(3990.0).filter { it.channel == Scheduler.Channel.DRUMS && it.on() }
        assertEquals(4, hits.count { it.data1 in toms })
        assertEquals(0, hits.count { it.data1 == 51 && it.frame > 2990 }, "마지막 박 라이드는 필인으로 바뀜")
        t.due(4100.0)
        assertEquals(5, t.labelAt(4000.0))
    }

    @Test fun raiseKeyAtNextSection() {
        val s = sched(song(List(4) { "C . . ." }, sections = listOf(Song.Section("A", 1), Song.Section("B", 3))))
        s.due(100.0)
        s.raiseKey(1); assertEquals(1, s.pendingShift)
        s.raiseKey(2); assertEquals(2, s.pendingShift)
        val bass = s.due(16000.0).filter { it.channel == Scheduler.Channel.BASS && it.on() && it.data1 < 45 }
        assertEquals(listOf(36, 38), bass.filter { it.frame >= 6000 }.map { it.data1 }.distinct())
        assertTrue(bass.filter { it.frame < 8000 }.all { it.data1 == 36 } && bass.filter { it.frame >= 8000 }.all { it.data1 == 38 })
        assertEquals(2, s.liveShift); assertEquals(0, s.pendingShift)
        s.raiseKey(1); s.raiseKey(1); assertEquals(0, s.pendingShift)
    }

    @Test fun muteMelodyDropsRestOfBar() {
        val s = sched(song(listOf("C . . ."), listOf("C5:4 D5:4 E5:4 F5:4")))
        s.due(1100.0); s.melodyOn = false; s.muteMelody()
        assertFalse(s.due(6000.0).any { it.channel == Scheduler.Channel.MELODY && it.on() })
    }

    @Test fun nextSection() {
        val s = song(List(4) { "C . . ." }, sections = listOf(Song.Section("A", 1), Song.Section("B", 3)))
        val c = Conductor(s)
        assertEquals(1, c.nextSectionBar); c.next(); assertEquals(3, c.nextSectionBar); c.next(); c.next(); assertNull(c.nextSectionBar)
        while (c.next() != null) {}
        assertNull(c.nextSectionBar)
    }

    @Test fun tapTempo() {
        val t = TapTempo()
        assertNull(t.tap(0.0)); assertNull(t.tap(0.75)); assertEquals(80.0, t.tap(1.5)!!, 1e-6)
        assertEquals(80.0, t.tap(2.35)!!, 1.0)
        assertNull(t.tap(10.0))
    }

    @Test fun badFilesExplainWhy() {
        fun why(rest: String) = runCatching { Song.parse("""{"format":1,"title":"t","key":"C","tempo":72,"transpose":0,$rest}""") }.exceptionOrNull()?.message ?: ""
        assertTrue("비어" in why(""""sections":[],"order":[],"bars":["C ."]"""))
        assertTrue("1~1마디" in why(""""sections":[],"order":[[1,3]],"bars":["C ."]"""))
        assertTrue("1마디가 비어" in why(""""sections":[],"order":[[1,1]],"bars":[" "]"""))
        assertTrue("구간" in why(""""sections":[{"name":"A","start":2},{"name":"B","start":1}],"order":[[1,2]],"bars":["C .","C ."]"""))
        assertTrue("숫자 4개" in why(""""sections":[],"order":[[1,1]],"bars":["C ."],"barBoxes":[[0,1]]"""))
    }

    @Test fun scoreLayout() {
        val p = ScoreLayout(ScoreFit.PAGE, 1.4, 1000.0, 700.0, null)
        assertEquals(500.0, p.width, 1e-6); assertEquals(250.0, p.columns[0].x, 1e-6)
        val c = ScoreLayout(ScoreFit.COLUMNS, 1.4, 1000.0, 700.0, 0.5)
        assertEquals(2, c.columns.size)
        val b = c.box(listOf(0.0, 0.6, 0.5, 0.7))
        assertTrue(b.x > 500 && b.y > 0 && b.y + b.height < 700)
        assertEquals(ScoreLayout(ScoreFit.PAGE, 1.4, 1000.0, 700.0, null).width, ScoreLayout(ScoreFit.COLUMNS, 1.4, 1000.0, 700.0, null).width)
        // 줄 사이(0.4~0.6)에 가사(0.42~0.48)가 있으면 그 아래 빈 곳에서 나눔
        val split = ScoreLayout.split(listOf(listOf(0.0, 0.2, 1.0, 0.4), listOf(0.0, 0.6, 1.0, 0.8)), 200, 1000) { y0, n ->
            IntArray(n * 200) { if ((y0 + it / 200) in 420..480) 0 else 255 }
        }
        assertTrue(assertNotNull(split) in 0.5..0.6, "$split")
        assertNull(ScoreLayout.split(listOf(listOf(0.0, 0.2, 1.0, 0.4)), 10, 10) { _, _ -> null })
    }
}
