package app.kampala.accomp.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.kampala.accomp.audio.Player
import app.kampala.accomp.core.Song
import app.kampala.accomp.core.words

private val Blue = Color(0xFF1E6FD9)
private val Green = Color(0xFF2E9E44)
private const val HOLD_MS = 700L // 맥과 같은 0.7초

/**
 * 원본 악보 위의 마디를 눌러 이동(맥 ScoreView). 너비에 맞춰 키우고 손가락으로 위아래를 넘긴다(자동 스크롤 없음).
 * 맥의 휠 대신: 한 손가락 스크롤, 두 손가락 벌리기·오므리기로 1~4배 확대(확대하면 좌우로도 넘김).
 */
@Composable
fun ScoreView(image: ImageBitmap, boxes: List<List<Double>>, player: Player, opacity: Float, cues: Map<Int, String>, modifier: Modifier = Modifier) {
    var zoom by remember { mutableFloatStateOf(1f) }
    BoxWithConstraints(modifier) {
        val w = maxWidth * zoom
        val h = w * image.height.toFloat() / maxOf(1, image.width)
        Box(
            Modifier.fillMaxSize()
                .pointerInput(Unit) { // 두 손가락일 때만 확대(한 손가락은 스크롤·마디 누르기로 넘김)
                    awaitEachGesture {
                        do {
                            val e = awaitPointerEvent(PointerEventPass.Initial)
                            if (e.changes.count { it.pressed } >= 2) {
                                zoom = (zoom * e.calculateZoom()).coerceIn(1f, 4f)
                                e.changes.forEach { it.consume() }
                            }
                        } while (e.changes.any { it.pressed })
                    }
                }
                .verticalScroll(rememberScrollState())
                .horizontalScroll(rememberScrollState()),
        ) {
            Box(Modifier.size(w, h)) {
                Image(image, null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds, alpha = opacity)
                boxes.forEachIndexed { i, b ->
                    BarCell(i + 1, player, cues[i + 1],
                        Modifier.offset(w * b[0].toFloat(), h * b[1].toFloat()).size(w * (b[2] - b[0]).toFloat(), h * (b[3] - b[1]).toFloat()))
                }
            }
        }
    }
}

/**
 * 마디 칸: 파란 테두리(2), 누른 곳(이동 예약) 붉은 테두리(6), 지금 마디는 옅게 칠함.
 * 왼쪽 위에 칸 번호(파란 바탕). 시작 지점(cues) 마디는 그 옆에 초록 ▶ 표시, 0.7초 이상 누르면 녹색으로 칠해지고 그 지점부터 시작.
 */
@Composable
private fun BarCell(bar: Int, player: Player, cueName: String?, modifier: Modifier) {
    val current = player.currentBar == bar
    val target = player.pending?.bar == bar
    val fill = when {
        player.cueBar == bar -> Green.copy(alpha = 0.35f)
        current -> MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
        else -> Color.Transparent
    }
    Box(
        modifier.background(fill)
            .border(if (target) 6.dp else 2.dp, if (target) Color.Red else Blue.copy(alpha = 0.7f))
            .pointerInput(bar, cueName) { tapOrHold(cueName != null, { player.tap(bar) }, { player.hold(bar) }) },
    ) {
        // 칸 번호(앱이 인식한 순서 = 곡 파일 마디 번호, 악보에 인쇄된 마디 번호와 다를 수 있음) + 시작 지점 이름
        Row(Modifier.padding(3.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            Text("$bar", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.background(Blue.copy(alpha = 0.75f), RoundedCornerShape(3.dp)).padding(horizontal = 4.dp))
            if (cueName != null) {
                Text("▶ $cueName", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.background(Green, RoundedCornerShape(3.dp)).padding(horizontal = 4.dp))
            }
        }
    }
}

private object Cancelled

/** 짧게 누르면 tap, 시작 지점 마디는 0.7초 이상 누르면 hold. 스크롤로 움직이면 아무것도 안 함 */
private suspend fun androidx.compose.ui.input.pointer.PointerInputScope.tapOrHold(canHold: Boolean, tap: () -> Unit, hold: () -> Unit) {
    awaitEachGesture {
        awaitFirstDown()
        if (!canHold) {
            waitForUpOrCancellation()?.let { it.consume(); tap() }
            return@awaitEachGesture
        }
        val up = withTimeoutOrNull(HOLD_MS) { waitForUpOrCancellation() ?: Cancelled }
        when (up) {
            null -> { // 0.7초가 지남
                hold()
                do { val e = awaitPointerEvent(); e.changes.forEach { it.consume() } } while (e.changes.any { it.pressed })
            }
            Cancelled -> {}
            is androidx.compose.ui.input.pointer.PointerInputChange -> { up.consume(); tap() }
        }
    }
}

/** 구간별 마디 칸(악보 그림의 마디 위치가 없는 곡용, 맥 BarGrid). 누르면 이동 예약(정지 중이면 그 마디부터 재생) */
@Composable
fun BarGrid(song: Song, player: Player, modifier: Modifier = Modifier) {
    Column(modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        song.sections.forEachIndexed { i, section ->
            val start = section.start
            val end = if (i + 1 < song.sections.size) song.sections[i + 1].start - 1 else song.bars.size
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(section.name, Modifier.width(70.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    (start..end).chunked(4).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { row.forEach { GridCell(song, it, player) } }
                    }
                }
            }
        }
    }
}

@Composable
private fun GridCell(song: Song, bar: Int, player: Player) {
    val current = player.currentBar == bar
    val target = player.pending?.bar == bar
    val chords = words(song.bars[bar - 1]).filter { it != "." }.joinToString(" ")
    Row(
        Modifier.width(150.dp)
            .background(if (current) MaterialTheme.colorScheme.primary.copy(alpha = 0.35f) else Color.Gray.copy(alpha = 0.08f), RoundedCornerShape(6.dp))
            .border(3.dp, if (target) Color(0xFFFF9500) else Color.Transparent, RoundedCornerShape(6.dp))
            .pointerInput(bar) { tapOrHold(false, { player.tap(bar) }, {}) }
            .padding(horizontal = 8.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("$bar", fontSize = 11.sp, color = Color.Gray, modifier = Modifier.width(22.dp))
        Text(chords, fontWeight = FontWeight.Medium, maxLines = 1, modifier = Modifier.fillMaxWidth())
    }
}
