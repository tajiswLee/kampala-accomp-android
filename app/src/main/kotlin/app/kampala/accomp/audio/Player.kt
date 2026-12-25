package app.kampala.accomp.audio

import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.kampala.accomp.core.Conductor
import app.kampala.accomp.core.Dynamics
import app.kampala.accomp.core.NoteEvent
import app.kampala.accomp.core.Scheduler
import app.kampala.accomp.core.Song
import app.kampala.accomp.core.SoundChoice
import app.kampala.accomp.core.Sounds
import java.io.File

/**
 * 맥 Player와 같은 역할·이름. 곡을 마디 단위로 꺼내 음을 만들고(Scheduler), 150ms 앞서서만 샘플 단위로 예약해 재생한다.
 * 화면이 보는 값(isPlaying·currentBar 등)은 Compose 상태라 바뀌면 화면이 다시 그려진다.
 * @param builtIn 앱에 든 GeneralUser-GS.sf2 경로, @param library 악기 라이브러리 폴더
 */
class Player(private val builtIn: File, library: SoundLibrary, initialSounds: Map<NoteEvent.Part, SoundChoice> = Sounds.defaults) {
    var isPlaying by mutableStateOf(false); private set
    /** 일시 정지 중(isPlaying은 그대로 true). resume()하면 멈춘 박에서 이어 감 */
    var isPaused by mutableStateOf(false); private set
    /** 지금 소리 나는 마디 번호(1부터), 정지 중이면 null */
    var currentBar by mutableStateOf<Int?>(null); private set
    var isCountingIn by mutableStateOf(false); private set
    var isEnding by mutableStateOf(false); private set
    /** 길게 눌러 고른 시작 지점의 마디(녹색 표시). 그 마디가 연주되기 시작하면 null */
    var cueBar by mutableStateOf<Int?>(null); private set
    /** 예약된 이동(화면 표시용): 목적지 마디, 프레이즈 끝에서인지, 이동 뒤 이어질 구간 */
    data class PendingJump(val bar: Int, val atPhraseEnd: Boolean, val after: String, val cue: Boolean = false)
    var pending by mutableStateOf<PendingJump?>(null); private set
    /** 엔딩 요청됨("이 마디를 마치고 엔딩") */
    var endingRequested by mutableStateOf(false); private set
    /** 연주 중에 올린 조(반음). 이번 연주에만 쓰고 곡 파일에는 저장하지 않음 */
    var liveShift by mutableStateOf(0); private set
    /** 올리기로 예약한 반음 수. 다음 구간에 들어가거나 이동할 때 적용 */
    var pendingShift by mutableStateOf(0); private set
    /** 측정: 지난 0.5초 악기별·전체 최대값 */
    var peaks by mutableStateOf(FloatArray(6)); private set

    var switchAtPhraseEnd by mutableStateOf(false)
    var loop by mutableStateOf(false)
    var dynamics by mutableStateOf(Dynamics.FULL)
    var countIn by mutableStateOf(true)
    var introOn by mutableStateOf(false)
    var tempo by mutableStateOf(72.0)
    var transpose by mutableStateOf(0)
    /** 가이드 멜로디 켜기(앱 전체 설정). 끄면 울리던 멜로디 음을 바로 끔 */
    var melodyOn by mutableStateOf(true)
    var melodyVolume by mutableStateOf(1f)
    var melodyOnly by mutableStateOf(false)

    var song: Song? = null; private set
    /** 악기 라이브러리(화면 표시용으로 Compose 상태) */
    var library by mutableStateOf(library); private set
    val sounds = initialSounds.toMutableMap()

    private val engine = NativeEngine()
    private val rate = engine.sampleRate.toDouble()
    private val thread = HandlerThread("accomp-tick").apply { start() }
    private val worker = Handler(thread.looper)
    private val main = Handler(Looper.getMainLooper())
    private var scheduler: Scheduler? = null   // worker 스레드에서만 만짐
    private var lastPeakFrame = 0.0
    private var paused = false                 // worker 스레드에서만 만짐
    private val ticker = Runnable { tick() }
    private var run = 0                        // 연주 번호(메인 스레드). 앞 연주가 늦게 보낸 화면 값을 버리려고

    init {
        worker.post {
            engine.loadClickSf2(builtIn.path)
            reloadSoundsNow()
        }
    }

    /** 파일이 없으면 false(기본 음원은 항상 true) */
    fun available(c: SoundChoice) = c.file?.let { library.has(it) } ?: true

    /** 악기 음원 바꾸기(정지 중에). 파일이 없으면 그 메뉴의 첫 음원(GeneralUser)으로 */
    fun setSound(part: NoteEvent.Part, c: SoundChoice) {
        sounds[part] = c
        worker.post { loadNow(part) }
    }

    /**
     * 폴더를 바꾼 뒤 다섯 악기를 다시 불러옴(파일이 없으면 기본 음원). 정지 중에.
     * 앞 폴더에서 연 파일은 닫지 않는다: 파일 번호가 다시 쓰이면 소리 엔진이 같은 경로를 이미 읽은 음원으로 착각함
     */
    fun useLibrary(lib: SoundLibrary) {
        library = lib
        worker.post { reloadSoundsNow() }
    }

    private fun reloadSoundsNow() { for (p in NoteEvent.Part.entries) loadNow(p) }

    private fun loadNow(part: NoteEvent.Part) {
        val ch = Scheduler.Channel.of(part)
        val want = sounds.getValue(part)
        val c = if (available(want)) want else Sounds.menus.getValue(part)[0]
        if (c.off) { engine.select(ch, -1, 0, false, 0f); return }
        val path = c.file?.let { library.path(it) } ?: builtIn.path
        if (path.endsWith(".sfz", ignoreCase = true)) {
            if (engine.selectSfz(ch, path, c.gain)) { if (part == NoteEvent.Part.MELODY) engine.setVolume(ch, melodyVolume); return }
            val b = Sounds.menus.getValue(part)[0] // 읽지 못하면 기본 음원
            engine.select(ch, engine.loadSf2(builtIn.path), b.program, b.percussion, b.gain)
            return
        }
        val id = engine.loadSf2(path)
        engine.select(ch, id, c.program, c.percussion, c.gain)
        if (part == NoteEvent.Part.MELODY) engine.setVolume(ch, melodyVolume)
    }

    fun load(song: Song) {
        stop()
        this.song = song
        tempo = song.tempo
        transpose = song.transpose
        introOn = song.introOn ?: false
    }

    /** 처음부터(인트로가 켜져 있으면 인트로부터) 재생 */
    fun play() = start(null)

    /** 마디를 누름: 재생 중이면 이동 예약(같은 곳을 다시 누르면 취소), 정지 중이면 그 마디부터 재생 */
    fun tap(bar: Int) {
        if (isPaused) stop() // 일시 정지 중에 누르면 거기부터 새로 시작
        val phrase = switchAtPhraseEnd
        if (isPlaying) onWorker { it.conductor.request(bar, phrase) } else start(bar)
    }

    /** 마디를 0.7초 이상 길게 누름: 곡 파일 cues에 있는 마디만 반응 */
    fun hold(bar: Int): Boolean {
        val song = song ?: return false
        val cue = song.cue(bar) ?: return false
        val from = song.startBeat(cue)
        if (isPaused) stop()
        cueBar = bar
        if (isPlaying) onWorker { it.conductor.request(bar, false, from) } else start(bar, from)
        return true
    }

    /** 구간 번호(0부터)의 첫 마디를 누른 것과 같음 */
    fun tapSection(i: Int) { song?.sections?.getOrNull(i)?.let { tap(it.start) } }
    fun cancelJump() = onWorker { it.conductor.cancel() }
    /** 엔딩: 현재 마디를 마치고 으뜸화음으로 끝냄 */
    fun endSong() = onWorker { it.conductor.requestEnding() }

    /** 연주 순서에서 다음에 나올 다른 구간으로(페달) */
    fun nextSection() {
        val phrase = switchAtPhraseEnd
        onWorker { s -> s.conductor.nextSectionBar?.let { s.conductor.request(it, phrase) } }
    }
    /** 다음 구간부터 반음 수만큼 조를 올림(연주 중에만). 같은 값을 다시 부르면 취소 */
    fun raiseKey(semitones: Int) { if (isPlaying && !isEnding) onWorker { it.raiseKey(semitones) } }

    private fun onWorker(f: (Scheduler) -> Unit) {
        val id = run
        worker.post {
            val s = scheduler ?: return@post
            f(s); s.requestChanged()
            val v = view(s)
            main.post {
                if (run != id) return@post
                show(v)
                cueBar = v.pending?.takeIf { it.cue }?.bar // 다른 곳으로 바꾸거나 취소하면 녹색 해제
            }
        }
    }

    /** 일시 정지. 이미 보낸 음(150ms 앞까지)은 그대로 울리고 그 자리에서 멈춤 */
    fun pause() {
        if (!isPlaying || isPaused) return
        isPaused = true
        val id = run
        worker.post {
            val s = scheduler ?: return@post
            paused = true
            worker.removeCallbacks(ticker)
            for (e in s.pause()) engine.push(e.frame, e.channel, e.status, e.data1, e.data2)
            val label = s.labelAt(s.sentUntil)
            main.post { if (run == id && label != null) showLabel(label) }
        }
    }

    /** 멈춘 박에서 이어 감. 울리던 화음·멜로디는 다시 울림 */
    fun resume() {
        if (!isPlaying || !isPaused) return
        isPaused = false
        val id = run
        worker.post {
            val s = scheduler ?: return@post
            paused = false
            s.resume(engine.frame + START_DELAY * rate)
            tick(id)
        }
    }

    private fun start(bar: Int?, fromBeat: Int? = null) {
        val song = song ?: return
        if (isPlaying) return
        isPlaying = true
        isEnding = false
        val id = ++run
        // 화면 값은 메인 스레드에서 읽어 넘김
        val settings = Settings(loop, countIn, introOn, tempo, dynamics, transpose, melodyOn, melodyOnly, offParts())
        worker.post {
            val now = engine.frame
            scheduler = Scheduler(song, rate, startFrame = now + START_DELAY * rate, fromBar = bar, fromBeat = fromBeat,
                intro = settings.introOn, loop = settings.loop, countIn = settings.countIn, tempo = settings.tempo,
                dynamics = settings.dynamics, transpose = settings.transpose, melodyOn = settings.melodyOn,
                melodyOnly = settings.melodyOnly, off = settings.off)
            paused = false
            tick(id)
        }
    }

    private data class Settings(val loop: Boolean, val countIn: Boolean, val introOn: Boolean, val tempo: Double,
        val dynamics: Dynamics, val transpose: Int, val melodyOn: Boolean, val melodyOnly: Boolean, val off: Set<NoteEvent.Part>)

    private fun offParts() = sounds.filter { (p, c) -> (if (available(c)) c else Sounds.menus.getValue(p)[0]).off }.keys

    /** 재생 중 바뀐 설정을 다음 마디부터 반영(반주법·구간 반복·멜로디·템포). 화면에서 값을 바꾼 뒤 부른다 */
    fun applyLive() {
        val d = dynamics; val l = loop; val m = melodyOn; val mo = melodyOnly; val v = melodyVolume; val t = tempo
        worker.post {
            if (!m && !mo) scheduler?.muteMelody() // 이 마디에 남은 음도 버림
            scheduler?.let { it.dynamics = d; it.conductor.loop = l; it.melodyOn = m; it.melodyOnly = mo; it.tempo = t }
            engine.setVolume(Scheduler.Channel.MELODY, v)
            if (!m && !mo) engine.push(0.0, Scheduler.Channel.MELODY, 0xB0, 123, 0) // 멜로디 끄면 울리던 음을 바로 끔
        }
    }

    fun stop() {
        worker.post {
            scheduler = null
            worker.removeCallbacks(ticker)
            engine.silence()
        }
        run++
        liveShift = 0; pendingShift = 0
        isPlaying = false; isPaused = false; isCountingIn = false; isEnding = false
        currentBar = null; cueBar = null; pending = null; endingRequested = false
    }

    /** 화면에 보일 진행 상태(worker에서 만들어 메인으로 보냄) */
    private data class View(val pending: PendingJump?, val ending: Boolean, val live: Int, val shift: Int)

    private fun view(s: Scheduler): View {
        val c = s.conductor
        return View(c.pending?.let { PendingJump(c.order[it.index], it.atPhraseEnd, c.after(it), it.fromBeat != null) }, c.endingRequested, s.liveShift, s.pendingShift)
    }

    private fun show(v: View) { pending = v.pending; endingRequested = v.ending; liveShift = v.live; pendingShift = v.shift }

    private fun showLabel(label: Int) {
        isCountingIn = label == -1
        if (label > 0 && label == cueBar) cueBar = null
        isEnding = label == 0
        currentBar = if (label > 0) label else null
    }

    private var tickId = 0 // worker: 지금 연주 번호
    private fun tick(id: Int) { tickId = id; worker.removeCallbacks(ticker); tick() }

    // worker 스레드: 10ms마다
    private fun tick() {
        val s = scheduler ?: return
        if (paused) return
        val id = tickId
        val now = engine.frame
        s.catchUp(now) // 기기가 바빠 늦었으면 밀린 음을 한꺼번에 내지 않고 멈춘 만큼 뒤로 밂
        for (e in s.due(now + LOOKAHEAD * rate)) engine.push(e.frame, e.channel, e.status, e.data1, e.data2)
        val label = s.labelAt(now)
        val end = s.endFrame
        val v = view(s)
        val pk = if (now - lastPeakFrame >= rate / 2) { lastPeakFrame = now; engine.takePeaks() } else null
        if (pk != null && app.kampala.accomp.BuildConfig.DEBUG) android.util.Log.i("AccompLevel", "bar=$label piano=%.3f bass=%.3f pad=%.3f melody=%.3f drums=%.3f total=%.3f".format(pk[0], pk[1], pk[2], pk[3], pk[4], pk[5]))
        main.post {
            if (run != id) return@post
            if (label != null) showLabel(label)
            show(v)
            if (pk != null) peaks = pk
        }
        if (end != null && now >= end) { main.post { if (run == id) stop() }; return }
        worker.postDelayed(ticker, 10)
    }

    fun close() {
        stop()
        worker.post { engine.close(); thread.quitSafely() }
    }

    companion object { private const val LOOKAHEAD = 0.15; private const val START_DELAY = 0.1 } // 초
}
