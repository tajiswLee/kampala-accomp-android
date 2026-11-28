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

        internal fun intervals(q: String): List<Int> {
            val isMaj = q.startsWith("maj")
            var third = 4
            var fifth = 7
            if (q.startsWith("m") && !isMaj) third = 3
            if ("dim" in q) { third = 3; fifth = 6 }
            if ("aug" in q || "+" in q) fifth = 8
            if ("b5" in q) fifth = 6
            if ("sus4" in q) third = 5 else if ("sus2" in q) third = 2
            val tones = mutableListOf(0, third, fifth)
            if ("maj7" in q || "maj9" in q) tones += 11
            else if ("dim7" in q) tones += 9
            else if ("7" in q || ("9" in q && "add" !in q)) tones += 10
            else if ("6" in q) tones += 9
            if ("9" in q) tones += 14
            return tones
        }
    }
}
