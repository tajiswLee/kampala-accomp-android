package app.kampala.accomp.ui

import android.content.SharedPreferences
import app.kampala.accomp.core.Dynamics
import org.json.JSONObject

/** 앱 설정 한 벌(맥 AppSettings와 같은 항목). "설정 초기화"는 factory, "현재 설정 저장/불러오기"는 한 벌을 기기에 둠 */
data class AppSettings(
    val lead: String, val piano: String, val bass: String, val pad: String, val drums: String,
    val dynamics: Int, val melodyOn: Boolean, val melodyVolume: Double, val countIn: Boolean,
    val atPhraseEnd: Boolean, val scoreOpacity: Double,
    /** 마디 칸 모양(12/12 추가, BoxStyle 이름). 예전에 저장한 설정에는 없음 */
    val boxStyle: String? = null,
) {
    fun toJson(): String = JSONObject().apply {
        put("lead", lead); put("piano", piano); put("bass", bass); put("pad", pad); put("drums", drums)
        put("dynamics", dynamics); put("melodyOn", melodyOn); put("melodyVolume", melodyVolume); put("countIn", countIn)
        put("atPhraseEnd", atPhraseEnd); put("scoreOpacity", scoreOpacity); boxStyle?.let { put("boxStyle", it) }
    }.toString()

    companion object {
        /** 초기값(사용자 지정 11/28, 맥과 같음): 가이드 멜로디 피아노(YDP), 반주법 풀, 가이드 멜로디·카운트인 켬 */
        val factory = AppSettings(
            lead = "피아노 (YDP 그랜드)", piano = "Salamander 그랜드 (sfz)", bass = "핑거 베이스 (GeneralUser)",
            pad = "느린 스트링 (MuseScore)", drums = "스탠다드 (GeneralUser)",
            dynamics = Dynamics.FULL.ordinal, melodyOn = true, melodyVolume = 1.0, countIn = true, atPhraseEnd = false, scoreOpacity = 0.6,
            boxStyle = "THIN")

        fun fromJson(s: String): AppSettings? = runCatching {
            val o = JSONObject(s)
            AppSettings(o.getString("lead"), o.getString("piano"), o.getString("bass"), o.getString("pad"), o.getString("drums"),
                o.getInt("dynamics"), o.getBoolean("melodyOn"), o.getDouble("melodyVolume"), o.getBoolean("countIn"),
                o.getBoolean("atPhraseEnd"), o.getDouble("scoreOpacity"), o.optString("boxStyle").ifEmpty { null })
        }.getOrNull()
    }
}

/** 맥 @AppStorage에 해당하는 값들 */
class Prefs(private val p: SharedPreferences) {
    var scoreOpacity: Double
        get() = p.getFloat("scoreOpacity", 0.6f).toDouble(); set(v) = p.edit().putFloat("scoreOpacity", v.toFloat()).apply()
    var melodyVolume: Double
        get() = p.getFloat("melodyVolume", 1f).toDouble(); set(v) = p.edit().putFloat("melodyVolume", v.toFloat()).apply()
    fun sound(key: String, default: String): String = p.getString("sound.$key", default)!!
    /** 새 기본 건반(Salamander, 12/16)으로 한 번 바꿨는지 */
    var pianoDefaultMoved: Boolean
        get() = p.getBoolean("pianoDefaultMoved", false); set(v) = p.edit().putBoolean("pianoDefaultMoved", v).apply()
    fun setSound(key: String, name: String) = p.edit().putString("sound.$key", name).apply()
    var saved: String?
        get() = p.getString("savedSettings", null); set(v) = p.edit().putString("savedSettings", v).apply()
    /** 악기 라이브러리로 고른 폴더(없으면 앱 내부 기본 폴더) */
    var soundFolder: String?
        get() = p.getString("soundFolder", null); set(v) = p.edit().putString("soundFolder", v).apply()
    /** 악보 마디 칸 모양(맥 boxStyle, 기본 얇은 선) */
    var boxStyle: BoxStyle
        get() = BoxStyle.of(p.getString("boxStyle", null)) ?: BoxStyle.THIN; set(v) = p.edit().putString("boxStyle", v.name).apply()
    var songFolder: String?
        get() = p.getString("songFolder", null); set(v) = p.edit().putString("songFolder", v).apply()
}
