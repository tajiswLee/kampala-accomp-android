package app.kampala.accomp

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import app.kampala.accomp.core.Dynamics

/** A1 자리표시 화면. 재생(A2)·악보 화면(A3)은 다음 단계에서. */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme { Text("kampala-반주앱 (안드로이드 A1) · 반주법 ${Dynamics.entries.size}단계 준비됨") }
        }
    }
}
