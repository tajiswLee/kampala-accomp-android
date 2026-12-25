package app.kampala.accomp.ui

import android.os.SystemClock
import android.view.KeyEvent
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import app.kampala.accomp.MainActivity
import app.kampala.accomp.core.ScoreFit
import app.kampala.accomp.core.ScoreLayout
import app.kampala.accomp.core.TapTempo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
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
    var scoreFit by remember { mutableStateOf(prefs.scoreFit) }
    var scoreSplit by remember { mutableStateOf<Double?>(null) } // 두 단 보기에서 나눌 높이
    var rightPedal by remember { mutableStateOf(prefs.rightPedal) }
    var leftPedal by remember { mutableStateOf(prefs.leftPedal) }
    /** 그날 부를 곡 순서와 거기서 연 줄(id) */
    var setlist by remember { mutableStateOf(prefs.setlist) }
    var setItem by remember { mutableStateOf<String?>(null) }
    /** 연주 중에 고른 다른 곡과 그 세트리스트 줄. 확인을 받으면 정지하고 엶 */
    var pendingOpen by remember { mutableStateOf<Pair<SongSource, String?>?>(null) }
    var checking by remember { mutableStateOf(false) }
    var checks by remember { mutableStateOf<List<SongCheck>?>(null) }
    /** 예배 모드: 전체 화면으로 악보만 크게(양쪽 패널 숨김) */
    var worship by rememberSaveable { mutableStateOf(false) }
    var leaving by remember { mutableStateOf(false) }
    val tapTempo = remember { TapTempo() }
    val scope = rememberCoroutineScope()
    val activity = context as? MainActivity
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

    fun open(src: SongSource, item: String? = null) {
        if (src.name == source?.name && song != null) { setItem = item; return }
        if (player.isPlaying) { pendingOpen = src to item; return } // 실수로 연주가 끊기지 않게 먼저 물어봄
        runCatching { Song.parse(src.readText()) }
            .onSuccess { s ->
                song = s; source = src; setItem = item; error = null; notice = ""; savedTempo = s.tempo
                val bitmap = s.source?.let { runCatching { src.image(it) }.getOrNull() }
                score = bitmap?.asImageBitmap()
                scoreSplit = bitmap?.let { b -> ScoreLayout.split(s.barBoxes.orEmpty(), b.width, b.height) { y, n -> grayRows(b, y, n) } }
                if (s.source != null && score == null) error = "악보 그림(${s.source})을 찾지 못했습니다"
                player.load(s)
            }
            .onFailure { error = "곡 파일을 읽지 못했습니다: ${it.message}" }
    }

    fun changeSetlist(list: List<SetItem>) { setlist = list; prefs.setlist = list }
    fun find(item: SetItem) = songList?.firstOrNull { sameName(it.name, item.file) }
    fun openSetItem(item: SetItem) {
        val e = find(item)
        if (e == null) error = "세트리스트의 「${item.title}」을(를) 곡 폴더에서 찾지 못했습니다" else open(folder!!.song(e), item.id)
    }
    /** 세트리스트에서 지금 곡의 앞(-1)·뒤(+1) 곡. 세트리스트에서 연 곡이 아니면 +1은 첫 곡 */
    fun neighbor(step: Int): SetItem? {
        val i = setlist.indexOfFirst { it.id == setItem }
        return if (i < 0) { if (step > 0) setlist.firstOrNull() else null } else setlist.getOrNull(i + step)
    }

    /** 예배 전 점검: 세트리스트(비었으면 곡 폴더 전체)의 곡 파일·악보 그림·마디 칸·코드와 고른 음원 */
    fun runCheck() {
        val f = folder ?: return
        checking = true; checks = null
        val missing = NoteEvent.Part.entries.map { choice(it, names.value.getValue(it)) }.filter { !player.available(it) }
        val items = setlist
        scope.launch {
            checks = withContext(Dispatchers.IO) {
                val all = runCatching { f.files() }.getOrDefault(emptyList())
                val targets: List<Pair<String, SongFolder.Entry?>> =
                    if (items.isEmpty()) all.filter { it.name.endsWith(".json", ignoreCase = true) }.map { it.name.removeSuffix(".json") to it }
                    else items.map { i -> i.title to all.firstOrNull { sameName(it.name, i.file) } }
                listOf(SongCheck("악기 음원", missing.map { "${it.name} 파일이 없어 기본 음원으로 연주합니다" })) +
                    targets.map { (name, e) -> SongCheck(name, songProblems(e?.let { f.song(it, all) })) }
            }
        }
    }

    /** 바꾼 값 하나만 곡 파일에 씀(템포는 「템포 저장」으로만). 실패하면 알림 */
    fun write(title: String, key: String, value: String): Boolean {
        val src = source ?: return false
        return runCatching { src.write(Song.withValue(src.readText(), key, value)) }
            .onSuccess { error = null }
            .onFailure { error = "$title 저장 실패(곡 파일): ${it.message}" }.isSuccess
    }

    val tempoChanged = song != null && savedTempo.roundToInt() != player.tempo.roundToInt()
    fun saveTempo() {
        val n = player.tempo.roundToInt()
        if (write("템포", "tempo", "$n")) { savedTempo = n.toDouble(); notice = "템포 $n 저장함" }
    }
    fun nudgeTempo(d: Int) { player.tempo = (player.tempo.roundToInt() + d).toDouble().coerceIn(TEMPO_MIN, TEMPO_MAX); player.applyLive() }
    /** 탭 버튼·T 키: 박에 맞춰 세 번 이상 두드리면 그 템포로 */
    fun tapForTempo(millis: Long) {
        val bpm = tapTempo.tap(millis / 1000.0) ?: return
        player.tempo = bpm.roundToInt().toDouble().coerceIn(TEMPO_MIN, TEMPO_MAX); player.applyLive()
    }
    /** 재생 → 일시 정지 → 이어서 재생 */
    fun togglePlay() { if (player.isPaused) player.resume() else if (player.isPlaying) player.pause() else player.play() }
    /** K 키: 다음 구간부터 반음 → 온음 → 취소 */
    fun cycleKeyUp() = player.raiseKey(when (val n = player.pendingShift) { 0 -> 1; 1 -> 2; else -> n })

    fun perform(a: PedalAction) {
        val s = song ?: return
        when (a) {
            PedalAction.NONE -> {}
            PedalAction.PLAY_PAUSE -> togglePlay()
            // 멈춰 있으면 시작(이어 가기), 연주 중이면 연주 순서에서 다음에 나올 다른 구간으로
            PedalAction.NEXT_SECTION -> if (!player.isPlaying || player.isPaused) togglePlay() else player.nextSection()
            PedalAction.REPEAT_SECTION -> if (player.isPlaying && !player.isPaused)
                player.currentBar?.let { b -> s.sections.indexOfLast { it.start <= b } }?.takeIf { it >= 0 }?.let { player.tapSection(it) }
            PedalAction.CUE -> s.cues?.firstOrNull()?.let { player.hold(it.bar) }
            PedalAction.ENDING -> if (player.isPlaying) player.endSong()
            PedalAction.KEY_UP -> player.raiseKey(1)
            PedalAction.NEXT_SONG -> neighbor(1)?.let(::openSetItem)
            PedalAction.PREVIOUS_SONG -> neighbor(-1)?.let(::openSetItem)
        }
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

    // 단축키(키보드·페달, 맥 연주 메뉴와 같음): 스페이스 재생·일시 정지, E 엔딩, L 구간 반복, Esc 예약 취소, M 멜로디, T 탭 템포,
    // K 조 올리기, ↑↓ 반주 세기, ] [ 템포, → PageDown 오른쪽 페달, ← PageUp 왼쪽 페달, Ctrl(⌘)+S 템포 저장, Ctrl(⌘)+←→ 세트리스트 앞·뒤 곡, 1~9 구간.
    // 여기서 안 쓰는 키(음량 등)는 false로 시스템에 넘김
    fun handleKey(e: KeyEvent): Boolean {
        val s = song ?: return false
        val first = e.repeatCount == 0 // 누르고 있어도 한 번만(템포 [ ] 는 반복)
        if (e.isCtrlPressed || e.isMetaPressed) {
            when (e.keyCode) {
                KeyEvent.KEYCODE_S -> if (first && tempoChanged) saveTempo()
                KeyEvent.KEYCODE_DPAD_LEFT -> if (first) neighbor(-1)?.let(::openSetItem)
                KeyEvent.KEYCODE_DPAD_RIGHT -> if (first) neighbor(1)?.let(::openSetItem)
                else -> return false
            }
            return true
        }
        if (e.isAltPressed || e.isShiftPressed) return false
        val once: () -> Unit = when (e.keyCode) {
            KeyEvent.KEYCODE_RIGHT_BRACKET -> { nudgeTempo(1); return true }
            KeyEvent.KEYCODE_LEFT_BRACKET -> { nudgeTempo(-1); return true }
            KeyEvent.KEYCODE_SPACE -> ::togglePlay
            KeyEvent.KEYCODE_E -> ({ if (player.isPlaying) player.endSong() })
            KeyEvent.KEYCODE_L -> ({ player.loop = !player.loop; player.applyLive() })
            KeyEvent.KEYCODE_ESCAPE -> ({ if (player.pending != null) player.cancelJump() else worship = false })
            KeyEvent.KEYCODE_M -> ({ if (s.melody != null) { player.melodyOn = !player.melodyOn; player.applyLive() } })
            KeyEvent.KEYCODE_T -> ({ tapForTempo(e.eventTime) })
            KeyEvent.KEYCODE_K -> ::cycleKeyUp
            KeyEvent.KEYCODE_DPAD_UP -> ({ step(1) })
            KeyEvent.KEYCODE_DPAD_DOWN -> ({ step(-1) })
            KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_PAGE_DOWN -> ({ perform(rightPedal) })
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_PAGE_UP -> ({ perform(leftPedal) })
            in KeyEvent.KEYCODE_1..KeyEvent.KEYCODE_9 -> {
                val n = e.keyCode - KeyEvent.KEYCODE_1
                if (n >= s.sections.size) return false
                ({ player.tapSection(n) })
            }
            else -> return false
        }
        if (first) once()
        return true
    }
    SideEffect { activity?.onKey = ::handleKey }

    // 연주 중이거나 예배 모드면 화면이 꺼지지 않게
    val awake = player.isPlaying || worship
    LaunchedEffect(awake) {
        val flag = WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
        activity?.window?.run { if (awake) addFlags(flag) else clearFlags(flag) }
    }
    LaunchedEffect(worship) {
        activity?.window?.insetsController?.run {
            if (worship) {
                systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                hide(WindowInsets.Type.systemBars())
            } else show(WindowInsets.Type.systemBars())
        }
    }
    // 뒤로: 예배 모드 끝내기, 연주 중에는 앱을 나갈지 한 번 물어봄
    BackHandler(enabled = awake) { if (worship) worship = false else leaving = true }

    // 상태 표시줄·제스처 막대와 겹치지 않게(안드로이드 15부터 화면 끝까지 그림)
    BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(androidx.compose.foundation.layout.WindowInsets.safeDrawing)) {
        val compact = maxWidth < 600.dp || maxHeight < 600.dp
        val narrow = !compact && maxWidth < 1000.dp
        val showList = !worship && !compact && (if (narrow) showListNarrow else showListWide)
        val showInspector = !worship && if (compact) showInspectorSmall else if (narrow) showInspectorNarrow else showInspectorWide
        val inspectorInPlace = compact && showInspector

        val inspector = @Composable { m: Modifier ->
            Inspector(m, player, song, notice, names.value, melodyVolume, scoreOpacity, score != null, boxStyle, savedTempo, tempoChanged,
                onStep = ::step,
                onMelodyVolume = { melodyVolume = it; prefs.melodyVolume = it; player.melodyVolume = it.toFloat(); player.applyLive() },
                onScoreOpacity = { scoreOpacity = it; prefs.scoreOpacity = it },
                onBoxStyle = { boxStyle = it; prefs.boxStyle = it },
                onTranspose = { d -> player.transpose += d; write("조옮김", "transpose", "${player.transpose}") },
                onIntro = { player.introOn = it; write("인트로", "introOn", "$it") }, onSaveTempo = ::saveTempo, onHelp = { showHelp = true },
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
                onStep = ::step, onTempo = ::nudgeTempo, onSaveTempo = ::saveTempo, onPrefs = { showPrefs = true },
                onPlay = ::togglePlay, onTap = { tapForTempo(SystemClock.uptimeMillis()) }, worship = worship, onWorship = { worship = !worship })
            HorizontalDivider()
            Row(Modifier.weight(1f).fillMaxWidth()) {
                if (showList) {
                    SongList(Modifier.width(240.dp).fillMaxHeight(), folder, songList, source?.name, setlist, setItem, ::changeSetlist, { find(it) == null },
                        onOpen = { e -> folder?.let { open(it.song(e)) } }, onOpenItem = ::openSetItem,
                        onChooseFolder = { pickFolder.launch(START_FOLDER) }, onReload = ::reloadList, onCheck = ::runCheck)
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
                                Modifier.weight(1f).fillMaxWidth().background(Color.White),
                                fermatas = s.fermatas.orEmpty().map { it.bar }.toSet(), fit = scoreFit, split = scoreSplit)
                        } else BarGrid(s, player, Modifier.weight(1f).fillMaxWidth().padding(12.dp))
                    }
                    if (s != null) { HorizontalDivider(); StatusBar(s, player, error, notice, compact,
                        neighbor(-1).takeIf { setlist.isNotEmpty() }, neighbor(1).takeIf { setlist.isNotEmpty() }, setlist.isNotEmpty(), ::openSetItem,
                        scoreFit.takeIf { score != null }) { scoreFit = it; prefs.scoreFit = it } }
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
                else SongRows(Modifier.heightIn(max = 420.dp), folder?.let { folderLabel(it.tree) } ?: "", list, source?.name, setlist, setItem, ::changeSetlist, { find(it) == null },
                    onOpen = { picking = false; open(folder!!.song(it)) }, onOpenItem = { picking = false; openSetItem(it) })
            },
            confirmButton = { TextButton(onClick = { picking = false; pickFolder.launch(START_FOLDER) }) { Text("곡 폴더…") } },
            dismissButton = {
                TextButton(onClick = { picking = false; runCheck() }, enabled = !list.isNullOrEmpty()) { Text("점검") }
                TextButton(onClick = { picking = false }) { Text("닫기") }
            },
        )
    }
    pendingOpen?.let { (src, item) ->
        AlertDialog(onDismissRequest = { pendingOpen = null }, title = { Text("연주 중입니다") },
            text = { Text("연주를 정지하고 「${src.name.removeSuffix(".json")}」을(를) 열까요?") },
            confirmButton = { TextButton(onClick = { pendingOpen = null }) { Text("계속 연주") } },
            dismissButton = { TextButton(onClick = { pendingOpen = null; player.stop(); open(src, item) }) { Text("정지하고 열기") } })
    }
    if (leaving) AlertDialog(onDismissRequest = { leaving = false }, title = { Text("연주 중입니다") }, text = { Text("연주를 정지하고 앱을 끝낼까요?") },
        confirmButton = { TextButton(onClick = { leaving = false }) { Text("계속 연주") } },
        dismissButton = { TextButton(onClick = { leaving = false; player.stop(); activity?.finish() }) { Text("앱 끝내기") } })
    if (checking) CheckDialog(checks) { checking = false }
    if (showPrefs) PrefsDialog(
        player, folder, prefs.saved != null, notice, prefs.soundFolder == null,
        onDismiss = { showPrefs = false },
        onChooseFolder = { pickFolder.launch(START_FOLDER) },
        onChooseSoundFolder = { pickSoundFolder.launch(SOUND_START_FOLDER) },
        onDefaultSoundFolder = { setLibrary(DirLibrary(defaultSoundDir(context)), null); notice = "기본 폴더" },
        onReset = { apply(AppSettings.factory); notice = "초기값으로 되돌림" },
        onSave = { prefs.saved = current().toJson(); notice = "설정 저장함" },
        onLoad = { prefs.saved?.let(AppSettings::fromJson)?.let { apply(it); notice = "설정 불러옴" } },
        rightPedal, leftPedal, onRightPedal = { rightPedal = it; prefs.rightPedal = it }, onLeftPedal = { leftPedal = it; prefs.leftPedal = it },
    )
    if (showHelp) DynamicsHelpDialog { showHelp = false }
}

/** 그림의 가로줄 y0부터 count줄의 밝기(0~255). 두 단으로 나눌 빈 줄을 찾는 데 씀 */
private fun grayRows(b: android.graphics.Bitmap, y0: Int, count: Int): IntArray? = runCatching {
    IntArray(b.width * count).also { px ->
        b.getPixels(px, 0, b.width, 0, y0, b.width, count)
        for (i in px.indices) {
            val c = px[i]
            px[i] = if (c ushr 24 < 128) 255 else ((c shr 16 and 255) * 30 + (c shr 8 and 255) * 59 + (c and 255) * 11) / 100
        }
    }
}.getOrNull()

/** 맥 툴바: [곡 목록] 제목 | ▶ ■ 엔딩 구간 반복 예약 취소 | 반주 ∨ 풀 ∧ | 템포 − 77 BPM + 템포 저장 | ⚙ | 패널 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Toolbar(
    song: Song?, player: Player, compact: Boolean, tempoChanged: Boolean, listShown: Boolean, inspectorShown: Boolean,
    onToggleList: () -> Unit, onToggleInspector: () -> Unit, onStep: (Int) -> Unit, onTempo: (Int) -> Unit, onSaveTempo: () -> Unit, onPrefs: () -> Unit,
    onPlay: () -> Unit, onTap: () -> Unit, worship: Boolean, onWorship: () -> Unit,
) {
    val enabled = song != null
    FlowRow(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp), itemVerticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (worship) Unit
        else if (compact) Small("곡 목록", true, onToggleList)
        else FilterChip(selected = listShown, onClick = onToggleList, label = { Text("☰") }, modifier = Modifier.semantics { contentDescription = "곡 목록" })
        Column(Modifier.widthIn(max = if (compact) 260.dp else 170.dp).padding(end = 4.dp)) {
            Text(song?.title ?: "kampala-반주앱", fontWeight = FontWeight.Bold, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val shift = player.transpose + player.liveShift
            Text(song?.let { "${keyName(it.key, shift)}조" + (if (shift == 0) "" else " (%+d)".format(shift)) + " · ${it.bars.size}마디" } ?: "곡을 고르세요",
                fontSize = 12.sp, color = Color.Gray, maxLines = 1)
        }
        // 재생 → 일시 정지 → 이어서. 정지하면 다음 재생은 처음부터
        val running = player.isPlaying && !player.isPaused
        Button(onClick = onPlay, enabled = enabled, contentPadding = PaddingValues(horizontal = 18.dp),
            modifier = Modifier.semantics { contentDescription = if (running) "일시 정지" else "재생" }) { TransportIcon(if (running) "pause" else "play") }
        OutlinedButton(onClick = { player.stop() }, enabled = enabled && player.isPlaying, contentPadding = PaddingValues(horizontal = 14.dp),
            modifier = Modifier.semantics { contentDescription = "정지" }) { TransportIcon("stop") }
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
            Small("탭", enabled, onTap)
            Small(if (compact) "템포 저장" else "저장", enabled && tempoChanged, onSaveTempo)
        }
        FilterChip(selected = worship, enabled = enabled || worship, onClick = onWorship, label = { Text(if (compact) "예배 모드" else "예배") }, modifier = Modifier.semantics { contentDescription = "예배 모드" })
        if (!worship) Small("⚙", true, onPrefs)
        if (!worship) FilterChip(selected = inspectorShown, onClick = onToggleInspector,
            label = { Text(if (compact) (if (inspectorShown) "설정 ▲" else "설정 ▼") else "패널") })
    }
}

/** 재생·일시 정지·정지 그림(글자로 쓰면 기기에 따라 컬러 이모지로 보임) */
@Composable
private fun TransportIcon(kind: String) {
    val c = LocalContentColor.current
    Canvas(Modifier.size(16.dp)) {
        val w = size.width; val h = size.height
        when (kind) {
            "play" -> drawPath(Path().apply { moveTo(w * 0.15f, 0f); lineTo(w, h / 2); lineTo(w * 0.15f, h); close() }, c)
            "pause" -> { drawRect(c, Offset(w * 0.1f, 0f), Size(w * 0.28f, h)); drawRect(c, Offset(w * 0.62f, 0f), Size(w * 0.28f, h)) }
            else -> drawRect(c, Offset(w * 0.06f, h * 0.06f), Size(w * 0.88f, h * 0.88f))
        }
    }
}

/** 곡 목록의 줄들: 세트리스트(⋮로 순서·빼기)와 곡 폴더(＋로 세트리스트에 추가) */
@Composable
private fun SongRows(modifier: Modifier, folderName: String, list: List<SongFolder.Entry>, selected: String?, setlist: List<SetItem>, setItem: String?,
                     onSetlist: (List<SetItem>) -> Unit, missing: (SetItem) -> Boolean, onOpen: (SongFolder.Entry) -> Unit, onOpenItem: (SetItem) -> Unit) {
    val inSet = setlist.any { it.id == setItem }
    LazyColumn(modifier) {
        item { ListTitle("세트리스트") }
        if (setlist.isEmpty()) item { Text("곡 옆의 ＋를 누르면 여기에 추가됩니다", fontSize = 12.sp, color = Color.Gray, modifier = Modifier.padding(start = 14.dp, end = 10.dp, bottom = 6.dp)) }
        itemsIndexed(setlist, key = { _, it -> it.id }) { i, item ->
            var menu by remember { mutableStateOf(false) }
            val gone = missing(item)
            SongRow((if (gone) "⚠ " else "${i + 1}. ") + item.title, item.id == setItem, if (gone) Orange else Color.Unspecified, { onOpenItem(item) }, "⋮", "세트리스트 메뉴", { menu = true }) {
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    fun move(d: Int) { menu = false; onSetlist(setlist.toMutableList().apply { add(i + d, removeAt(i)) }) }
                    DropdownMenuItem(text = { Text("위로") }, enabled = i > 0, onClick = { move(-1) })
                    DropdownMenuItem(text = { Text("아래로") }, enabled = i < setlist.lastIndex, onClick = { move(1) })
                    DropdownMenuItem(text = { Text("세트리스트에서 빼기") }, onClick = { menu = false; onSetlist(setlist.filter { it.id != item.id }) })
                    HorizontalDivider()
                    DropdownMenuItem(text = { Text("세트리스트 비우기") }, onClick = { menu = false; onSetlist(emptyList()) })
                }
            }
        }
        item { ListTitle(folderName) }
        items(list) { e ->
            SongRow(e.name.removeSuffix(".json"), !inSet && sameName(e.name, selected ?: ""), Color.Unspecified, { onOpen(e) }, "＋", "세트리스트에 추가",
                { onSetlist(setlist + SetItem(e.name)) })
        }
    }
}

@Composable
private fun ListTitle(text: String) = Text(text, fontSize = 12.sp, color = Color.Gray, maxLines = 1, overflow = TextOverflow.MiddleEllipsis,
    modifier = Modifier.padding(start = 14.dp, end = 10.dp, top = 10.dp, bottom = 4.dp))

@Composable
private fun SongRow(text: String, on: Boolean, color: Color, onClick: () -> Unit, action: String, actionLabel: String, onAction: () -> Unit, menu: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 1.dp)
        .background(if (on) MaterialTheme.colorScheme.primary else Color.Transparent, MaterialTheme.shapes.small), verticalAlignment = Alignment.CenterVertically) {
        Text(text, maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (on) Color.White else color, fontSize = 15.sp,
            modifier = Modifier.weight(1f).clickable(onClick = onClick).padding(start = 10.dp, top = 9.dp, bottom = 9.dp))
        Box {
            Text(action, color = if (on) Color.White else Color.Gray, fontSize = 17.sp,
                modifier = Modifier.semantics { contentDescription = actionLabel }.clickable(onClick = onAction).padding(horizontal = 12.dp, vertical = 7.dp))
            menu()
        }
    }
}

/** 맥 사이드바: 세트리스트와 곡 폴더의 곡 목록 */
@Composable
private fun SongList(modifier: Modifier, folder: SongFolder?, list: List<SongFolder.Entry>?, selected: String?, setlist: List<SetItem>, setItem: String?,
                     onSetlist: (List<SetItem>) -> Unit, missing: (SetItem) -> Boolean, onOpen: (SongFolder.Entry) -> Unit, onOpenItem: (SetItem) -> Unit,
                     onChooseFolder: () -> Unit, onReload: () -> Unit, onCheck: () -> Unit) {
    Column(modifier.background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f))) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                folder == null -> Text("곡 폴더 없음\n아래 버튼으로 곡 폴더를 고르세요", color = Color.Gray, fontSize = 13.sp, modifier = Modifier.padding(14.dp))
                list == null -> Text("곡 폴더를 읽을 수 없습니다. 폴더를 다시 골라 주세요.", color = Color.Gray, fontSize = 13.sp, modifier = Modifier.padding(14.dp))
                list.isEmpty() -> Text("곡이 없습니다\n이 폴더에 곡 파일(.json)이 없습니다", color = Color.Gray, fontSize = 13.sp, modifier = Modifier.padding(14.dp))
                else -> SongRows(Modifier.fillMaxSize(), folderLabel(folder.tree), list, selected, setlist, setItem, onSetlist, missing, onOpen, onOpenItem)
            }
        }
        HorizontalDivider()
        Row(Modifier.fillMaxWidth().padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onChooseFolder) { Text("곡 폴더…") }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = onCheck, enabled = !list.isNullOrEmpty(), contentPadding = PaddingValues(horizontal = 8.dp)) { Text("점검") }
            TextButton(onClick = onReload, enabled = folder != null, contentPadding = PaddingValues(horizontal = 4.dp)) { Text("↻") }
        }
    }
}

/** 악보 위: 구간 버튼(지금 구간 강조, 숫자 키 1~9)과 이동 시점 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SectionBar(song: Song, player: Player) {
    val currentSection = player.currentBar?.let { b -> song.sections.indexOfLast { it.start <= b } }
    val sections = @Composable { m: Modifier ->
        Row(m.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            song.sections.forEachIndexed { i, s ->
                FilterChip(selected = currentSection == i, onClick = { player.tapSection(i) }, label = { Text(s.name) })
            }
        }
    }
    BoxWithConstraints { val small = maxWidth < 560.dp; Column { // 좁으면(휴대폰) 구간 버튼을 따로 한 줄
    if (small) sections(Modifier.fillMaxWidth().padding(horizontal = 12.dp))
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        if (small) Spacer(Modifier.weight(1f)) else sections(Modifier.weight(1f))
        // 연주 중 다음 구간(또는 이동한 곳)부터 조를 올림. 이번 연주에만 적용
        Box(Modifier.padding(start = 8.dp)) {
            var open by remember { mutableStateOf(false) }
            val n = player.pendingShift
            Small(if (n == 0) "조 올리기 ▾" else "조 +$n 예약 ▾", player.isPlaying) { open = true }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                DropdownMenuItem(text = { Text("다음 구간부터 반음 올리기") }, onClick = { open = false; if (n != 1) player.raiseKey(1) })
                DropdownMenuItem(text = { Text("다음 구간부터 온음 올리기") }, onClick = { open = false; if (n != 2) player.raiseKey(2) })
                DropdownMenuItem(text = { Text("올리기 취소") }, enabled = n != 0, onClick = { open = false; player.raiseKey(n) })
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
    } }
}

/** 악보 아래: 지금 위치 · 예약된 이동 · 알림 */
@Composable
private fun StatusBar(song: Song, player: Player, error: String?, notice: String, compact: Boolean,
                      previous: SetItem?, next: SetItem?, hasSetlist: Boolean, onOpenItem: (SetItem) -> Unit, fit: ScoreFit?, onFit: (ScoreFit) -> Unit) {
    Row(Modifier.fillMaxWidth().height(44.dp).background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(positionText(song, player), fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 1)
        val pending = pendingText(song, player)
        val message = error ?: notice
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            if (player.pendingShift != 0) Text("↑ 다음 구간부터 ${keyName(song.key, player.transpose + player.liveShift + player.pendingShift)}조",
                color = Color(0xFF7D3BBF), fontSize = 14.sp, maxLines = 1)
            if (pending != null) Text("↳ $pending", color = Orange, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            // 이동 예약과 자리가 겹치면 오류만 보임
            if (message.isNotEmpty() && (pending == null || error != null)) Text(message, color = if (error != null) MaterialTheme.colorScheme.error else Color.Gray,
                fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
        }
        if (hasSetlist) {
            Small("‹", previous != null) { previous?.let(onOpenItem) }
            Small(if (next != null && !compact) "다음: ${next.title.take(if (pending != null) 6 else 14)} ›" else "›", next != null) { next?.let(onOpenItem) }
        }
        if (fit != null) Box {
            var open by remember { mutableStateOf(false) }
            Small("${fit.label} ▾", true) { open = true }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                ScoreFit.entries.forEach { f -> DropdownMenuItem(text = { Text((if (f == fit) "✓ " else "    ") + f.label) }, onClick = { open = false; onFit(f) }) }
            }
        }
    }
}

/** 맥 인스펙터: 반주법 · 템포 · 가이드 멜로디 · 곡 · 악기 · 화면 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Inspector(
    modifier: Modifier, player: Player, song: Song?, notice: String, names: Map<NoteEvent.Part, String>,
    melodyVolume: Double, scoreOpacity: Double, hasScore: Boolean, boxStyle: BoxStyle, savedTempo: Double, tempoChanged: Boolean,
    onStep: (Int) -> Unit, onMelodyVolume: (Double) -> Unit, onScoreOpacity: (Double) -> Unit, onBoxStyle: (BoxStyle) -> Unit,
    onTranspose: (Int) -> Unit, onIntro: (Boolean) -> Unit, onSaveTempo: () -> Unit, onHelp: () -> Unit, onSound: (NoteEvent.Part, String) -> Unit,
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
            Small("−", enabled && !player.isPlaying) { onTranspose(-1) }
            Text(song?.let { (if (player.transpose == 0) "0" else "%+d".format(player.transpose)) + " · " + keyName(it.key, player.transpose) } ?: "0",
                Modifier.widthIn(min = 72.dp).padding(horizontal = 6.dp), maxLines = 1)
            Small("+", enabled && !player.isPlaying) { onTranspose(1) }
        }
        SwitchRow("카운트인", player.countIn, enabled) { player.countIn = it }
        SwitchRow("인트로", player.introOn, enabled, onIntro)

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
    rightPedal: PedalAction, leftPedal: PedalAction, onRightPedal: (PedalAction) -> Unit, onLeftPedal: (PedalAction) -> Unit,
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
                Header("페달")
                PedalRow("오른쪽 (→ · Page Down)", rightPedal, onRightPedal)
                PedalRow("왼쪽 (← · Page Up)", leftPedal, onLeftPedal)
                Text("책장 넘김용 블루투스 페달을 기기에 연결하면 됩니다. 같은 키를 키보드로 눌러도 동작합니다. 「다음 구간으로」는 멈춰 있을 때 누르면 재생합니다.",
                    fontSize = 12.sp, color = Color.Gray)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("닫기") } },
    )
}

@Composable
private fun PedalRow(title: String, action: PedalAction, onPick: (PedalAction) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), fontSize = 14.sp)
        Box {
            Small("${action.label} ▾", true) { open = true }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                PedalAction.entries.forEach { a -> DropdownMenuItem(text = { Text((if (a == action) "✓ " else "    ") + a.label) }, onClick = { open = false; onPick(a) }) }
            }
        }
    }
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
    OutlinedButton(onClick = onClick, enabled = enabled, modifier = Modifier.heightIn(min = 36.dp).widthIn(min = 38.dp),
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
    val paused = if (player.isPaused) "일시 정지 · " else ""
    if (player.isCountingIn) return paused + "카운트…"
    if (player.isEnding) return paused + "엔딩"
    val bar = player.currentBar ?: return if (player.isPlaying) "$paused…" else "정지"
    return "$paused${song.sectionName(bar)} · ${bar}마디"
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
