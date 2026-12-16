package app.kampala.accomp

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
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
        setContent {
            MaterialTheme { Surface(Modifier.fillMaxSize()) { MainScreen(player, prefs, initial, resumed.intValue) } }
        }
        if (initial != null && intent.getBooleanExtra("play", false)) {
            window.decorView.postDelayed({
                player.dynamics = Dynamics.entries[intent.getIntExtra("dynamics", 2)]
                player.countIn = intent.getBooleanExtra("countIn", true)
                player.applyLive()
                player.play()
            }, 500)
        }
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
