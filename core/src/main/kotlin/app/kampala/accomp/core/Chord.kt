package app.kampala.accomp.core

/** 코드 기호 하나. 음 높이는 피치 클래스(C=0 … B=11). 맥 Chord.swift와 같은 규칙. */
data class Chord(
    val name: String,
    val root: Int,
    val bass: Int,
    /** 근음 기준 반음 간격(근음 0 포함). */
    val intervals: List<Int>,
) {
    companion object {
        /** 읽을 수 없는 기호면 null */
        fun parse(name: String): Chord? {
            val parts = name.split("/", limit = 2)
            val (root, rest) = note(parts[0]) ?: return null
            var bass = root
            if (parts.size == 2) {
                val (b, tail) = note(parts[1]) ?: return null
                if (tail.isNotEmpty()) return null
                bass = b
            }
            return Chord(name, root, bass, intervals(rest))
        }

        private val letters = mapOf('C' to 0, 'D' to 2, 'E' to 4, 'F' to 5, 'G' to 7, 'A' to 9, 'B' to 11)

        internal fun note(s: String): Pair<Int, String>? {
            val base = s.firstOrNull()?.let { letters[it] } ?: return null
            var rest = s.substring(1)
            var pc = base
            if (rest.startsWith("#")) { pc += 1; rest = rest.substring(1) }
            else if (rest.startsWith("b")) { pc -= 1; rest = rest.substring(1) }
            return ((pc + 12) % 12) to rest
        }

        /** 코드 종류 → 근음 기준 간격. 괄호는 무시: "7(b9)" = "7b9". 큰 M은 maj: "M7" = "maj7" */
        internal fun intervals(q: String): List<Int> {
            var s = q.filter { it !in "() ," }.replace("maj", "M").replace("min", "m")
            if (s == "5") return listOf(0, 7)
            val dim = "dim" in s
            s = s.replace("dim", "o").replace("aug", "+")
            var third = 4
            var fifth = 7
            if (s.startsWith("m") || s.startsWith("-") || dim) third = 3
            if (dim || "b5" in s) fifth = 6
            if ("+" in s || "#5" in s) fifth = 8
            if ("sus2" in s) third = 2 else if ("sus" in s) third = 5
            val tones = mutableListOf(0, third, fifth)
            // 7음. 9·11·13은 add가 없으면 7음을 품음
            val has6 = "6" in s
            val high = "9" in s || "11" in s || "13" in s
            if ("M7" in s || "M9" in s || "M11" in s || "M13" in s) tones += 11
            else if ("o7" in s) tones += 9
            else if ("7" in s || (high && "add" !in s && !has6)) tones += 10
            else if (has6) tones += 9
            // 덧붙는 음
            if ("b9" in s) tones += 13 else if ("#9" in s) tones += 15 else if ("9" in s) tones += 14
            else if ("2" in s && "sus2" !in s) tones += 14 // C2 = Cadd2
            if ("#11" in s) tones += 18 else if ("11" in s || s == "4" || "add4" in s) tones += 17
            if ("b13" in s) tones += 20 else if ("13" in s) tones += 21
            return tones
        }
    }

    /** 오른손이 잡을 음(넷까지). 음이 많으면 5음, 그다음 근음(왼손·베이스가 침)을 뺌. 바뀐 5음(b5·#5)은 남김 */
    val handIntervals: List<Int> get() {
        val t = intervals.toMutableList()
        if (t.size > 4) t.remove(7)
        if (t.size > 4) t.removeAt(0)
        return t
    }
}
