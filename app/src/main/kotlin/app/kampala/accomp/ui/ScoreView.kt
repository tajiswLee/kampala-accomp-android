package app.kampala.accomp.ui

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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.kampala.accomp.audio.Player
import app.kampala.accomp.core.ScoreFit
import app.kampala.accomp.core.ScoreLayout
import app.kampala.accomp.core.Song
import androidx.compose.foundation.Canvas
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlin.math.roundToInt
import app.kampala.accomp.core.words

private val Blue = Color(0xFF1E6FD9)
private val Green = Color(0xFF2E9E44)
private const val HOLD_MS = 700L // 맥과 같은 0.7초

/**
 * 원본 악보 위의 마디를 눌러 이동(맥 ScoreView). 너비에 맞춰 키우고 손가락으로 위아래를 넘긴다(자동 스크롤 없음).
 * 맥의 휠 대신: 한 손가락 스크롤, 두 손가락 벌리기·오므리기로 1~4배 확대(확대하면 좌우로도 넘김).
 */
@Composable
fun ScoreView(image: ImageBitmap, boxes: List<List<Double>>, player: Player, opacity: Float, cues: Map<Int, String>, style: BoxStyle,
              modifier: Modifier = Modifier, fermatas: Set<Int> = emptySet(), fit: ScoreFit = ScoreFit.WIDTH, split: Double? = null) {
    var zoom by remember(image, fit) { mutableFloatStateOf(1f) }
    BoxWithConstraints(modifier) {
        val layout = ScoreLayout(fit, image.height.toDouble() / maxOf(1, image.width), (maxWidth * zoom).value.toDouble(), (maxHeight * zoom).value.toDouble(), split)
        val w = maxWidth * zoom
        val h = layout.contentHeight.toFloat().dp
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
                Canvas(Modifier.fillMaxSize()) { // 그림의 위아래 조각을 왼쪽부터(두 단이면 둘)
                    for (c in layout.columns) {
                        val y0 = (c.top * image.height).roundToInt(); val y1 = (c.bottom * image.height).roundToInt()
                        drawImage(image, IntOffset(0, y0), IntSize(image.width, y1 - y0),
                            IntOffset(c.x.toFloat().dp.roundToPx(), 0),
                            IntSize(layout.width.toFloat().dp.roundToPx(), ((c.bottom - c.top) * layout.height).toFloat().dp.roundToPx()), alpha = opacity)
                    }
                }
                boxes.forEachIndexed { i, b ->
                    val r = layout.box(b)
                    BarCell(i + 1, player, cues[i + 1], i + 1 in fermatas, style,
                        Modifier.offset(r.x.toFloat().dp, r.y.toFloat().dp).size(r.width.toFloat().dp, r.height.toFloat().dp))
                }
            }
        }
    }
}

/** 악보 위 마디 칸 모양(맥 BoxStyle과 같은 5가지, 12/12). 기능(누르기·길게 누르기·예약·시작 지점)은 모두 같음 */
enum class BoxStyle(val label: String) {
    CLASSIC("기존 (진한 테두리)"), THIN("얇은 선"), CORNER("모서리 표시"), STRIP("아래 띠"), TILE("교대 바탕");
    companion object { fun of(name: String?) = entries.firstOrNull { it.name.equals(name, ignoreCase = true) } }
}

private val SBlue = Color(0xFF388ADE)
private val SOrange = Color(0xFFF09E26)
private val SGray = Color(0xFF878780)
private val SGreen = Color(0xFF34C759)
private val CueGreen = Color(0xFF1C9E75)
private val CurrentText = Color(0xFF175EA6)

/**
 * 마디 칸. 왼쪽 위 칸 번호(앱이 인식한 순서 = 곡 파일 마디 번호, 악보에 인쇄된 번호와 다를 수 있음),
 * 시작 지점(cues) 마디는 초록 ▶ 표시, 0.7초 이상 누르면 녹색으로 칠해지고 그 지점부터 시작. 모양은 style(맥과 같음)
 */
@Composable
private fun BarCell(bar: Int, player: Player, cueName: String?, fermata: Boolean, style: BoxStyle, modifier: Modifier) {
    val current = player.currentBar == bar
    val target = player.pending?.bar == bar
    val cue = player.cueBar == bar
    // 칸 바탕 칠(모양 공통): 길게 눌러 고름 초록 > 예약 주황 > 지금 파랑
    fun tint(c: Float, t: Float) = when { cue -> SGreen.copy(alpha = 0.3f); target -> SOrange.copy(alpha = t); current -> SBlue.copy(alpha = c); else -> Color.Transparent }
    Box(modifier.pointerInput(bar, cueName) { tapOrHold(cueName != null, { player.tap(bar) }, { player.hold(bar) }) }) {
        val deco = when (style) {
            BoxStyle.CLASSIC -> Modifier.fillMaxSize()
                .background(if (cue) Green.copy(alpha = 0.35f) else if (current) MaterialTheme.colorScheme.primary.copy(alpha = 0.22f) else Color.Transparent)
                .border(if (target) 6.dp else 2.dp, if (target) Color.Red else Blue.copy(alpha = 0.7f))
            BoxStyle.THIN -> RoundedCornerShape(6.dp).let { sh ->
                Modifier.fillMaxSize().padding(2.dp).background(tint(0.12f, 0.10f), sh)
                    .border(if (target) 2.5.dp else if (current) 1.5.dp else 1.dp, if (target) SOrange else if (current) SBlue else SBlue.copy(alpha = 0.38f), sh)
            }
            BoxStyle.CORNER -> Modifier.fillMaxSize().padding(2.dp).background(tint(0.10f, 0.10f)).drawBehind {
                val l = minOf(10.dp.toPx(), size.width / 2, size.height / 2)
                val c = if (target) SOrange else if (current) SBlue else SGray.copy(alpha = 0.45f)
                val sw = (if (target || current) 2.5.dp else 1.5.dp).toPx()
                listOf(Triple(0f, 0f, 1f to 1f), Triple(size.width, 0f, -1f to 1f), Triple(0f, size.height, 1f to -1f), Triple(size.width, size.height, -1f to -1f))
                    .forEach { (x, y, d) ->
                        drawLine(c, Offset(x + d.first * l, y), Offset(x, y), sw, StrokeCap.Round)
                        drawLine(c, Offset(x, y), Offset(x, y + d.second * l), sw, StrokeCap.Round)
                    }
            }
            BoxStyle.STRIP -> Modifier.fillMaxSize().background(if (cue) SGreen.copy(alpha = 0.25f) else Color.Transparent).drawBehind {
                val bh = (if (target || current) 7.dp else 5.dp).toPx(); val inset = 4.dp.toPx()
                drawRoundRect(if (target) SOrange else if (current) SBlue else SGray.copy(alpha = 0.25f),
                    Offset(inset, size.height - bh), Size(size.width - inset * 2, bh), CornerRadius(bh / 2))
            }
            BoxStyle.TILE -> RoundedCornerShape(4.dp).let { sh ->
                val base = if (bar % 2 == 1) SBlue.copy(alpha = 0.08f) else SGray.copy(alpha = 0.06f)
                Modifier.fillMaxSize().padding(2.dp).background(if (cue || target || current) tint(0.16f, 0.18f) else base, sh)
                    .border(2.dp, if (target) SOrange else Color.Transparent, sh)
            }
        }
        Box(deco)
        // 페르마타 표시는 오른쪽 아래(위쪽은 코드 글자와 겹침)
        if (fermata) FermataMark(Modifier.align(Alignment.BottomEnd).padding(end = 6.dp, bottom = if (style == BoxStyle.STRIP) 10.dp else 4.dp))
        if (style == BoxStyle.CLASSIC) {
            Row(Modifier.padding(3.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("$bar", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.background(Blue.copy(alpha = 0.75f), RoundedCornerShape(3.dp)).padding(horizontal = 4.dp))
                if (cueName != null) Text("▶ $cueName", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.background(Green, RoundedCornerShape(3.dp)).padding(horizontal = 4.dp))
            }
        } else {
            Row(Modifier.align(if (style == BoxStyle.STRIP) Alignment.BottomStart else Alignment.TopStart)
                .padding(horizontal = 6.dp, vertical = if (style == BoxStyle.STRIP) 9.dp else 4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("$bar", fontSize = 11.sp, fontWeight = FontWeight.Medium, color = if (current) CurrentText else SGray)
                if (cueName != null) Text("▶ $cueName", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.background(CueGreen, RoundedCornerShape(50)).padding(horizontal = 6.dp, vertical = 1.dp))
            }
        }
    }
}

/** 페르마타 𝄐. 기기 글꼴에 없을 수 있어 그려서 표시 */
@Composable
private fun FermataMark(modifier: Modifier = Modifier) = Canvas(modifier.size(22.dp, 13.dp)) {
    val color = Color(0xFF7D3BBF)
    val sw = 2.5.dp.toPx()
    drawArc(color, 180f, 180f, false, Offset(sw / 2, sw / 2), Size(size.width - sw, (size.height - sw) * 2), style = Stroke(sw, cap = StrokeCap.Round))
    drawCircle(color, 2.3.dp.toPx(), Offset(size.width / 2, size.height - 2.5.dp.toPx()))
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
        Text(chords, fontWeight = FontWeight.Medium, maxLines = 1, modifier = Modifier.weight(1f))
        if (song.fermatas?.any { it.bar == bar } == true) FermataMark()
    }
}
