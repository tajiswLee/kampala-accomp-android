package app.kampala.accomp.audio

/** C 소리 엔진(app/src/main/cpp/engine.c + jni.c)과 AAudio 출력. 채널은 Scheduler.Channel */
class NativeEngine(val sampleRate: Int = 48000) {
    private val h: Long = create(sampleRate).also { check(it != 0L) { "오디오 출력을 열 수 없습니다" } }

    fun loadSf2(path: String) = loadSf2(h, path)
    fun loadClickSf2(path: String) = loadClickSf2(h, path)
    fun select(channel: Int, sfid: Int, program: Int, drum: Boolean, gainDb: Float) = select(h, channel, sfid, program, drum, gainDb)
    /** sfz 음원(sfizz). 실패하면 false, 고르던 음원 그대로 */
    fun selectSfz(channel: Int, path: String, gainDb: Float) = selectSfz(h, channel, path, gainDb) == 0
    fun setVolume(channel: Int, v: Float) = setVolume(h, channel, v)
    fun push(frame: Double, channel: Int, status: Int, d1: Int, d2: Int) = push(h, frame, channel, status, d1, d2)
    fun silence() = silence(h)
    val frame: Double get() = frame(h)
    /** 악기 5개(크기 적용, 리미터 전)와 전체 출력의 최대값(지난 호출 이후) */
    fun takePeaks(): FloatArray = FloatArray(6).also { takePeaks(h, it) }
    fun close() = destroy(h)

    private external fun create(rate: Int): Long
    private external fun destroy(h: Long)
    private external fun loadSf2(h: Long, path: String): Int
    private external fun loadClickSf2(h: Long, path: String): Int
    private external fun select(h: Long, ch: Int, sfid: Int, program: Int, drum: Boolean, gainDb: Float): Int
    private external fun selectSfz(h: Long, ch: Int, path: String, gainDb: Float): Int
    private external fun setVolume(h: Long, ch: Int, v: Float)
    private external fun push(h: Long, frame: Double, ch: Int, st: Int, d1: Int, d2: Int)
    private external fun silence(h: Long)
    private external fun frame(h: Long): Double
    private external fun takePeaks(h: Long, out: FloatArray)

    companion object {
        init { System.loadLibrary("accomp") }
        /** 소리 엔진이 path("/sfzfd/…")를 열면 이 파일 번호를 읽게 함(sfz_files.c). 번호는 닫지 말 것 */
        @JvmStatic external fun addSfzFile(path: String, fd: Int)
    }
}
