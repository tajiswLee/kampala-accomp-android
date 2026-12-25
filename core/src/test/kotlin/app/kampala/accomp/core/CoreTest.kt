package app.kampala.accomp.core

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** 맥 Tests/AccompCoreTests/CoreTests.swift를 옮긴 것(재생기·음원 시험은 A2·A4에서). */
class CoreTest {
    private fun chord(s: String) = Chord.parse(s)!!

    @Test fun chordParsing() {
        assertEquals(listOf(0, 4, 7), chord("A").intervals)
        val fsm7 = chord("F#m7")
        assertTrue(fsm7.root == 6 && fsm7.intervals == listOf(0, 3, 7, 10))
        val slash = chord("E/G#")
        assertTrue(slash.root == 4 && slash.bass == 8)
        assertTrue(chord("Bbmaj7").root == 10 && chord("Bbmaj7").intervals == listOf(0, 4, 7, 11))
        assertEquals(listOf(0, 3, 6, 10), chord("Bm7b5").intervals)
        assertNull(Chord.parse("H"))
        assertNull(Chord.parse("A/X"))
    }

    @Test fun barParsing() {
        val bar = Bar.parse("A . E/G# F#m7")
        assertEquals(4, bar.beats)
        assertEquals(listOf(0, 2, 3), bar.segments.map { it.startBeat })
        assertEquals(listOf(2, 1, 1), bar.segments.map { it.beats })
        assertEquals(2, Bar.parse("D .").beats)
    }

    @Test fun arrangerFillsBar() {
        val notes = Arranger().notes(Bar.parse("A . E/G# ."), 0)
        assertTrue(notes.all { it.start >= 0 && it.start + it.length <= 4 })
        // 왼손 8분음 8개 (오른손 화음은 3음씩 2번)
        assertEquals(8 + 3 * 2, notes.count { it.part == NoteEvent.Part.PIANO })
        // 슬래시 코드 → 베이스는 G#
        assertEquals(listOf(33, 44), notes.filter { it.part == NoteEvent.Part.BASS }.map { it.note })
        assertTrue(notes.any { it.part == NoteEvent.Part.PAD })
        // 조옮김 +2 → A가 B로
        assertEquals(listOf(35, 35), Arranger().notes(Bar.parse("A . . ."), 2).filter { it.part == NoteEvent.Part.BASS }.map { it.note })
    }

    @Test fun voiceLeadingMovesLittle() {
        var prev = emptyList<Int>()
        for (name in listOf("A", "E/G#", "F#m7", "D", "E", "A")) {
            val c = chord(name)
            val pcs = c.intervals.map { (c.root + it) % 12 }
            val v = Arranger.voice(pcs, prev)
            assertEquals(pcs.toSet(), v.map { it % 12 }.toSet(), "$name $v")
            assertTrue(v.all { it in 55..76 }, "$name $v")
            if (prev.isNotEmpty()) {
                val move = v.maxOf { n -> prev.minOf { abs(it - n) } }
                assertTrue(move <= 4, "$name: $prev → $v")
            }
            prev = v
        }
    }

    @Test fun sampleSongLoads() {
        val song = TestSongs.load("주님의 선하심.json")
        assertEquals(36, song.bars.size)
        assertEquals(28 + 8 + 8, song.playOrder.size)
        assertEquals(2, song.bar(3).beats)
        assertEquals("후렴", song.sectionName(12))
        assertTrue((1..36).all { song.bar(it).segments.isNotEmpty() && song.bar(it).segments[0].startBeat == 0 })
    }

    @Test fun savingKeepsFileShape() {
        val text = "{\r\n  \"tempo\": 77,\r\n  \"transpose\" : 0, \"key\": \"A\", \"title\": \"tempo\", \"format\": 1,\r\n  \"sections\": [], \"order\": [[1, 1]], \"bars\": [\"A .\"]\r\n}"
        assertEquals(text.replace("77", "70"), Song.withValue(text, "tempo", "70"))
        assertEquals(text.replace("\"transpose\" : 0", "\"transpose\": -2"), Song.withValue(text, "transpose", "-2"))
        assertEquals(true, Song.parse(Song.withValue(text, "introOn", "true")).introOn) // 없던 항목은 새로 넣음
        assertTrue(runCatching { Song.withValue(text, "tempo", "7000") }.isFailure)     // 읽을 수 없게 될 값은 쓰지 않음
    }


    @Test fun melodyParsing() {
        assertEquals(MelodyNote.Parsed(61, 0.75, true), MelodyNote.parse("C#4:8.~"))
        assertNull(MelodyNote.parse("r:4")!!.pitch)
        assertEquals(58, MelodyNote.parse("Bb3:8t")!!.pitch)
        assertNull(MelodyNote.parse("H4:4"))
        val song = Song(format = 1, title = "t", key = "A", tempo = 60.0, transpose = 0, sections = emptyList(),
            bars = listOf("A . . .", "A . . ."), order = listOf(listOf(1, 2)),
            melody = listOf("r:2 r:8 A3:16 A3:16~ A3:16 C#4:8 C#4:16~", "C#4:4 r:2."))
        val bar1 = song.melodyNotes(1)
        assertEquals(listOf(57, 57, 61, 61), bar1.map { it.pitch })
        assertEquals(0.5, bar1[1].length)
        assertTrue(bar1.last().tieOut && bar1.last().length == 0.25)
        // 마디를 넘는 붙임줄: 다음 마디 첫 음을 다시 누르지 않음
        val a = Arranger()
        val e1 = a.melody(bar1, 0)
        assertTrue(!e1.last().release && a.heldMelody == 73)
        val e2 = a.melody(song.melodyNotes(2), 0)
        assertTrue(e2.size == 1 && !e2[0].attack && e2[0].release && e2[0].length == 1.0)
        assertNull(a.heldMelody)
        // 이동해서 다른 음이 오면 이어진 음은 마디 시작에서 뗀다
        val b = Arranger()
        b.melody(bar1, 0)
        val jumped = b.melody(listOf(MelodyNote(69, 0.0, 1.0)), 0)
        assertTrue(jumped.map { it.attack } == listOf(false, true) && jumped[0].note == 73 && jumped[0].length == 0.0)
    }

    @Test fun sampleSongMelodyFillsBars() {
        val song = TestSongs.load("주님의 선하심.json")
        assertEquals(36, song.melody?.size)
        for (n in 1..36) {
            assertTrue(song.melodyNotes(n).all { it.end <= song.bar(n).beats + 1e-9 && it.pitch in 57..74 }, "${n}마디")
        }
    }

    // 주님의 선하심 구조: 1절 1-10, 후렴 11-18, 2절 19-28, 브리지 29-36, 순서 1-28 → 11-18 → 29-36
    private fun structureSong() = Song(format = 1, title = "t", key = "A", tempo = 60.0, transpose = 0,
        sections = listOf(Song.Section("1절", 1), Song.Section("후렴", 11), Song.Section("2절", 19), Song.Section("브리지", 29)),
        bars = List(36) { "A . . ." }, order = listOf(listOf(1, 28), listOf(11, 18), listOf(29, 36)), introBars = listOf(33, 36))

    private fun play(c: Conductor, n: Int): List<Int> = (0 until n).mapNotNull { (c.next() as? Conductor.Step.Bar)?.number }

    @Test fun conductorFollowsOrder() {
        val c = Conductor(structureSong())
        assertEquals((1..28) + (11..18) + (29..36), play(c, 44))
        assertNull(c.next())
    }

    @Test fun conductorJumpAtBarEnd() {
        val c = Conductor(structureSong())
        play(c, 5)
        c.request(11, atPhraseEnd = false)
        assertEquals(listOf(11, 12, 13), play(c, 3))
        assertEquals("2절", c.after(Conductor.Jump(10, false)))
    }

    @Test fun conductorJumpAtPhraseEnd() {
        val c = Conductor(structureSong())
        play(c, 2)
        c.request(11, atPhraseEnd = true)
        assertEquals(listOf(3, 4, 11, 12), play(c, 4))
        val d = Conductor(structureSong())
        play(d, 9)
        d.request(29, atPhraseEnd = true)
        assertEquals(listOf(10, 29), play(d, 2))
    }

    @Test fun conductorOccurrenceRule() {
        val c = Conductor(structureSong())
        play(c, 22)
        c.request(11, atPhraseEnd = false)
        assertEquals(28, c.pending?.index)
        assertEquals("브리지", c.after(c.pending!!))
        assertEquals((11..18) + 29, play(c, 9))
        val d = Conductor(structureSong())
        play(d, 41)
        d.request(11, atPhraseEnd = false)
        assertEquals((11..18) + 29, play(d, 9))
        d.request(15, atPhraseEnd = false); d.request(15, atPhraseEnd = false)
        assertNull(d.pending)
    }

    @Test fun conductorLoopEndingIntro() {
        val c = Conductor(structureSong())
        play(c, 12)
        c.loop = true
        assertEquals(listOf(13, 14, 15, 16, 17, 18, 11, 12), play(c, 8))
        c.loop = false
        c.requestEnding()
        assertEquals(Conductor.Step.Ending, c.next())
        assertNull(c.next())
        assertEquals(listOf(33, 34, 35, 36, 1, 2), play(Conductor(structureSong(), intro = true), 6))
        val j = Conductor(structureSong())
        j.request(29, atPhraseEnd = true)
        assertEquals(listOf(29, 30), play(j, 2))
    }

    @Test fun dynamicsChangeDensity() {
        val bar = Bar.parse("A . . .")
        val soft = Arranger().notes(bar, 0, Dynamics.SOFT)
        val normal = Arranger().notes(bar, 0, Dynamics.NORMAL)
        val full = Arranger().notes(bar, 0, Dynamics.FULL)
        fun piano(l: List<NoteEvent>) = l.filter { it.part == NoteEvent.Part.PIANO }
        assertFalse(soft.any { it.part == NoteEvent.Part.BASS })
        assertEquals(4, piano(soft).size)
        assertTrue(piano(full).size > piano(normal).size)
        assertTrue(piano(full).maxOf { it.velocity } > piano(normal).maxOf { it.velocity })
        val end = Arranger().ending("A", 2)
        assertTrue(end.any { it.part == NoteEvent.Part.BASS && it.note == 35 && it.length == 4.0 })
        assertTrue(end.all { it.start + it.length <= 4 })
    }

    @Test fun transposeMovesChordsAndMelody() {
        val bar = Bar.parse("A . . .")
        val up = Arranger().notes(bar, 2).filter { it.part == NoteEvent.Part.PIANO }.map { it.note % 12 }.toSet()
        val base = Arranger().notes(bar, 0).filter { it.part == NoteEvent.Part.PIANO }.map { (it.note + 2) % 12 }.toSet()
        assertEquals(base, up)
        assertEquals(61 + 12 + 2, Arranger().melody(listOf(MelodyNote(61, 0.0, 1.0)), 2)[0].note)
    }

    @Test fun cueStartsAtPickup() {
        val song = Song(format = 1, title = "t", key = "Bb", tempo = 76.0, transpose = 0, sections = listOf(Song.Section("절", 1)),
            bars = listOf("Bb . . .", "Bb . Bb/D ."), order = listOf(listOf(1, 2)),
            melody = listOf("Bb3:1", "Bb3:2 r:4 Bb4:8 A4:8"), cues = listOf(Song.Cue(bar = 2, beat = null, name = "후렴")))
        assertEquals(3, song.startBeat(song.cue(2)!!))
        assertEquals(1, song.startBeat(Song.Cue(bar = 2, beat = 2)))
        assertNull(song.cue(1))
        val c = Conductor(song)
        c.request(2, atPhraseEnd = false, fromBeat = 3)
        assertEquals(Conductor.Step.Partial(2, 3), c.next())
        assertNull(c.next())
    }

    // 그가 오신 이유: 37마디 "G4:2. r:4"에서 17마디(1박) "r:8 D4:8 G4:8 B4:8"로 → 37마디 끝 1박, 17마디 앞 반 박을 건너뜀(맥 cueSkipsRests와 같음)
    private val skipSong = Song(format = 1, title = "t", key = "G", tempo = 60.0, transpose = 0, sections = listOf(Song.Section("후렴", 1)),
        bars = listOf("D .", "G . . ."), order = listOf(listOf(1, 2)),
        melody = listOf("r:8 D4:8 G4:8 B4:8", "G4:2. r:4"), cues = listOf(Song.Cue(bar = 1, beat = 1, name = "후렴")))

    @Test fun cueSkipsRests() {
        val song = skipSong
        assertEquals(0.5, song.leadingRest(1, 0.0))
        assertEquals(0.0, song.leadingRest(1, 1.0))   // 그 박에 음이 있으면 0
        assertEquals(0.0, song.leadingRest(2, 1.0))   // 앞에서 울리던 음이 이어지면 0
        assertEquals(0.0, song.leadingRest(2, 3.0))   // 뒤에 음이 없으면 0
        assertEquals(1.0, song.trailingRest(2))
        assertEquals(0.0, song.trailingRest(1))
        val c = Conductor(song)
        c.request(2, atPhraseEnd = false)
        assertEquals(Conductor.Step.Bar(2), c.next())
        assertTrue(!c.willJumpToCueAfterCurrent)
        c.request(1, atPhraseEnd = false, fromBeat = song.startBeat(song.cues!![0]))
        assertTrue(c.willJumpToCueAfterCurrent)
        assertEquals(Conductor.Step.Partial(1, 0), c.next())
        c.request(2, atPhraseEnd = false)
        assertTrue(!c.willJumpToCueAfterCurrent)
    }

    @Test fun schedulerCutsTailBeforeCue() {
        // 1박 = 1000샘플. 1마디(2박) 0~2000, 2마디(4박) 2000~6000. 2마디 중에 시작 지점(1마디 1박)을 누르면
        // 2마디는 3박(5000)에서 끊기고, 1마디는 앞 반 박을 건너뛰어 5000에 바로 D4(멜로디 한 옥타브 위 74), 1.5박 뒤(6500) 2마디
        val s = Scheduler(skipSong, 1000.0, startFrame = 0.0, countIn = false, melodyOn = true, random = kotlin.random.Random(1))
        val all = ArrayList<Scheduler.Event>()
        all += s.due(100.0); all += s.due(2100.0)
        assertEquals(2, s.labelAt(2000.0))
        s.conductor.request(1, atPhraseEnd = false, fromBeat = skipSong.startBeat(skipSong.cues!![0]))
        all += s.due(4900.0)
        all += s.due(5100.0)
        assertEquals(1, s.labelAt(5000.0))
        all += s.due(6600.0)
        assertEquals(2, s.labelAt(6500.0))
        val mel = all.filter { it.channel == Scheduler.Channel.MELODY }
        // 누름: 1마디 D4·G4·B4(반 박 쉼 뒤 500부터), 2마디 G4(2000), 시작 지점은 쉼 없이 끊은 곳(5000)에 바로 D4, 1.5박 뒤 2마디 G4(6500)
        assertEquals(listOf(74 to 500.0, 79 to 1000.0, 83 to 1500.0, 79 to 2000.0, 74 to 5000.0, 79 to 5500.0, 83 to 6000.0, 79 to 6500.0),
            mel.filter { it.status == 0x90 }.map { it.data1 to it.frame })
        // 2마디 G4(점2분, 원래 4999에 뗌)는 끊는 곳 20ms 앞(4980)에 뗌
        assertEquals(4980.0, mel.first { it.status == 0x80 && it.data1 == 79 && it.frame > 2000.0 }.frame)
    }

    @Test fun drumPattern() {
        assertTrue(Arranger.drums(4, Dynamics.SOFT, fill = true, crash = true).isEmpty())
        val normal = Arranger.drums(4, Dynamics.NORMAL, fill = false, crash = false)
        assertEquals(listOf(0.0, 2.0), normal.filter { it.note == 36 }.map { it.start })
        assertEquals(listOf(1.0, 3.0), normal.filter { it.note == 37 }.map { it.start })
        assertEquals(8, normal.count { it.note == 42 })
        assertTrue(normal.all { it.part == NoteEvent.Part.DRUMS })
        val fill = Arranger.drums(4, Dynamics.FULL, fill = true, crash = true)
        assertEquals(listOf(3.0, 3.25, 3.5, 3.75), fill.filter { it.start >= 3 }.map { it.start })
        assertTrue(fill.any { it.note == 49 && it.start == 0.0 })
        assertEquals(listOf(2.0), Arranger.drums(3, Dynamics.NORMAL, fill = false, crash = false).filter { it.note == 37 }.map { it.start })
    }

    @Test fun allSongsLoad() {
        // 시험 곡 12개(목록 셋 형식 7 + 마디 묶음 measures 형식 5)가 모두 읽히고, 모든 마디의 박 수가 1 이상
        val names = TestSongs.names()
        assertEquals(12, names.size)
        for (name in names) {
            val song = TestSongs.load(name)
            assertNotNull(song.title)
            assertTrue((1..song.bars.size).all { song.bar(it).beats > 0 }, name)
        }
    }

    /** 맥 measuresFormat: 마디 묶음(measures)은 bars·melody·barBoxes로 풀려 목록 셋 형식과 같은 곡이 됨 */
    @Test fun measuresFormat() {
        val head = """"format": 1, "title": "t", "key": "A", "tempo": 72, "transpose": 0, "sections": [{"name": "절", "start": 1}], "order": [[1, 2]]"""
        fun song(rest: String) = Song.parse("{$head, $rest}")
        val grouped = song(""""measures": [{"n": 1, "bar": "A . . .", "melody": "A4:1", "box": [0.1, 0.1, 0.5, 0.2]}, {"n": 2, "bar": "D . E .", "melody": "B4:2 C#5:2", "box": [0.5, 0.1, 0.9, 0.2]}]""")
        val lists = song(""""bars": ["A . . .", "D . E ."], "melody": ["A4:1", "B4:2 C#5:2"], "barBoxes": [[0.1, 0.1, 0.5, 0.2], [0.5, 0.1, 0.9, 0.2]]""")
        assertEquals(lists, grouped)
        val bare = song(""""measures": [{"n": 1, "bar": "A . . ."}, {"n": 2, "bar": "D .", "melody": "", "box": [0, 0, 1, 1]}]""")
        assertNull(bare.melody); assertNull(bare.barBoxes); assertEquals(listOf("A . . .", "D ."), bare.bars)
        val e = runCatching { song(""""measures": [{"n": 1, "bar": "A . . ."}, {"n": 3, "bar": "D ."}]""") }.exceptionOrNull()
        assertTrue(e is IllegalArgumentException && e.message!!.contains("2번째"))
    }
}
