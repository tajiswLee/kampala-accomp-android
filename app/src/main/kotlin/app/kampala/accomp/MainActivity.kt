package app.kampala.accomp

import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.kampala.accomp.audio.Player
import app.kampala.accomp.core.Dynamics
import app.kampala.accomp.core.NoteEvent
import app.kampala.accomp.core.Song
import java.io.File

/**
 * A2 청취 확인 화면(임시): 곡 열기, 재생·정지, 반주법, 가이드 멜로디, 구간 이동, 엔딩, 악기별 크기.
 * 악보 위 마디 화면(맥과 같은 UI)은 A3에서 이 화면을 바꾼다.
 */
class MainActivity : ComponentActivity() {
    private lateinit var player: Player

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val builtIn = File(filesDir, "GeneralUser-GS.sf2")
        if (!builtIn.exists() || builtIn.length() == 0L) {
            assets.open("GeneralUser-GS.sf2").use { i -> builtIn.outputStream().use { i.copyTo(it) } }
        }
        // 악기 라이브러리 폴더 기본값: 앱 내부 폴더(맥 ~/Library/Application Support/AccompMac/SoundBanks에 해당).
        // shortcut: 지금은 adb(run-as)로 넣음. 탭에서 폴더를 골라 가져오기는 A4·A5 (안드로이드 17 에뮬레이터에서 외부 앱 폴더는 adb로 넣은 파일을 못 읽음)
        val banks = (intent.getStringExtra("banks")?.let(::File) ?: File(filesDir, "SoundBanks")).apply { mkdirs() } // banks: 시험용
        player = Player(builtIn, banks)
        // 시험용: adb shell am start -n app.kampala.accomp/.MainActivity --es song <곡.json 경로> [--ez play true] [--ei dynamics 0~2]
        intent.getStringExtra("song")?.let { path ->
            runCatching { Song.parse(File(path).readText()) }.onSuccess { s ->
                player.load(s)
                player.dynamics = Dynamics.entries[intent.getIntExtra("dynamics", 2)]
                player.countIn = intent.getBooleanExtra("countIn", true)
                if (intent.getBooleanExtra("play", false)) player.play()
            }.onFailure { android.util.Log.e("Accomp", "시험용 곡 열기 실패 $path", it) }
        }
        setContent { MaterialTheme { Surface(Modifier.fillMaxSize()) { ListenScreen(player) } } }
    }

    override fun onDestroy() {
        player.close()
        super.onDestroy()
    }

    @Composable
    private fun ListenScreen(p: Player) {
        var title by remember { mutableStateOf("곡을 여세요") }
        var error by remember { mutableStateOf<String?>(null) }
        val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
            if (uri == null) return@rememberLauncherForActivityResult
            runCatching { Song.parse(contentResolver.openInputStream(uri)!!.bufferedReader().readText()) }
                .onSuccess { p.load(it); title = it.title; error = null }
                .onFailure { error = "곡 파일을 읽을 수 없습니다: ${it.message}" }
        }
        Column(Modifier.padding(24.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("kampala-반주앱 · A2 소리 확인", style = MaterialTheme.typography.titleLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(onClick = { open.launch(arrayOf("*/*")) }) { Text("곡 열기…") }
                Text(title, style = MaterialTheme.typography.titleMedium)
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            p.notice?.let { Text(it, color = MaterialTheme.colorScheme.error) }

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(onClick = { if (p.isPlaying) p.stop() else p.play() }, enabled = p.song != null) {
                    Text(if (p.isPlaying) "정지" else "재생")
                }
                OutlinedButton(onClick = { p.endSong() }, enabled = p.isPlaying) { Text("엔딩") }
                OutlinedButton(onClick = { p.cancelJump() }, enabled = p.pending != null) { Text("예약 취소") }
            }
            val status = when {
                p.isCountingIn -> "카운트인"
                p.isEnding -> "엔딩"
                p.currentBar != null -> "${p.currentBar}마디 · ${p.song?.sectionName(p.currentBar!!)}"
                else -> "정지"
            }
            val jump = p.pending?.let { j -> p.song?.let { s -> " → 예약: ${s.sectionName(s.playOrder[j.index])}" } } ?: ""
            Text(status + jump, style = MaterialTheme.typography.headlineSmall)
            p.song?.let { s ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    s.sections.forEachIndexed { i, sec -> OutlinedButton(onClick = { p.tapSection(i) }) { Text(sec.name) } }
                }
            }
            Text("반주법")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Dynamics.entries.forEach { d ->
                    FilterChip(selected = p.dynamics == d, onClick = { p.dynamics = d; p.applyLive() }, label = { Text(d.label) })
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Switch(checked = p.melodyOn, onCheckedChange = { p.melodyOn = it; p.applyLive() }); Text("가이드 멜로디")
                Switch(checked = p.countIn, onCheckedChange = { p.countIn = it }); Text("카운트인")
                Switch(checked = p.switchAtPhraseEnd, onCheckedChange = { p.switchAtPhraseEnd = it }); Text("프레이즈 끝에서 이동")
                Switch(checked = p.loop, onCheckedChange = { p.loop = it; p.applyLive() }); Text("구간 반복")
            }
            val parts = listOf(NoteEvent.Part.MELODY, NoteEvent.Part.PIANO, NoteEvent.Part.BASS, NoteEvent.Part.PAD, NoteEvent.Part.DRUMS)
            Text("악기: " + parts.joinToString(" · ") { val c = p.sounds.getValue(it); c.name + if (p.available(c)) "" else "(파일 없음→기본)" })
            val pk = p.peaks
            Text("크기(0.5초 최대): 피아노 %.2f 베이스 %.2f 패드 %.2f 멜로디 %.2f 드럼 %.2f · 전체 %.2f".format(pk[0], pk[1], pk[2], pk[3], pk[4], pk[5]))
            Text("악기 라이브러리 폴더: ${p.soundBankFolder.path}", style = MaterialTheme.typography.bodySmall)
        }
    }
}
