package app.kampala.accomp.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.kampala.accomp.audio.DirLibrary
import app.kampala.accomp.audio.Player
import app.kampala.accomp.audio.SoundLibrary
import app.kampala.accomp.audio.TreeLibrary
import app.kampala.accomp.core.Chord
import app.kampala.accomp.core.Dynamics
import app.kampala.accomp.core.NoteEvent
import app.kampala.accomp.core.Song
import app.kampala.accomp.core.SoundChoice
import app.kampala.accomp.core.Sounds
import kotlin.math.roundToInt

/** 맥 ContentView와 같은 화면: 머리줄 · 재생 줄 · 구간 버튼 · 악보(또는 마디 표) · 설정 */
@Composable
fun MainScreen(player: Player, prefs: Prefs, initial: SongSource? = null) {
    val context = LocalContext.current
    var song by remember { mutableStateOf<Song?>(null) }
    var source by remember { mutableStateOf<SongSource?>(null) }
    var score by remember { mutableStateOf<ImageBitmap?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf("") }
    var missingMessage by remember { mutableStateOf<String?>(null) }
    var picking by remember { mutableStateOf(false) }
    var folder by remember { mutableStateOf(prefs.songFolder?.let { SongFolder(context, Uri.parse(it)) }) }
    var scoreOpacity by remember { mutableDoubleStateOf(prefs.scoreOpacity) }
    var melodyVolume by remember { mutableDoubleStateOf(prefs.melodyVolume) }
    val names = remember { mutableStateOf(soundNames(prefs)) }
    // 설정 펼침: 작은 화면은 처음에 접힘, 큰 화면(탭·폴드 펼침)은 처음에 펼침. 화면 크기가 바뀌어도(폴드 접기·펴기) 각자 기억
    var showSettingsSmall by rememberSaveable { mutableStateOf(false) }
    var showSettingsLarge by rememberSaveable { mutableStateOf(true) }

    fun open(src: SongSource) {
        runCatching { Song.parse(src.readText()) }
            .onSuccess { s ->
                song = s; source = src; error = null
                score = s.source?.let { runCatching { src.image(it) }.getOrNull() }?.asImageBitmap()
                player.load(s)
            }
            .onFailure { error = "곡 파일을 읽지 못했습니다: ${it.message}" }
    }

    /** 템포·조옮김·멜로디 켜기·인트로를 곡 파일에 다시 씀(맥 save) */
    fun save() {
        val src = source ?: return
        runCatching { src.write(Song.withSettings(src.readText(), player.tempo, player.transpose, player.melodyOn, player.introOn)) }
            .onFailure { error = "곡 파일에 저장하지 못했습니다: ${it.message}" }
    }

    fun warnMissing(choices: List<SoundChoice>) {
        val missing = choices.filter { !player.available(it) }.map { it.name }
        if (missing.isEmpty() || missingMessage != null) return
        missingMessage = "${missing.joinToString(", ")}의 악기음원이 없습니다. 기본 음원을 사용합니다.\n\n악기 라이브러리: ${player.library.label}"
    }

    fun setSound(part: NoteEvent.Part, name: String) {
        val c = choice(part, name)
        prefs.setSound(key(part), c.name)
        names.value = names.value + (part to c.name)
        player.setSound(part, c)
    }

    fun apply(s: AppSettings) {
        mapOf(NoteEvent.Part.MELODY to s.lead, NoteEvent.Part.PIANO to s.piano, NoteEvent.Part.BASS to s.bass,
            NoteEvent.Part.PAD to s.pad, NoteEvent.Part.DRUMS to s.drums).forEach { (p, n) -> setSound(p, n) }
        warnMissing(NoteEvent.Part.entries.map { choice(it, names.value.getValue(it)) })
        player.dynamics = Dynamics.entries[s.dynamics]
        player.melodyOn = s.melodyOn
        melodyVolume = s.melodyVolume; prefs.melodyVolume = s.melodyVolume; player.melodyVolume = s.melodyVolume.toFloat()
        player.countIn = s.countIn
        player.switchAtPhraseEnd = s.atPhraseEnd
        scoreOpacity = s.scoreOpacity; prefs.scoreOpacity = s.scoreOpacity
        player.applyLive()
    }

    fun current() = AppSettings(
        names.value.getValue(NoteEvent.Part.MELODY), names.value.getValue(NoteEvent.Part.PIANO), names.value.getValue(NoteEvent.Part.BASS),
        names.value.getValue(NoteEvent.Part.PAD), names.value.getValue(NoteEvent.Part.DRUMS),
        player.dynamics.ordinal, player.melodyOn, melodyVolume, player.countIn, player.switchAtPhraseEnd, scoreOpacity)

    fun step(d: Int) { player.dynamics = Dynamics.entries[(player.dynamics.ordinal + d).coerceIn(0, 2)]; player.applyLive() }

    // 악기 라이브러리 폴더 고르기(맥 chooseFolder·setFolder): 그 자리의 sf2를 복사하지 않고 씀
    fun setLibrary(lib: SoundLibrary, tree: String?) {
        prefs.soundFolder = tree
        player.useLibrary(lib)
        warnMissing(NoteEvent.Part.entries.map { choice(it, names.value.getValue(it)) })
    }
    val pickSoundFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        val lib = TreeLibrary(context, uri)
        if (lib.sf2Count == 0) { error = "고른 폴더에 sf2 음원 파일이 없습니다."; return@rememberLauncherForActivityResult }
        setLibrary(lib, uri.toString())
        notice = "악기 라이브러리: sf2 ${lib.sf2Count}개"
    }

    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        prefs.songFolder = uri.toString()
        folder = SongFolder(context, uri)
        picking = true
    }

    LaunchedEffect(Unit) {
        // 반주법·가이드 멜로디·카운트인은 켤 때마다 초기값(풀, 켜짐, 켜짐)으로 시작. 악기 음원 등은 마지막 값 기억(맥과 같음)
        player.dynamics = Dynamics.entries[AppSettings.factory.dynamics]
        player.melodyOn = AppSettings.factory.melodyOn
        player.countIn = AppSettings.factory.countIn
        player.melodyVolume = melodyVolume.toFloat()
        player.applyLive()
        warnMissing(NoteEvent.Part.entries.map { choice(it, names.value.getValue(it)) })
        initial?.let { open(it) }
    }

    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }

    // 단축키(키보드를 연결했을 때, 맥과 같음): 스페이스 재생·정지, 1~9 구간, L 구간 반복, E 엔딩, ↑↓ 세기, Esc 예약 취소, M 멜로디
    val keys = Modifier.onPreviewKeyEvent { e ->
        if (e.type != KeyEventType.KeyDown || song == null) return@onPreviewKeyEvent false
        when (e.key) {
            Key.Spacebar -> { if (player.isPlaying) player.stop() else player.play(); true }
            Key.E -> { player.endSong(); true }
            Key.L -> { player.loop = !player.loop; player.applyLive(); true }
            Key.Escape -> { player.cancelJump(); true }
            Key.DirectionUp -> { step(1); true }
            Key.DirectionDown -> { step(-1); true }
            Key.M -> { if (song?.melody != null) { player.melodyOn = !player.melodyOn; player.applyLive() }; true }
            else -> {
                val n = (e.key.keyCode - Key.One.keyCode).toInt()
                if (n in 0..8 && n < (song?.sections?.size ?: 0)) { player.tapSection(n); true } else false
            }
        }
    }

    // 상태 표시줄·제스처 막대와 겹치지 않게(안드로이드 15부터 화면 끝까지 그림)
    BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(12.dp).then(keys).focusRequester(focus).focusable()) {
    // 휴대폰처럼 작은 화면: 설정은 접어 두고, 펼치면 악보 자리에 보여 줌(그 안에서 스크롤). 탭은 지금처럼 악보 아래에 늘 보임
    val compact = maxWidth < 600.dp || maxHeight < 600.dp
    val showSettings = if (compact) showSettingsSmall else showSettingsLarge
    val settingsMax = maxHeight * 0.5f
    val settingsInPlace = compact && showSettings
    val toggleSettings = { if (compact) showSettingsSmall = !showSettingsSmall else showSettingsLarge = !showSettingsLarge }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Header(song, player, onOpen = { if (folder == null) pickFolder.launch(START_FOLDER) else picking = true })
        Transport(player, enabled = song != null, compact = compact, onToggleSettings = toggleSettings, settingsShown = showSettings)
        if (!settingsInPlace) song?.let { s ->
            SectionButtons(s, player)
            val boxes = s.barBoxes?.takeIf { it.size == s.bars.size } ?: emptyList()
            val sc = score
            if (sc != null) {
                // 마디 위치가 없으면 악보만 보여 주고, 이동은 구간 버튼으로
                // 같은 마디에 시작 지점이 여럿이면 앞의 것(맥과 같음)
                val cues = s.cues.orEmpty().reversed().associate { it.bar to (it.name ?: "") }
                ScoreView(sc, boxes, player, scoreOpacity.toFloat(), cues, Modifier.weight(1f).fillMaxWidth())
            } else BarGrid(s, player, Modifier.weight(1f).fillMaxWidth())
        } ?: Spacer(Modifier.weight(1f))
        if (showSettings) {
        HorizontalDivider()
        Settings(
            if (settingsInPlace) Modifier.weight(1f).verticalScroll(rememberScrollState()) else Modifier.heightIn(max = settingsMax).verticalScroll(rememberScrollState()), compact,
            player, song, enabled = song != null, notice = notice, names = names.value,
            melodyVolume = melodyVolume, scoreOpacity = scoreOpacity, hasScore = score != null, hasSaved = prefs.saved != null,
            onStep = ::step,
            onReset = { apply(AppSettings.factory); notice = "초기값으로 되돌림" },
            onSave = { prefs.saved = current().toJson(); notice = "저장함" },
            onLoad = { prefs.saved?.let(AppSettings::fromJson)?.let { apply(it); notice = "불러옴" } },
            onMelodyVolume = { melodyVolume = it; prefs.melodyVolume = it; player.melodyVolume = it.toFloat(); player.applyLive() },
            onScoreOpacity = { scoreOpacity = it; prefs.scoreOpacity = it },
            onSave2 = ::save,
            onSound = { p, n -> setSound(p, n); warnMissing(listOf(choice(p, n))) },
            onChooseSoundFolder = { pickSoundFolder.launch(SOUND_START_FOLDER) },
            onDefaultSoundFolder = { setLibrary(DirLibrary(defaultSoundDir(context)), null); notice = "기본 폴더" },
            isDefaultSoundFolder = prefs.soundFolder == null,
        )
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    }
    }

    missingMessage?.let { m ->
        AlertDialog(onDismissRequest = { missingMessage = null }, title = { Text("악기 음원") }, text = { Text(m) },
            confirmButton = { TextButton(onClick = { missingMessage = null }) { Text("확인") } })
    }
    if (picking) {
        val list = remember(folder) { runCatching { folder?.songs() }.getOrNull() }
        AlertDialog(
            onDismissRequest = { picking = false },
            title = { Text("곡 열기") },
            text = {
                if (list == null) Text("곡 폴더를 읽을 수 없습니다. 폴더를 다시 골라 주세요.")
                else if (list.isEmpty()) Text("이 폴더에 곡 파일(.json)이 없습니다.")
                else LazyColumn(Modifier.heightIn(max = 420.dp)) {
                    items(list) { e ->
                        Text(e.name.removeSuffix(".json"), Modifier.fillMaxWidth().clickable { picking = false; open(folder!!.song(e)) }.padding(vertical = 10.dp))
                    }
                }
            },
            confirmButton = { TextButton(onClick = { picking = false; pickFolder.launch(START_FOLDER) }) { Text("곡 폴더 바꾸기…") } },
            dismissButton = { TextButton(onClick = { picking = false }) { Text("닫기") } },
        )
    }
}

/** 한 줄: 곡 제목·조 | 지금 위치 | 예약된 이동 | 곡 열기 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Header(song: Song?, player: Player, onOpen: () -> Unit) {
    // 폭이 모자라면(휴대폰 세로) 다음 줄로
    FlowRow(itemVerticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(song?.title ?: "곡을 열어 주세요", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        song?.let { Text("${keyName(it.key, player.transpose)}조", color = Color.Gray) }
        Text(positionText(song, player), fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
        Text(pendingText(song, player) ?: "", color = Color.Red, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        OutlinedButton(onClick = onOpen) { Text("곡 열기…") }
    }
}

/** 설정 펼치기·접기 버튼은 모든 화면에. 작은 화면(휴대폰)은 키보드가 없어 단축키 표시를 빼 한 줄에 들어가게 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun Transport(player: Player, enabled: Boolean, compact: Boolean, onToggleSettings: () -> Unit, settingsShown: Boolean) {
    FlowRow(itemVerticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Button(onClick = { if (player.isPlaying) player.stop() else player.play() }, enabled = enabled) {
            Text(if (player.isPlaying) "■ 정지" else "▶ 재생", fontSize = 18.sp)
        }
        val c = compact
        OutlinedButton(onClick = { player.endSong() }, enabled = enabled && player.isPlaying) { Text(if (c) "엔딩" else "엔딩 (E)") }
        FilterChip(selected = player.loop, enabled = enabled, onClick = { player.loop = !player.loop; player.applyLive() }, label = { Text(if (c) "구간 반복" else "구간 반복 (L)") })
        OutlinedButton(onClick = { player.cancelJump() }, enabled = enabled && player.pending != null) { Text(if (c) "예약 취소" else "예약 취소 (Esc)") }
        FilterChip(selected = settingsShown, onClick = onToggleSettings, label = { Text(if (settingsShown) "설정 ▲" else "설정 ▼") })
        Spacer(Modifier.weight(1f))
        SingleChoiceSegmentedButtonRow(Modifier.width(260.dp)) {
            listOf(false to "마디 끝", true to "프레이즈 끝").forEachIndexed { i, (v, label) ->
                SegmentedButton(selected = player.switchAtPhraseEnd == v, enabled = enabled, onClick = { player.switchAtPhraseEnd = v },
                    shape = SegmentedButtonDefaults.itemShape(i, 2)) { Text(label) }
            }
        }
    }
}

/** 구간 버튼. 숫자 키 1~9 = 구간 첫 마디로 이동 */
@Composable
private fun SectionButtons(song: Song, player: Player) {
    // 구간이 많거나 폭이 좁으면 옆으로 넘김
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        song.sections.forEachIndexed { i, s -> OutlinedButton(onClick = { player.tapSection(i) }) { Text("${i + 1} ${s.name}") } }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun Settings(
    modifier: Modifier, compact: Boolean,
    player: Player, song: Song?, enabled: Boolean, notice: String, names: Map<NoteEvent.Part, String>,
    melodyVolume: Double, scoreOpacity: Double, hasScore: Boolean, hasSaved: Boolean,
    onStep: (Int) -> Unit, onReset: () -> Unit, onSave: () -> Unit, onLoad: () -> Unit,
    onMelodyVolume: (Double) -> Unit, onScoreOpacity: (Double) -> Unit, onSave2: () -> Unit,
    onSound: (NoteEvent.Part, String) -> Unit,
    onChooseSoundFolder: () -> Unit, onDefaultSoundFolder: () -> Unit, isDefaultSoundFolder: Boolean,
) {
    val hasMelody = song?.melody != null
    // 세로 화면(안드로이드 16은 큰 화면에서 방향 고정 불가)에서도 보이게 줄마다 폭이 모자라면 다음 줄로
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FlowRow(itemVerticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("반주법")
            // 맥과 같은 전체 이름, 한 줄에 들어가게 글자를 조금 작게. 작은 화면은 폭이 되는 만큼 넓혀 두 줄까지
            SingleChoiceSegmentedButtonRow(if (compact) Modifier.widthIn(max = 600.dp).fillMaxWidth() else Modifier.width(420.dp)) {
                Dynamics.entries.forEachIndexed { i, d ->
                    SegmentedButton(selected = player.dynamics == d, enabled = enabled, onClick = { player.dynamics = d; player.applyLive() },
                        shape = SegmentedButtonDefaults.itemShape(i, 3), icon = {}) { Text(d.label, maxLines = if (compact) 2 else 1, fontSize = 12.5.sp) }
                }
            }
            Small("▼", enabled) { onStep(-1) }
            Small("▲", enabled) { onStep(1) }
            Text(notice, color = Color.Gray, fontSize = 13.sp)
            Small("설정 초기화", enabled && !player.isPlaying, onReset)
            Small("현재 설정 저장", enabled, onSave)
            Small("저장한 설정 불러오기", enabled && !player.isPlaying && hasSaved, onLoad)
        }
        FlowRow(itemVerticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = player.melodyOn, enabled = enabled && hasMelody, onClick = { player.melodyOn = !player.melodyOn; player.applyLive() },
                label = { Text("♪ 가이드 멜로디 (M)") })
            FilterChip(selected = player.melodyOnly, enabled = enabled && hasMelody, onClick = { player.melodyOnly = !player.melodyOnly; player.applyLive() },
                label = { Text("멜로디만 듣기") })
            Text("멜로디 크기")
            Slider(value = melodyVolume.toFloat(), onValueChange = { onMelodyVolume(it.toDouble()) }, enabled = enabled && hasMelody, modifier = Modifier.width(120.dp))
            Text("${(melodyVolume * 100).roundToInt()}%", Modifier.width(48.dp))
        }
        FlowRow(itemVerticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("템포")
            Slider(value = player.tempo.toFloat(), onValueChange = { player.tempo = it.roundToInt().toDouble(); player.applyLive() },
                onValueChangeFinished = onSave2, valueRange = 40f..160f, enabled = enabled, modifier = Modifier.width(160.dp))
            Text("${player.tempo.roundToInt()}", Modifier.width(40.dp))
            Text("조옮김", Modifier.padding(start = 8.dp))
            // 재생 중 바꾸면 이미 예약된 마디와 섞임
            Small("−", enabled && !player.isPlaying) { player.transpose -= 1; onSave2() }
            Text(if (player.transpose == 0) "0" else "%+d".format(player.transpose), Modifier.width(28.dp))
            Small("+", enabled && !player.isPlaying) { player.transpose += 1; onSave2() }
            Spacer(Modifier.width(12.dp))
            Text("악보 배경")
            Slider(value = scoreOpacity.toFloat(), onValueChange = { onScoreOpacity(it.toDouble()) }, enabled = enabled && hasScore, modifier = Modifier.width(100.dp))
            Text("${(scoreOpacity * 100).roundToInt()}%", Modifier.width(48.dp))
            FilterChip(selected = player.countIn, enabled = enabled, onClick = { player.countIn = !player.countIn }, label = { Text("카운트인") })
            FilterChip(selected = player.introOn, enabled = enabled, onClick = { player.introOn = !player.introOn; onSave2() }, label = { Text("인트로") })
        }
        // 찬양팀 악기 순서. "없음"이면 그 악기를 빼고 연주(건반은 반주의 중심이라 없음 없음). 재생 중 음원 교체는 소리가 끊길 수 있어 막음
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(NoteEvent.Part.MELODY to "가이드 멜로디", NoteEvent.Part.PIANO to "건반 (코드 반주)", NoteEvent.Part.BASS to "베이스",
                NoteEvent.Part.PAD to "패드 (신디)", NoteEvent.Part.DRUMS to "드럼 (소프트에선 쉼)").forEach { (part, title) ->
                SoundPicker(title, Sounds.menus.getValue(part), names.getValue(part), player, enabled && !player.isPlaying) { onSound(part, it) }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("악기 라이브러리", color = Color.Gray)
            Text(player.library.label, maxLines = 1, overflow = TextOverflow.MiddleEllipsis, fontSize = 13.sp, modifier = Modifier.weight(1f, fill = false))
            // 재생 중 음원 교체는 소리가 끊길 수 있음
            Small("폴더 선택…", enabled && !player.isPlaying, onChooseSoundFolder)
            Small("기본 폴더", enabled && !player.isPlaying && !isDefaultSoundFolder, onDefaultSoundFolder)
        }
    }
}

@Composable
private fun SoundPicker(title: String, list: List<SoundChoice>, selected: String, player: Player, enabled: Boolean, onPick: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Column(Modifier.width(180.dp)) {
        Text(title, fontSize = 12.sp, color = Color.Gray)
        OutlinedButton(onClick = { open = true }, enabled = enabled, modifier = Modifier.fillMaxWidth().heightIn(min = 36.dp),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp)) {
            Text(label(list.firstOrNull { it.name == selected } ?: list[0], player), maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 14.sp)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            list.forEach { c -> DropdownMenuItem(text = { Text(label(c, player)) }, onClick = { open = false; onPick(c.name) }) }
        }
    }
}

/** 설정 줄용 작은 버튼(한 줄에 들어가게 안쪽 여백·글자를 줄임) */
@Composable
private fun Small(text: String, enabled: Boolean, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, enabled = enabled, modifier = Modifier.heightIn(min = 36.dp),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp)) { Text(text, fontSize = 14.sp, maxLines = 1) }
}

private fun label(c: SoundChoice, player: Player) = if (player.available(c)) c.name else "${c.name} (음원 없음)"

private fun positionText(song: Song?, player: Player): String {
    song ?: return "—"
    if (player.isCountingIn) return "카운트…"
    if (player.isEnding) return "엔딩"
    val bar = player.currentBar ?: return if (player.isPlaying) "…" else "정지"
    return "${song.sectionName(bar)} · ${bar}마디"
}

private fun pendingText(song: Song?, player: Player): String? {
    song ?: return null
    if (player.endingRequested) return "이 마디를 마치고 엔딩"
    val p = player.pending ?: return null
    val whenText = if (p.atPhraseEnd) "프레이즈 끝에서" else "다음 마디에서"
    return "$whenText → ${song.sectionName(p.bar)} ${p.bar}마디 · 이후 ${p.after}"
}

private fun keyName(key: String, shift: Int): String {
    val c = Chord.parse(key) ?: return key
    val names = listOf("C", "C#", "D", "Eb", "E", "F", "F#", "G", "Ab", "A", "Bb", "B")
    return names[(c.root + shift + 120) % 12] + if (key.endsWith("m")) "m" else ""
}

private fun key(p: NoteEvent.Part) = p.name.lowercase()

private fun choice(part: NoteEvent.Part, name: String): SoundChoice = Sounds.menus.getValue(part).let { l -> l.firstOrNull { it.name == name } ?: l[0] }

/**
 * 곡 폴더 고르기 창을 처음 여는 곳: 내장 저장공간/Download/kampala-songs.
 * 안드로이드는 Download 폴더 자체는 고르지 못하게 막아(개인정보 보호) 그 아래 폴더를 쓴다
 */
private val START_FOLDER: Uri = android.provider.DocumentsContract.buildDocumentUri(
    "com.android.externalstorage.documents", "primary:Download/kampala-songs")

/** 악기 라이브러리 폴더 고르기 창을 처음 여는 곳 */
private val SOUND_START_FOLDER: Uri = android.provider.DocumentsContract.buildDocumentUri(
    "com.android.externalstorage.documents", "primary:Download/kampala-SoundBanks")

/** 앱 내부 기본 악기 라이브러리 폴더(맥 ~/Library/Application Support/AccompMac/SoundBanks에 해당) */
fun defaultSoundDir(context: android.content.Context) = java.io.File(context.filesDir, "SoundBanks").apply { mkdirs() }

/** 저장된 악기 라이브러리(고른 폴더, 없거나 권한이 없어졌으면 기본 폴더) */
fun soundLibrary(context: android.content.Context, prefs: Prefs): SoundLibrary =
    prefs.soundFolder?.let { u -> runCatching { TreeLibrary(context, Uri.parse(u)) }.getOrNull() } ?: DirLibrary(defaultSoundDir(context))

/** 저장된 악기 이름(없으면 초기값) */
fun soundNames(prefs: Prefs): Map<NoteEvent.Part, String> {
    val f = AppSettings.factory
    return mapOf(NoteEvent.Part.MELODY to f.lead, NoteEvent.Part.PIANO to f.piano, NoteEvent.Part.BASS to f.bass,
        NoteEvent.Part.PAD to f.pad, NoteEvent.Part.DRUMS to f.drums).mapValues { (p, d) -> prefs.sound(key(p), d) }
}

/** 저장된 악기 이름으로 재생기에 줄 음원 */
fun soundChoices(prefs: Prefs): Map<NoteEvent.Part, SoundChoice> = soundNames(prefs).mapValues { (p, n) -> choice(p, n) }
