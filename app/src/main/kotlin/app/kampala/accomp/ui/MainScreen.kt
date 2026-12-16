package app.kampala.accomp.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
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
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.nativeKeyCode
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

private const val TEMPO_MIN = 40.0
private const val TEMPO_MAX = 160.0
private val Orange = Color(0xFFE08600)

/**
 * 맥 ContentView(A안, 12/12)와 같은 화면: 툴바 | 곡 목록 · (구간 버튼 · 악보 · 상태 줄) · 인스펙터.
 * 양쪽 패널은 툴바 버튼으로 접음. 작은 화면(휴대폰)은 곡 목록을 창으로, 인스펙터는 「설정 ▼」로 악보 자리에 보임.
 * 곡 폴더·악기 라이브러리·설정 한 벌은 ⚙ 설정 창(맥 ⌘,)
 */
@Composable
fun MainScreen(player: Player, prefs: Prefs, initial: SongSource? = null, resumed: Int = 0) {
    val context = LocalContext.current
    var song by remember { mutableStateOf<Song?>(null) }
    var source by remember { mutableStateOf<SongSource?>(null) }
    var score by remember { mutableStateOf<ImageBitmap?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf("") }
    var missingMessage by remember { mutableStateOf<String?>(null) }
    var picking by remember { mutableStateOf(false) }
    var showPrefs by remember { mutableStateOf(false) }
    var showHelp by remember { mutableStateOf(false) }
    var folder by remember { mutableStateOf(prefs.songFolder?.let { SongFolder(context, Uri.parse(it)) }) }
    var songList by remember { mutableStateOf<List<SongFolder.Entry>?>(null) }
    var scoreOpacity by remember { mutableDoubleStateOf(prefs.scoreOpacity) }
    var melodyVolume by remember { mutableDoubleStateOf(prefs.melodyVolume) }
    var boxStyle by remember { mutableStateOf(prefs.boxStyle) }
    /** 곡 파일에 저장된 템포. 템포를 바꿔도 「템포 저장」을 눌러야 곡 파일에 씀(맥 12/12) */
    var savedTempo by remember { mutableDoubleStateOf(0.0) }
    val names = remember { mutableStateOf(soundNames(prefs)) }
    // 패널 펼침(맥 사이드바·인스펙터). 작은 화면의 인스펙터는 처음에 접힘. 화면 크기가 바뀌어도(폴드) 각자 기억
    // 넓은 화면(탭 가로)은 둘 다 펼침, 좁은 탭(세로, 1000dp 미만)은 둘 다 접고 한 번에 하나만 펼침(악보가 좁아지지 않게).
    // 넓은·좁은 화면의 펼침은 따로 기억해 돌릴 때마다 그 방향의 상태로 돌아감
    var showListWide by rememberSaveable { mutableStateOf(true) }
    var showInspectorWide by rememberSaveable { mutableStateOf(true) }
    var showListNarrow by rememberSaveable { mutableStateOf(false) }
    var showInspectorNarrow by rememberSaveable { mutableStateOf(false) }
    var showInspectorSmall by rememberSaveable { mutableStateOf(false) }

    fun reloadList() { songList = runCatching { folder?.songs() }.getOrNull() }
    // 앱으로 돌아올 때 곡 목록을 다시 읽음(다른 곳에서 곡이 바뀌었을 수 있음, 맥과 같음)
    LaunchedEffect(folder, resumed) { reloadList() }

    fun open(src: SongSource) {
        if (src.name == source?.name && song != null) return
        if (player.isPlaying) player.stop()
        runCatching { Song.parse(src.readText()) }
            .onSuccess { s ->
                song = s; source = src; error = null; notice = ""; savedTempo = s.tempo
                score = s.source?.let { runCatching { src.image(it) }.getOrNull() }?.asImageBitmap()
                if (s.source != null && score == null) error = "악보 그림(${s.source})을 찾지 못했습니다"
                player.load(s)
            }
            .onFailure { error = "곡 파일을 읽지 못했습니다: ${it.message}" }
    }

    /** 조옮김·멜로디 켜기·인트로를 곡 파일에 다시 씀. 템포는 파일에 저장된 값 그대로(「템포 저장」으로만 바뀜) */
    fun save() {
        val src = source ?: return
        runCatching { src.write(Song.withSettings(src.readText(), savedTempo, player.transpose, player.melodyOn, player.introOn)) }
            .onFailure { error = "곡 파일에 저장하지 못했습니다: ${it.message}" }
    }

    val tempoChanged = song != null && savedTempo.roundToInt() != player.tempo.roundToInt()
    fun saveTempo() {
        val src = source ?: return
        val t = player.tempo.roundToInt().toDouble()
        runCatching { src.write(Song.withSettings(src.readText(), t, player.transpose, player.melodyOn, player.introOn)) }
            .onSuccess { savedTempo = t; notice = "템포 ${t.toInt()} 저장함" }
            .onFailure { error = "템포를 저장하지 못했습니다: ${it.message}" }
    }
    fun nudgeTempo(d: Int) { player.tempo = (player.tempo.roundToInt() + d).toDouble().coerceIn(TEMPO_MIN, TEMPO_MAX); player.applyLive() }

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
        BoxStyle.of(s.boxStyle)?.let { boxStyle = it; prefs.boxStyle = it }
        player.applyLive()
    }

    fun current() = AppSettings(
        names.value.getValue(NoteEvent.Part.MELODY), names.value.getValue(NoteEvent.Part.PIANO), names.value.getValue(NoteEvent.Part.BASS),
        names.value.getValue(NoteEvent.Part.PAD), names.value.getValue(NoteEvent.Part.DRUMS),
        player.dynamics.ordinal, player.melodyOn, melodyVolume, player.countIn, player.switchAtPhraseEnd, scoreOpacity, boxStyle.name)

    fun step(d: Int) { player.dynamics = Dynamics.entries[(player.dynamics.ordinal + d).coerceIn(0, 2)]; player.applyLive() }

    // 악기 라이브러리 폴더 고르기(맥 chooseFolder·setFolder): 그 자리의 sf2를 복사하지 않고 씀
    fun setLibrary(lib: SoundLibrary, tree: String?) {
        prefs.soundFolder = tree
        moveDefaultPiano(prefs, lib)
        soundNames(prefs)[NoteEvent.Part.PIANO]?.let { n -> if (n != names.value[NoteEvent.Part.PIANO]) setSound(NoteEvent.Part.PIANO, n) }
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

    // 단축키(키보드를 연결했을 때, 맥 연주 메뉴와 같음): 스페이스 재생·정지, E 엔딩, L 구간 반복, Esc 예약 취소, M 멜로디,
    // ↑↓ 반주 세기, ] [ 템포 1 올리기·내리기, Ctrl(⌘)+S 템포 저장, 1~9 구간
    val keys = Modifier.onPreviewKeyEvent { e ->
        if (e.type != KeyEventType.KeyDown || song == null) return@onPreviewKeyEvent false
        if ((e.isCtrlPressed || e.isMetaPressed) && e.key == Key.S) { if (tempoChanged) saveTempo(); return@onPreviewKeyEvent true }
        when (e.key) {
            Key.Spacebar -> { if (player.isPlaying) player.stop() else player.play(); true }
            Key.E -> { player.endSong(); true }
            Key.L -> { player.loop = !player.loop; player.applyLive(); true }
            Key.Escape -> { player.cancelJump(); true }
            Key.DirectionUp -> { step(1); true }
            Key.DirectionDown -> { step(-1); true }
            Key.RightBracket -> { nudgeTempo(1); true }
            Key.LeftBracket -> { nudgeTempo(-1); true }
            Key.M -> { if (song?.melody != null) { player.melodyOn = !player.melodyOn; player.applyLive() }; true }
            else -> {
                // Key.keyCode는 실제 키 번호가 위 32비트에 있어 그대로 빼면 안 됨. 여기서 안 쓰는 키(음량 등)는 false로 시스템에 넘김
                val n = e.key.nativeKeyCode - Key.One.nativeKeyCode
                if (n in 0..8 && n < (song?.sections?.size ?: 0)) { player.tapSection(n); true } else false
            }
        }
    }

    // 상태 표시줄·제스처 막대와 겹치지 않게(안드로이드 15부터 화면 끝까지 그림)
    BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).then(keys).focusRequester(focus).focusable()) {
        val compact = maxWidth < 600.dp || maxHeight < 600.dp
        val narrow = !compact && maxWidth < 1000.dp
        val showList = !compact && (if (narrow) showListNarrow else showListWide)
        val showInspector = if (compact) showInspectorSmall else if (narrow) showInspectorNarrow else showInspectorWide
        val inspectorInPlace = compact && showInspector

        val inspector = @Composable { m: Modifier ->
            Inspector(m, player, song, notice, names.value, melodyVolume, scoreOpacity, score != null, boxStyle, savedTempo, tempoChanged,
                onStep = ::step,
                onMelodyVolume = { melodyVolume = it; prefs.melodyVolume = it; player.melodyVolume = it.toFloat(); player.applyLive() },
                onScoreOpacity = { scoreOpacity = it; prefs.scoreOpacity = it },
                onBoxStyle = { boxStyle = it; prefs.boxStyle = it },
                onSave = ::save, onSaveTempo = ::saveTempo, onHelp = { showHelp = true },
                onSound = { p, n -> setSound(p, n); warnMissing(listOf(choice(p, n))) })
        }

        Column(Modifier.fillMaxSize()) {
            Toolbar(song, player, compact, tempoChanged,
                listShown = showList, inspectorShown = showInspector,
                onToggleList = {
                    when {
                        compact -> picking = true
                        narrow -> { showListNarrow = !showListNarrow; if (showListNarrow) showInspectorNarrow = false }
                        else -> showListWide = !showListWide
                    }
                },
                onToggleInspector = {
                    when {
                        compact -> showInspectorSmall = !showInspectorSmall
                        narrow -> { showInspectorNarrow = !showInspectorNarrow; if (showInspectorNarrow) showListNarrow = false }
                        else -> showInspectorWide = !showInspectorWide
                    }
                },
                onStep = ::step, onTempo = ::nudgeTempo, onSaveTempo = ::saveTempo, onPrefs = { showPrefs = true })
            HorizontalDivider()
            Row(Modifier.weight(1f).fillMaxWidth()) {
                if (showList) {
                    SongList(Modifier.width(230.dp).fillMaxHeight(), folder, songList, source?.name,
                        onOpen = { e -> folder?.let { open(it.song(e)) } }, onChooseFolder = { pickFolder.launch(START_FOLDER) }, onReload = ::reloadList)
                    VerticalDivider()
                }
                Column(Modifier.weight(1f).fillMaxHeight()) {
                    val s = song
                    if (inspectorInPlace) inspector(Modifier.weight(1f).fillMaxWidth())
                    else if (s == null) {
                        Column(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("곡을 고르세요", style = MaterialTheme.typography.titleLarge)
                            Text(if (folder == null) "곡 폴더를 고르면 곡 목록이 나옵니다." else if (compact) "「곡 목록」에서 곡을 누르세요." else "왼쪽 목록에서 곡을 누르세요.",
                                color = Color.Gray, modifier = Modifier.padding(vertical = 8.dp))
                            if (folder == null) Button(onClick = { pickFolder.launch(START_FOLDER) }) { Text("곡 폴더 선택…") }
                            else if (compact) Button(onClick = { picking = true }) { Text("곡 목록") }
                            error?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(12.dp)) }
                        }
                    } else {
                        SectionBar(s, player)
                        HorizontalDivider()
                        val boxes = s.barBoxes?.takeIf { it.size == s.bars.size } ?: emptyList()
                        val sc = score
                        if (sc != null) {
                            // 마디 위치가 없으면 악보만 보여 주고, 이동은 구간 버튼으로. 같은 마디에 시작 지점이 여럿이면 앞의 것(맥과 같음)
                            val cues = s.cues.orEmpty().reversed().associate { it.bar to (it.name ?: "") }
                            ScoreView(sc, boxes, player, scoreOpacity.toFloat(), cues, boxStyle,
                                Modifier.weight(1f).fillMaxWidth().background(Color.White))
                        } else BarGrid(s, player, Modifier.weight(1f).fillMaxWidth().padding(12.dp))
                    }
                    if (s != null) { HorizontalDivider(); StatusBar(s, player, error, notice) }
                }
                if (showInspector && !compact) {
                    VerticalDivider()
                    inspector(Modifier.width(310.dp).fillMaxHeight())
                }
            }
        }
    }

    missingMessage?.let { m ->
        AlertDialog(onDismissRequest = { missingMessage = null }, title = { Text("악기 음원") }, text = { Text(m) },
            confirmButton = { TextButton(onClick = { missingMessage = null }) { Text("확인") } })
    }
    if (picking) {
        val list = songList
        AlertDialog(
            onDismissRequest = { picking = false },
            title = { Text("곡 목록") },
            text = {
                if (folder == null) Text("곡 폴더를 골라 주세요.")
                else if (list == null) Text("곡 폴더를 읽을 수 없습니다. 폴더를 다시 골라 주세요.")
                else if (list.isEmpty()) Text("이 폴더에 곡 파일(.json)이 없습니다.")
                else LazyColumn(Modifier.heightIn(max = 420.dp)) {
                    items(list) { e ->
                        Text(e.name.removeSuffix(".json"), Modifier.fillMaxWidth().clickable { picking = false; open(folder!!.song(e)) }.padding(vertical = 10.dp),
                            fontWeight = if (e.name == source?.name) FontWeight.Bold else FontWeight.Normal)
                    }
                }
            },
            confirmButton = { TextButton(onClick = { picking = false; pickFolder.launch(START_FOLDER) }) { Text("곡 폴더…") } },
            dismissButton = { TextButton(onClick = { picking = false }) { Text("닫기") } },
        )
    }
    if (showPrefs) PrefsDialog(
        player, folder, prefs.saved != null, notice, prefs.soundFolder == null,
        onDismiss = { showPrefs = false },
        onChooseFolder = { pickFolder.launch(START_FOLDER) },
        onChooseSoundFolder = { pickSoundFolder.launch(SOUND_START_FOLDER) },
        onDefaultSoundFolder = { setLibrary(DirLibrary(defaultSoundDir(context)), null); notice = "기본 폴더" },
        onReset = { apply(AppSettings.factory); notice = "초기값으로 되돌림" },
        onSave = { prefs.saved = current().toJson(); notice = "설정 저장함" },
        onLoad = { prefs.saved?.let(AppSettings::fromJson)?.let { apply(it); notice = "설정 불러옴" } },
    )
    if (showHelp) DynamicsHelpDialog { showHelp = false }
}

/** 맥 툴바: [곡 목록] 제목 | ▶ 엔딩 구간 반복 예약 취소 | 반주 ∨ 풀 ∧ | 템포 − 77 BPM + 템포 저장 | ⚙ | 패널 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Toolbar(
    song: Song?, player: Player, compact: Boolean, tempoChanged: Boolean, listShown: Boolean, inspectorShown: Boolean,
    onToggleList: () -> Unit, onToggleInspector: () -> Unit, onStep: (Int) -> Unit, onTempo: (Int) -> Unit, onSaveTempo: () -> Unit, onPrefs: () -> Unit,
) {
    val enabled = song != null
    FlowRow(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp), itemVerticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (compact) Small("곡 목록", true, onToggleList)
        else FilterChip(selected = listShown, onClick = onToggleList, label = { Text("☰ 곡 목록") })
        Column(Modifier.widthIn(max = 260.dp).padding(end = 6.dp)) {
            Text(song?.title ?: "kampala-반주앱", fontWeight = FontWeight.Bold, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(song?.let { "${keyName(it.key, player.transpose)}조" + (if (player.transpose == 0) "" else " (%+d)".format(player.transpose)) + " · ${it.bars.size}마디" } ?: "곡을 고르세요",
                fontSize = 12.sp, color = Color.Gray, maxLines = 1)
        }
        Button(onClick = { if (player.isPlaying) player.stop() else player.play() }, enabled = enabled,
            contentPadding = PaddingValues(horizontal = 18.dp)) { Text(if (player.isPlaying) "■" else "▶", fontSize = 18.sp) }
        Small("엔딩", enabled && player.isPlaying) { player.endSong() }
        FilterChip(selected = player.loop, enabled = enabled, onClick = { player.loop = !player.loop; player.applyLive() }, label = { Text("구간 반복") })
        Small("예약 취소", enabled && player.pending != null) { player.cancelJump() }
        if (!compact) Spacer(Modifier.weight(1f))
        // 반주 세기: ∨ 반주/풀 ∧ (↑↓ 키). 볼륨이 아니라 반주 방식, 다음 마디부터
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Small("∨", enabled && player.dynamics != Dynamics.SOFT) { onStep(-1) }
            Column(Modifier.widthIn(min = 40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("반주", fontSize = 10.sp, color = Color.Gray)
                Text(player.dynamics.shortName, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            }
            Small("∧", enabled && player.dynamics != Dynamics.FULL) { onStep(1) }
        }
        // 템포: − 77 BPM + 템포 저장
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Small("−", enabled && player.tempo > TEMPO_MIN) { onTempo(-1) }
            Row(Modifier.widthIn(min = 64.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.Center) {
                Text("${player.tempo.roundToInt()}", fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                Text(" BPM", fontSize = 11.sp, color = Color.Gray)
            }
            Small("+", enabled && player.tempo < TEMPO_MAX) { onTempo(1) }
            Small("템포 저장", enabled && tempoChanged, onSaveTempo)
        }
        Small("⚙", true, onPrefs)
        FilterChip(selected = inspectorShown, onClick = onToggleInspector,
            label = { Text(if (compact) (if (inspectorShown) "설정 ▲" else "설정 ▼") else "패널 ▸") })
    }
}

/** 맥 사이드바: 곡 폴더의 곡 목록 */
@Composable
private fun SongList(modifier: Modifier, folder: SongFolder?, list: List<SongFolder.Entry>?, selected: String?,
                     onOpen: (SongFolder.Entry) -> Unit, onChooseFolder: () -> Unit, onReload: () -> Unit) {
    Column(modifier.background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f))) {
        Text(folder?.let { folderLabel(it.tree) } ?: "곡 폴더", fontSize = 12.sp, color = Color.Gray, maxLines = 1, overflow = TextOverflow.MiddleEllipsis,
            modifier = Modifier.padding(start = 14.dp, end = 10.dp, top = 10.dp, bottom = 4.dp))
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                folder == null -> Text("곡 폴더 없음\n아래 버튼으로 곡 폴더를 고르세요", color = Color.Gray, fontSize = 13.sp, modifier = Modifier.padding(14.dp))
                list == null -> Text("곡 폴더를 읽을 수 없습니다. 폴더를 다시 골라 주세요.", color = Color.Gray, fontSize = 13.sp, modifier = Modifier.padding(14.dp))
                list.isEmpty() -> Text("곡이 없습니다\n이 폴더에 곡 파일(.json)이 없습니다", color = Color.Gray, fontSize = 13.sp, modifier = Modifier.padding(14.dp))
                else -> LazyColumn(Modifier.fillMaxSize()) {
                    items(list) { e ->
                        val on = sameName(e.name, selected ?: "")
                        Text(e.name.removeSuffix(".json"), maxLines = 1, overflow = TextOverflow.Ellipsis,
                            color = if (on) Color.White else Color.Unspecified, fontSize = 15.sp,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 1.dp)
                                .background(if (on) MaterialTheme.colorScheme.primary else Color.Transparent, MaterialTheme.shapes.small)
                                .clickable { onOpen(e) }.padding(horizontal = 10.dp, vertical = 9.dp))
                    }
                }
            }
        }
        HorizontalDivider()
        Row(Modifier.fillMaxWidth().padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onChooseFolder) { Text("곡 폴더…") }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = onReload, enabled = folder != null) { Text("↻") }
        }
    }
}

/** 악보 위: 구간 버튼(지금 구간 강조, 숫자 키 1~9)과 이동 시점 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SectionBar(song: Song, player: Player) {
    val currentSection = player.currentBar?.let { b -> song.sections.indexOfLast { it.start <= b } }
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            song.sections.forEachIndexed { i, s ->
                FilterChip(selected = currentSection == i, onClick = { player.tapSection(i) }, label = { Text(s.name) })
            }
        }
        Text("이동 시점", fontSize = 12.sp, color = Color.Gray, modifier = Modifier.padding(horizontal = 8.dp))
        SingleChoiceSegmentedButtonRow(Modifier.width(220.dp)) {
            listOf(false to "마디 끝", true to "프레이즈 끝").forEachIndexed { i, (v, label) ->
                SegmentedButton(selected = player.switchAtPhraseEnd == v, onClick = { player.switchAtPhraseEnd = v },
                    shape = SegmentedButtonDefaults.itemShape(i, 2), icon = {}) { Text(label, fontSize = 13.sp, maxLines = 1) }
            }
        }
    }
}

/** 악보 아래: 지금 위치 · 예약된 이동 · 알림 */
@Composable
private fun StatusBar(song: Song, player: Player, error: String?, notice: String) {
    Row(Modifier.fillMaxWidth().height(32.dp).background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(positionText(song, player), fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 1)
        pendingText(song, player)?.let { Text("↳ $it", color = Orange, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false)) }
        Spacer(Modifier.weight(1f))
        if (error != null) Text(error, color = MaterialTheme.colorScheme.error, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        else if (notice.isNotEmpty()) Text(notice, color = Color.Gray, fontSize = 13.sp, maxLines = 1)
    }
}

/** 맥 인스펙터: 반주법 · 템포 · 가이드 멜로디 · 곡 · 악기 · 화면 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Inspector(
    modifier: Modifier, player: Player, song: Song?, notice: String, names: Map<NoteEvent.Part, String>,
    melodyVolume: Double, scoreOpacity: Double, hasScore: Boolean, boxStyle: BoxStyle, savedTempo: Double, tempoChanged: Boolean,
    onStep: (Int) -> Unit, onMelodyVolume: (Double) -> Unit, onScoreOpacity: (Double) -> Unit, onBoxStyle: (BoxStyle) -> Unit,
    onSave: () -> Unit, onSaveTempo: () -> Unit, onHelp: () -> Unit, onSound: (NoteEvent.Part, String) -> Unit,
) {
    val enabled = song != null
    val hasMelody = song?.melody != null
    Column(modifier.verticalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Header("반주법")
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            Dynamics.entries.forEachIndexed { i, d ->
                SegmentedButton(selected = player.dynamics == d, enabled = enabled, onClick = { player.dynamics = d; player.applyLive() },
                    shape = SegmentedButtonDefaults.itemShape(i, 3), icon = {}) { Text(d.shortName, maxLines = 1) }
            }
        }
        Text(player.dynamics.explanation, fontSize = 12.sp, color = Color.Gray)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("볼륨이 아니라 반주 방식 · ↑↓ 키", fontSize = 12.sp, color = Color.Gray, modifier = Modifier.weight(1f))
            TextButton(onClick = onHelp) { Text("설명 ?") }
        }

        Header("템포")
        Row(verticalAlignment = Alignment.CenterVertically) {
            Slider(value = player.tempo.toFloat(), onValueChange = { player.tempo = it.roundToInt().toDouble(); player.applyLive() },
                valueRange = TEMPO_MIN.toFloat()..TEMPO_MAX.toFloat(), enabled = enabled, modifier = Modifier.weight(1f))
            Text("${player.tempo.roundToInt()}", Modifier.width(40.dp), fontWeight = FontWeight.SemiBold)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(if (song != null) "곡 파일: ${savedTempo.roundToInt()}" else "", fontSize = 12.sp, color = Color.Gray, modifier = Modifier.weight(1f))
            Small("템포 저장", enabled && tempoChanged, onSaveTempo)
        }

        Header("가이드 멜로디")
        SwitchRow("가이드 멜로디 (M)", player.melodyOn, enabled && hasMelody) { player.melodyOn = it; player.applyLive() }
        SwitchRow("멜로디만 듣기", player.melodyOnly, enabled && hasMelody) { player.melodyOnly = it; player.applyLive() }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("크기")
            Slider(value = melodyVolume.toFloat(), onValueChange = { onMelodyVolume(it.toDouble()) }, enabled = enabled && hasMelody,
                modifier = Modifier.weight(1f).padding(horizontal = 8.dp))
            Text("${(melodyVolume * 100).roundToInt()}%", Modifier.width(44.dp))
        }

        Header("곡")
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("조옮김", Modifier.weight(1f))
            // 재생 중 바꾸면 이미 예약된 마디와 섞임
            Small("−", enabled && !player.isPlaying) { player.transpose -= 1; onSave() }
            Text(song?.let { (if (player.transpose == 0) "0" else "%+d".format(player.transpose)) + " · " + keyName(it.key, player.transpose) } ?: "0",
                Modifier.widthIn(min = 72.dp).padding(horizontal = 6.dp), maxLines = 1)
            Small("+", enabled && !player.isPlaying) { player.transpose += 1; onSave() }
        }
        SwitchRow("카운트인", player.countIn, enabled) { player.countIn = it }
        SwitchRow("인트로", player.introOn, enabled) { player.introOn = it; onSave() }

        // 찬양팀 악기 순서. "없음"이면 그 악기를 빼고 연주(건반은 반주의 중심이라 없음 없음). 재생 중 음원 교체는 소리가 끊길 수 있어 막음
        Header("악기")
        listOf(NoteEvent.Part.MELODY to "가이드 멜로디", NoteEvent.Part.PIANO to "건반", NoteEvent.Part.BASS to "베이스",
            NoteEvent.Part.PAD to "패드", NoteEvent.Part.DRUMS to "드럼").forEach { (part, title) ->
            SoundPicker(title, Sounds.menus.getValue(part), names.getValue(part), player, enabled && !player.isPlaying) { onSound(part, it) }
        }
        Text("드럼은 소프트 반주에서 쉼. 음원 폴더는 ⚙ 설정에서 바꿉니다.", fontSize = 12.sp, color = Color.Gray)

        Header("화면")
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("마디 칸 모양", Modifier.weight(1f))
            var open by remember { mutableStateOf(false) }
            Box {
                Small(boxStyle.label + " ▾", true) { open = true }
                DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                    BoxStyle.entries.forEach { b -> DropdownMenuItem(text = { Text((if (b == boxStyle) "✓ " else "    ") + b.label) }, onClick = { open = false; onBoxStyle(b) }) }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("악보 배경")
            Slider(value = scoreOpacity.toFloat(), onValueChange = { onScoreOpacity(it.toDouble()) }, enabled = enabled && hasScore,
                modifier = Modifier.weight(1f).padding(horizontal = 8.dp))
            Text("${(scoreOpacity * 100).roundToInt()}%", Modifier.width(44.dp))
        }
        if (notice.isNotEmpty()) Text(notice, fontSize = 12.sp, color = Color.Gray)
    }
}

@Composable
private fun Header(text: String) = Text(text, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = MaterialTheme.colorScheme.primary,
    modifier = Modifier.padding(top = 10.dp))

@Composable
private fun SwitchRow(text: String, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f), color = if (enabled) Color.Unspecified else Color.Gray)
        Switch(checked = checked, onCheckedChange = onChange, enabled = enabled)
    }
}

/** 맥 설정 창(⌘,): 곡 폴더 · 악기 라이브러리 · 설정 한 벌 */
@Composable
private fun PrefsDialog(
    player: Player, folder: SongFolder?, hasSaved: Boolean, notice: String, isDefaultSoundFolder: Boolean,
    onDismiss: () -> Unit, onChooseFolder: () -> Unit, onChooseSoundFolder: () -> Unit, onDefaultSoundFolder: () -> Unit,
    onReset: () -> Unit, onSave: () -> Unit, onLoad: () -> Unit,
) {
    val idle = !player.isPlaying // 재생 중 음원 교체·설정 바꾸기는 소리가 끊길 수 있음
    AlertDialog(
        onDismissRequest = onDismiss, title = { Text("설정") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Header("곡 폴더")
                Text(folder?.let { folderLabel(it.tree) } ?: "선택 안 됨", fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.MiddleEllipsis)
                Row { Spacer(Modifier.weight(1f)); Small("폴더 선택…", true, onChooseFolder) }
                Header("악기 라이브러리")
                Text(player.library.label, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.MiddleEllipsis)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Spacer(Modifier.weight(1f))
                    Small("기본 폴더", idle && !isDefaultSoundFolder, onDefaultSoundFolder)
                    Small("폴더 선택…", idle, onChooseSoundFolder)
                }
                Text("sf2·sfz 음원 파일이 들어 있는 폴더. 고른 음원이 없으면 기본 음원으로 연주합니다.", fontSize = 12.sp, color = Color.Gray)
                Header("설정 한 벌")
                @OptIn(ExperimentalLayoutApi::class)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Small("설정 초기화", idle, onReset)
                    Small("현재 설정 저장", true, onSave)
                    Small("저장한 설정 불러오기", idle && hasSaved, onLoad)
                }
                if (notice.isNotEmpty()) Text(notice, fontSize = 12.sp, color = Color.Gray)
                Text("악기 5개·반주법·가이드 멜로디·멜로디 크기·카운트인·이동 시점·악보 배경·마디 칸 모양. 템포·조옮김·인트로는 곡 파일에 저장되어 빠집니다.",
                    fontSize = 12.sp, color = Color.Gray)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("닫기") } },
    )
}

/** 맥 도움말 › 반주 세기 설명 */
@Composable
private fun DynamicsHelpDialog(onDismiss: () -> Unit) {
    val rows = listOf(
        listOf("건반 오른손", "화음을 길게 한 번", "2박마다", "매 박"),
        listOf("건반 왼손", "근음 한 번", "8분음 펼침", "8분음 펼침"),
        listOf("베이스", "쉼", "근음", "근음 + 마디 끝 옥타브 밀어 줌"),
        listOf("드럼", "쉼", "하이햇·킥·사이드 스틱", "라이드·킥·스네어"),
        listOf("패드", "조금 크게", "기본", "기본"),
        listOf("누르는 세기", "−14", "기준(0)", "+14"),
    )
    AlertDialog(
        onDismissRequest = onDismiss, title = { Text("반주 세기: 소프트 · 보통 · 풀") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("볼륨(소리 크기)이 아니라 반주를 어떻게 치는지 정하는 3단계입니다. 가운데 「보통」이 기준이고, 바꾸면 다음 마디부터 적용됩니다.")
                Row { listOf("", "소프트", "보통 (기준)", "풀").forEachIndexed { i, t -> Text(t, Modifier.weight(if (i == 0) 0.9f else 1f), fontWeight = FontWeight.SemiBold) } }
                HorizontalDivider()
                rows.forEach { r -> Row { r.forEachIndexed { i, t -> Text(t, Modifier.weight(if (i == 0) 0.9f else 1f), fontSize = 13.sp, color = if (i == 0) Color.Gray else Color.Unspecified) } } }
                Text("「누르는 세기」는 건반·베이스·드럼을 누르는 힘(MIDI 세기 0~127)의 차이입니다. 패드에는 적용되지 않습니다.", fontSize = 13.sp, color = Color.Gray)
                Text("바꾸는 법: 툴바의 ∨ ∧ 버튼, 키보드 ↓ ↑, 오른쪽 패널의 「반주법」", fontSize = 13.sp)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("닫기") } },
    )
}

@Composable
private fun SoundPicker(title: String, list: List<SoundChoice>, selected: String, player: Player, enabled: Boolean, onPick: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.width(96.dp), fontSize = 14.sp, color = if (enabled) Color.Unspecified else Color.Gray)
        Box(Modifier.weight(1f)) {
            OutlinedButton(onClick = { open = true }, enabled = enabled, modifier = Modifier.fillMaxWidth().heightIn(min = 36.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp)) {
                Text(label(list.firstOrNull { it.name == selected } ?: list[0], player), maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 13.sp)
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                list.forEach { c -> DropdownMenuItem(text = { Text(label(c, player)) }, onClick = { open = false; onPick(c.name) }) }
            }
        }
    }
}

/** 작은 버튼(한 줄에 들어가게 안쪽 여백·글자를 줄임) */
@Composable
private fun Small(text: String, enabled: Boolean, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, enabled = enabled, modifier = Modifier.heightIn(min = 36.dp),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp)) { Text(text, fontSize = 14.sp, maxLines = 1) }
}

/** 반주 세기 짧은 이름(소프트·보통·풀)과 한 줄 설명(맥 DynamicsHelp.swift와 같음) */
private val Dynamics.shortName get() = label.substringBefore(" · ")
private val Dynamics.explanation get() = when (this) {
    Dynamics.SOFT -> "소프트: 건반은 화음을 길게 한 번, 베이스·드럼은 쉼, 패드는 조금 크게. 누르는 세기 −14"
    Dynamics.NORMAL -> "보통(기준): 건반 오른손 2박마다·왼손 8분음 펼침, 베이스 근음, 드럼 하이햇·킥·사이드 스틱"
    Dynamics.FULL -> "풀: 건반 오른손 매 박, 베이스가 마디 끝에서 옥타브 위로 밀어 줌, 드럼 라이드·킥·스네어. 누르는 세기 +14"
}

private fun folderLabel(tree: Uri) = runCatching {
    android.provider.DocumentsContract.getTreeDocumentId(tree).replace("primary:", "내장 저장공간/")
}.getOrDefault(tree.toString())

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

/**
 * 예전 기본 건반(YDP)을 쓰던 기기를 새 기본 건반으로 한 번만 바꿈. 바꾼 뒤 YDP를 다시 고르면 그것을 지킴.
 * 새 음원이 폴더에 없고 YDP가 있으면 YDP를 그대로 씀(업데이트했더니 기본 피아노로 바뀌는 일이 없게)
 */
fun moveDefaultPiano(prefs: Prefs, library: SoundLibrary) {
    if (prefs.pianoDefaultMoved) return
    val k = key(NoteEvent.Part.PIANO)
    val new = Sounds.defaults.getValue(NoteEvent.Part.PIANO)
    val ydp = Sounds.pianos.first { it.name == "YDP 그랜드" }
    val now = prefs.sound(k, "")
    if (library.has(new.file!!)) {
        if (now == ydp.name) prefs.setSound(k, new.name)
        prefs.pianoDefaultMoved = true
    } else if (now == "" && library.has(ydp.file!!)) prefs.setSound(k, ydp.name)
}

/** 저장된 악기 이름(없으면 초기값) */
fun soundNames(prefs: Prefs): Map<NoteEvent.Part, String> {
    val f = AppSettings.factory
    return mapOf(NoteEvent.Part.MELODY to f.lead, NoteEvent.Part.PIANO to f.piano, NoteEvent.Part.BASS to f.bass,
        NoteEvent.Part.PAD to f.pad, NoteEvent.Part.DRUMS to f.drums).mapValues { (p, d) -> prefs.sound(key(p), d) }
}

/** 저장된 악기 이름으로 재생기에 줄 음원 */
fun soundChoices(prefs: Prefs): Map<NoteEvent.Part, SoundChoice> = soundNames(prefs).mapValues { (p, n) -> choice(p, n) }
