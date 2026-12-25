package app.kampala.accomp.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail

object TestSongs {
    private fun dir(name: String) = File(TestSongs::class.java.getResource("/$name")!!.toURI())
    fun names(): List<String> = dir("songs").list()!!.filter { it.endsWith(".json") }.sorted()
    fun load(name: String): Song = Song.parse(File(dir("songs"), name).readText())
    fun golden(name: String): JsonObject = Json.parseToJsonElement(File(dir("golden"), name).readText()).jsonObject
}

/**
 * 맥(Swift)이 만든 기준 음 목록(tools/golden/make_golden.sh)과 Kotlin이 만든 음이 걸음마다 같은지 본다.
 * 같은 곡·같은 조작이면 마디 순서, 박 수, 음(악기·음 높이·세기·시작·길이·누름·뗌)이 모두 같아야 한다.
 */
class GoldenTest {
    @Test fun matchesMacForAllSongs() {
        var compared = 0
        for (name in TestSongs.names()) {
            val song = TestSongs.load(name)
            for (sc in TestSongs.golden(name)["scenarios"]!!.jsonArray) {
                compareScenario(song, sc.jsonObject, "$name / ${sc.jsonObject.str("name")}")
                compared++
            }
        }
        assertTrue(compared >= 7 * 6, "비교한 시나리오 $compared 개")
    }

    private fun JsonObject.str(k: String) = this[k]!!.jsonPrimitive.content
    private fun JsonObject.int(k: String) = this[k]!!.jsonPrimitive.int
    private fun JsonObject.bool(k: String) = this[k]!!.jsonPrimitive.boolean

    private fun compareScenario(song: Song, sc: JsonObject, label: String) {
        fun sectionBar(k: Int) = song.sections[if (k < 0) song.sections.size + k else k].start
        val start = sc["start"]?.jsonObject
        val seq = Sequencer(song, Conductor(song, intro = sc.bool("intro") && start == null),
            Dynamics.entries[sc.int("dynamics")], sc.int("transpose"), sc.bool("melodyOn"), sc.bool("melodyOnly"))
        val c = seq.conductor
        start?.get("section")?.let { c.request(sectionBar(it.jsonPrimitive.int), atPhraseEnd = false) }
        start?.get("cue")?.let { val cue = song.cues!![it.jsonPrimitive.int]; c.request(cue.bar, false, song.startBeat(cue)) }
        val actions = sc["actions"]!!.jsonArray.map { it.jsonObject }
        val expected = sc["steps"]!!.jsonArray

        fun apply(i: Int) {
            for (a in actions.filter { it.int("at") == i }) when (a.str("op")) {
                "request" -> c.request(sectionBar(a.int("section")), a.bool("phrase"))
                "loop" -> c.loop = a.bool("on")
                "dynamics" -> seq.dynamics = Dynamics.entries[a.int("value")]
                "cancel" -> c.cancel()
                "keyUp" -> seq.pendingShift = a.int("value")
                "ending" -> c.requestEnding()
                "cue" -> { val cue = song.cues!![a.int("index")]; c.request(cue.bar, false, song.startBeat(cue)) }
                else -> fail("모르는 op ${a.str("op")}")
            }
        }

        for ((i, exp) in expected.withIndex()) {
            apply(i)
            val step = seq.step() ?: fail("$label: ${i}걸음에서 Kotlin이 먼저 끝남")
            val e = exp.jsonObject
            assertEquals(e.int("bar"), step.bar, "$label: ${i}걸음 마디")
            assertEquals(e["beats"]!!.jsonPrimitive.double, step.beats, 1e-9, "$label: ${i}걸음 박 수")
            val evs = e["events"]!!.jsonArray
            assertEquals(evs.size, step.events.size, "$label: ${i}걸음(${step.bar}마디) 음 개수")
            for ((j, ev) in evs.withIndex()) {
                val x = (ev as JsonArray).map { it.jsonPrimitive }
                val n = step.events[j]
                val ok = x[0].content == n.part.name.lowercase() && x[1].int == n.note && x[2].int == n.velocity &&
                    abs(x[3].double - n.start) < 1e-9 && abs(x[4].double - n.length) < 1e-9 &&
                    x[5].boolean == n.attack && x[6].boolean == n.release
                assertTrue(ok, "$label: ${i}걸음(${step.bar}마디) ${j}번째 음 맥=$x 안드로이드=$n")
            }
        }
        // 맥에서 끝난 곳에서 Kotlin도 끝나야 함(최대 걸음 수에 닿은 경우 제외)
        if (expected.size < 400) { apply(expected.size); assertEquals(null, seq.step(), "$label: 맥은 ${expected.size}걸음에서 끝남") }
    }
}
