package app.kampala.accomp.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.kampala.accomp.core.Chord
import app.kampala.accomp.core.Song
import app.kampala.accomp.core.words
import java.util.UUID

/** 세트리스트의 한 줄(맥 SetItem). 같은 곡을 두 번 넣을 수 있어 id를 따로 둠. 곡 폴더 안의 파일 이름만 기억함 */
data class SetItem(val file: String, val id: String = UUID.randomUUID().toString()) {
    val title get() = file.removeSuffix(".json")
}

/** 페달(또는 ← → · Page Up/Down 키)에 줄 수 있는 동작(맥 PedalAction). 책장 넘김용 블루투스 페달은 이 키들을 보냄 */
enum class PedalAction(val label: String) {
    NONE("쓰지 않음"), PLAY_PAUSE("재생 / 일시 정지"), NEXT_SECTION("다음 구간으로"), REPEAT_SECTION("지금 구간 한 번 더"), CUE("시작 지점(▶)으로"),
    ENDING("엔딩"), KEY_UP("다음 구간부터 반음 올리기"), NEXT_SONG("세트리스트 다음 곡"), PREVIOUS_SONG("세트리스트 이전 곡");
    companion object { fun of(name: String?) = entries.firstOrNull { it.name == name } }
}

/** 점검 결과 한 곡 */
data class SongCheck(val name: String, val problems: List<String>)

/** 곡 하나를 미리 확인: 열리는지, 악보 그림과 마디 칸이 있는지, 못 읽는 코드가 있는지(맥 AppModel.problems). src가 null이면 파일 없음 */
fun songProblems(src: SongSource?): List<String> {
    src ?: return listOf("곡 폴더에 파일이 없습니다")
    return runCatching {
        val s = Song.parse(src.readText())
        buildList {
            val source = s.source
            if (source == null) add("악보 그림이 없습니다(마디 칸 목록으로 보임)")
            else {
                if (!runCatching { src.hasImage(source) }.getOrDefault(false)) add("악보 그림($source)을 열 수 없습니다")
                if (s.barBoxes?.size != s.bars.size) add("악보에 마디 칸 위치가 없어 마디를 누를 수 없습니다")
            }
            val unknown = s.bars.flatMap(::words).filter { it != "." && Chord.parse(it) == null }.toSortedSet()
            if (unknown.isNotEmpty()) add("읽지 못하는 코드: ${unknown.joinToString(", ")}")
        }
    }.getOrElse { listOf("열 수 없습니다: ${it.message}") }
}

/** 예배 전 점검 결과 창. checks가 null이면 확인하는 중 */
@Composable
fun CheckDialog(checks: List<SongCheck>?, onDismiss: () -> Unit) {
    val bad = checks?.count { it.problems.isNotEmpty() } ?: 0
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(if (checks == null) "확인하는 중…" else if (bad == 0) "모두 문제없습니다" else "확인할 것이 ${bad}개 있습니다",
                color = if (checks == null) Color.Unspecified else if (bad == 0) Color(0xFF2E9E44) else Color(0xFFE08600))
        },
        text = {
            LazyColumn(Modifier.heightIn(max = 440.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(checks.orEmpty()) { c ->
                    Column {
                        Text((if (c.problems.isEmpty()) "✓ " else "! ") + c.name, fontWeight = if (c.problems.isEmpty()) FontWeight.Normal else FontWeight.SemiBold)
                        c.problems.forEach { Text(it, fontSize = 12.sp, color = Color(0xFFE08600), modifier = Modifier.padding(start = 18.dp)) }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("닫기") } },
    )
}
