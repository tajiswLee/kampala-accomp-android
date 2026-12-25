package app.kampala.accomp

import android.content.Context
import android.os.Bundle
import android.view.KeyEvent
import android.view.MotionEvent
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.compose.ui.platform.ComposeView
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.runtime.mutableIntStateOf
import app.kampala.accomp.audio.Player
import app.kampala.accomp.core.Dynamics
import app.kampala.accomp.ui.FileSong
import app.kampala.accomp.ui.MainScreen
import app.kampala.accomp.ui.Prefs
import app.kampala.accomp.ui.soundChoices
import app.kampala.accomp.ui.moveDefaultPiano
import app.kampala.accomp.ui.soundLibrary
import app.kampala.accomp.audio.DirLibrary
import java.io.File

class MainActivity : ComponentActivity() {
    private lateinit var player: Player
    /** 앱으로 돌아올 때마다 1씩: 곡 목록을 다시 읽게 함 */
    private val resumed = mutableIntStateOf(0)
    /** 단축키·페달. 화면의 초점이 어디 있든 듣게 창에서 직접 받음(대화 상자는 다른 창이라 빠짐). 처리했으면 true */
    var onKey: ((KeyEvent) -> Boolean)? = null
    private val taken = HashSet<Int>() // 눌림을 처리한 키: 뗌도 다른 버튼으로 넘어가지 않게

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val builtIn = File(filesDir, "GeneralUser-GS.sf2")
        if (!builtIn.exists() || builtIn.length() == 0L) {
            assets.open("GeneralUser-GS.sf2").use { i -> builtIn.outputStream().use { i.copyTo(it) } }
        }
        val prefs = Prefs(getSharedPreferences("accomp", Context.MODE_PRIVATE))
        // 악기 라이브러리: 사용자가 고른 폴더(없으면 앱 내부 기본 폴더). banks는 시험용(adb로 폴더 경로 지정)
        val test = BuildConfig.DEBUG // 시험용 실행 인자(banks·song·play)는 디버그 빌드에서만
        val library = intent.getStringExtra("banks")?.takeIf { test }?.let { DirLibrary(File(it)) } ?: soundLibrary(this, prefs)
        moveDefaultPiano(prefs, library)
        player = Player(builtIn, library, soundChoices(prefs))
        // 시험용: adb shell am start -n app.kampala.accomp/.MainActivity --es song <곡.json 경로(그림은 같은 폴더)> [--ez play true] [--ei dynamics 0~2] [--ez countIn false]
        val initial = intent.getStringExtra("song")?.takeIf { test }?.let { FileSong(File(it)) }
        setContentView(KeyFrame().apply {
            addView(ComposeView(context).apply {
                setContent { MaterialTheme { Surface(Modifier.fillMaxSize()) { MainScreen(player, prefs, initial, resumed.intValue) } } }
            })
            requestFocus()
        })
        if (initial != null && intent.getBooleanExtra("play", false)) {
            window.decorView.postDelayed({
                player.dynamics = Dynamics.entries[intent.getIntExtra("dynamics", 2)]
                player.countIn = intent.getBooleanExtra("countIn", true)
                player.applyLive()
                player.play()
            }, 500)
        }
    }

    private fun takeKey(e: KeyEvent): Boolean {
        if (e.action == KeyEvent.ACTION_DOWN && onKey?.invoke(e) == true) { taken += e.keyCode; return true }
        return e.action == KeyEvent.ACTION_UP && taken.remove(e.keyCode)
    }

    override fun dispatchKeyEvent(e: KeyEvent) = takeKey(e) || super.dispatchKeyEvent(e)

    /**
     * 화면을 손으로 누른 뒤 처음 온 스페이스·화살표·Page 키는 안드로이드가 "터치 모드 끝내기"에만 쓰고 앱에 주지 않음(페달 첫 번이 안 먹음).
     * 그 처리보다 먼저 오는 PreIme 단계에서 받으려고 화면을 감싸는 뷰. 초점이 이 안에 있어야 불리므로 초점을 늘 갖고 있게 함
     */
    private inner class KeyFrame : FrameLayout(this) {
        init { isFocusable = true; isFocusableInTouchMode = true; defaultFocusHighlightEnabled = false }
        override fun dispatchKeyEventPreIme(e: KeyEvent) = takeKey(e) || super.dispatchKeyEventPreIme(e)
        override fun dispatchTouchEvent(e: MotionEvent): Boolean {
            if (e.actionMasked == MotionEvent.ACTION_UP) post { if (findFocus() == null) requestFocus() }
            return super.dispatchTouchEvent(e)
        }
        override fun onWindowFocusChanged(has: Boolean) { super.onWindowFocusChanged(has); if (has && findFocus() == null) requestFocus() }
    }

    override fun onResume() {
        super.onResume()
        resumed.intValue++
    }

    override fun onDestroy() {
        player.close()
        super.onDestroy()
    }
}
