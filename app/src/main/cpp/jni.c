// 안드로이드 연결: engine.c를 AAudio 출력에 물리고 Kotlin(NativeEngine)에 함수를 내놓는다.
// 출력 장치가 바뀌거나 끊기면(이어폰 연결 등) 새 스트림을 연다(맥 Player의 출력 장치 변경 처리와 같은 역할).
#include "engine.h"
#include "sfz_files.h"
#include <fluidsynth.h>
#include <aaudio/AAudio.h>
#include <android/log.h>
#include <jni.h>
#include <pthread.h>
#include <stdatomic.h>
#include <stdlib.h>

#define TAG "AccompEngine"
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, TAG, __VA_ARGS__)

typedef struct {
    Engine *eng;
    AAudioStream *stream;
    int32_t rate;
    _Atomic int reopening;
} Native;

static aaudio_data_callback_result_t on_data(AAudioStream *s, void *user, void *audio, int32_t frames) {
    (void)s;
    eng_render(((Native *)user)->eng, (float *)audio, frames);
    return AAUDIO_CALLBACK_RESULT_CONTINUE;
}

static int open_stream(Native *n);

static void *reopen(void *arg) {
    Native *n = arg;
    if (n->stream) { AAudioStream_requestStop(n->stream); AAudioStream_close(n->stream); n->stream = NULL; }
    open_stream(n);
    atomic_store(&n->reopening, 0);
    return NULL;
}

static void on_error(AAudioStream *s, void *user, aaudio_result_t err) {
    (void)s;
    Native *n = user;
    LOGE("오디오 스트림 오류 %d, 다시 엶", err);
    if (err == AAUDIO_ERROR_DISCONNECTED && !atomic_exchange(&n->reopening, 1)) {
        pthread_t t; // 오류 콜백 안에서는 스트림을 닫을 수 없어 따로 된 스레드에서
        pthread_create(&t, NULL, reopen, n);
        pthread_detach(t);
    }
}

static int open_stream(Native *n) {
    AAudioStreamBuilder *b;
    if (AAudio_createStreamBuilder(&b) != AAUDIO_OK) return -1;
    AAudioStreamBuilder_setFormat(b, AAUDIO_FORMAT_PCM_FLOAT);
    AAudioStreamBuilder_setChannelCount(b, 2);
    AAudioStreamBuilder_setSampleRate(b, n->rate); // 엔진 시각(샘플 단위)이 출력과 같아야 박이 맞음
    AAudioStreamBuilder_setPerformanceMode(b, AAUDIO_PERFORMANCE_MODE_LOW_LATENCY);
    AAudioStreamBuilder_setUsage(b, AAUDIO_USAGE_MEDIA);
    AAudioStreamBuilder_setContentType(b, AAUDIO_CONTENT_TYPE_MUSIC);
    AAudioStreamBuilder_setDataCallback(b, on_data, n);
    AAudioStreamBuilder_setErrorCallback(b, on_error, n);
    aaudio_result_t r = AAudioStreamBuilder_openStream(b, &n->stream);
    AAudioStreamBuilder_delete(b);
    if (r != AAUDIO_OK) { LOGE("스트림 열기 실패 %d", r); n->stream = NULL; return -1; }
    // 버퍼는 조금 넉넉히(끊김 방지). 예약을 150ms 앞서 하므로 지연은 박에 영향 없음
    AAudioStream_setBufferSizeInFrames(n->stream, AAudioStream_getFramesPerBurst(n->stream) * 4);
    AAudioStream_requestStart(n->stream);
    return 0;
}

#define FN(name) Java_app_kampala_accomp_audio_NativeEngine_##name
#define N ((Native *)(intptr_t)h)

static void on_fluid_log(int level, const char *msg, void *data) {
    __android_log_print(level == FLUID_PANIC || level == FLUID_ERR ? ANDROID_LOG_ERROR : ANDROID_LOG_WARN, "fluidsynth", "%s", msg);
}

JNIEXPORT jlong JNICALL FN(create)(JNIEnv *env, jobject o, jint rate) {
    fluid_set_log_function(FLUID_PANIC, on_fluid_log, NULL);
    fluid_set_log_function(FLUID_ERR, on_fluid_log, NULL);
    fluid_set_log_function(FLUID_WARN, on_fluid_log, NULL);
    Native *n = calloc(1, sizeof *n);
    n->rate = rate;
    n->eng = eng_create(rate);
    if (open_stream(n) != 0) { eng_destroy(n->eng); free(n); return 0; }
    return (jlong)(intptr_t)n;
}

JNIEXPORT void JNICALL FN(destroy)(JNIEnv *env, jobject o, jlong h) {
    if (!h) return;
    if (N->stream) { AAudioStream_requestStop(N->stream); AAudioStream_close(N->stream); }
    eng_destroy(N->eng);
    free(N);
}

static jint with_path(JNIEnv *env, jstring p, Engine *e, int (*f)(Engine *, const char *)) {
    const char *s = (*env)->GetStringUTFChars(env, p, NULL);
    int r = f(e, s);
    (*env)->ReleaseStringUTFChars(env, p, s);
    return r;
}

JNIEXPORT jint JNICALL FN(loadSf2)(JNIEnv *env, jobject o, jlong h, jstring path) { return with_path(env, path, N->eng, eng_load_sf2); }
JNIEXPORT jint JNICALL FN(loadClickSf2)(JNIEnv *env, jobject o, jlong h, jstring path) { return with_path(env, path, N->eng, eng_load_click_sf2); }

JNIEXPORT jint JNICALL FN(select)(JNIEnv *env, jobject o, jlong h, jint ch, jint sfid, jint program, jboolean drum, jfloat gainDb) {
    return eng_select(N->eng, ch, sfid, program, drum, gainDb);
}

JNIEXPORT jint JNICALL FN(selectSfz)(JNIEnv *env, jobject o, jlong h, jint ch, jstring path, jfloat gainDb) {
    const char *s = (*env)->GetStringUTFChars(env, path, NULL);
    int r = eng_select_sfz(N->eng, ch, s, gainDb);
    (*env)->ReleaseStringUTFChars(env, path, s);
    if (r != 0) LOGE("sfz 음원을 읽지 못함");
    return r;
}

JNIEXPORT void JNICALL FN(addSfzFile)(JNIEnv *env, jclass c, jstring path, jint fd) {
    const char *s = (*env)->GetStringUTFChars(env, path, NULL);
    sfz_files_add(s, fd);
    (*env)->ReleaseStringUTFChars(env, path, s);
}

JNIEXPORT void JNICALL FN(setVolume)(JNIEnv *env, jobject o, jlong h, jint ch, jfloat v) { eng_set_volume(N->eng, ch, v); }

JNIEXPORT void JNICALL FN(push)(JNIEnv *env, jobject o, jlong h, jdouble frame, jint ch, jint st, jint d1, jint d2) {
    eng_push(N->eng, frame, ch, st, d1, d2);
}

JNIEXPORT void JNICALL FN(silence)(JNIEnv *env, jobject o, jlong h) { eng_silence(N->eng); }
JNIEXPORT jdouble JNICALL FN(frame)(JNIEnv *env, jobject o, jlong h) { return eng_frame(N->eng); }

JNIEXPORT void JNICALL FN(takePeaks)(JNIEnv *env, jobject o, jlong h, jfloatArray out) {
    float p[ENG_PARTS + 1];
    eng_take_peaks(N->eng, p);
    (*env)->SetFloatArrayRegion(env, out, 0, ENG_PARTS + 1, p);
}
