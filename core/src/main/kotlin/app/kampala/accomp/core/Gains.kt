package app.kampala.accomp.core

// 악기 메뉴별 크기(dB). tools/measure/calibrate.py가 맥에서 FluidSynth로 재서 쓴 값(손으로 고치지 말 것). 순서는 Sounds의 각 목록
internal object Gains {
    val piano = floatArrayOf(-0.4f, -6.4f, -4.2f, 0.5f, -4.9f, 8.1f, -10.9f, -12.8f, -15.7f, -4.0f, -4.5f, -4.8f)
    val pad = floatArrayOf(-5.8f, -4.0f, -9.4f, -8.1f, -14.1f, -10.5f, -11.4f, -9.4f, -19.5f, -14.3f, -20.6f, 0.0f)
    val lead = floatArrayOf(0.3f, -8.2f, -1.8f, 3.3f, -9.8f, 0.5f, 3.9f)
    val bass = floatArrayOf(0.8f, 1.3f, 1.0f, 1.1f, -2.1f, -11.0f, -11.0f, 0.0f)
    val drums = floatArrayOf(-1.7f, -2.1f, -1.1f, 1.4f, -4.3f, -7.6f, -15.7f, -13.0f, 0.0f)
}
