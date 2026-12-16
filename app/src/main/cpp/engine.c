// 소리 엔진. 설명은 engine.h
#include "engine.h"
#include "reverb.h"
#include <fluidsynth.h>
#include <sfizz.h>
#include <sched.h>
#include <stdio.h>
#include <math.h>
#include <stdatomic.h>
#include <stdlib.h>
#include <string.h>
#include <errno.h>
#include <fcntl.h>
#include <sys/stat.h>
#include <unistd.h>

#define QSIZE 16384            // 예약 사건 고리(2의 거듭제곱)
#define BLOCK 256              // 한 번에 렌더하는 최대 샘플
#define MAX_SF 16

typedef struct { double frame; int channel, status, d1, d2; } Ev;

struct Engine {
    double rate;
    fluid_settings_t *bs, *cs;
    fluid_synth_t *band, *click;
    // 단일 생산자(예약 스레드) → 단일 소비자(오디오 스레드)
    Ev q[QSIZE];
    _Atomic unsigned head, tail;
    _Atomic int silence_req;
    _Atomic unsigned silence_upto; // 정지 요청 때까지 예약된 사건만 버림(바로 다음 재생의 사건은 살림)
    _Atomic int loading;        // 음원을 읽는 중이면 렌더는 무음(합성기 잠금을 기다리지 않음)
    _Atomic double frame;       // 렌더한 샘플 수
    float gain[ENG_PARTS];      // 선형 크기(악기)
    _Atomic float volume[ENG_PARTS]; // 사용자 크기(0~1)
    int on[ENG_PARTS];
    char *paths[MAX_SF]; int ids[MAX_SF]; int nsf;
    char *click_path; int click_id;
    _Atomic(sfizz_synth_t *) sfz[ENG_PARTS]; // 있으면 그 채널은 FluidSynth 대신 sfizz
    char *sfz_path[ENG_PARTS];
    _Atomic int rendering;      // 오디오 스레드가 렌더 중(바꾼 sfizz를 풀기 전에 기다림)
    int offline;
    Reverb reverb;              // sfz 악기용
    float lim;                  // 리미터 현재 배율
    float lim_release;          // 한 샘플마다 1로 돌아가는 비율
    float buf[ENG_PARTS * 2 + ENG_PARTS * 4 + 2][BLOCK];
    _Atomic float peak[ENG_PARTS + 1];
};

// 맥 소리 경로와 맞춘 값
static const float MASTER = 0.8f;   // 맥 mainMixer outputVolume
static const float DRY = 0.72f;     // 맥 AVAudioUnitReverb wetDryMix 28 → 원음 72%
static const float WET = 1.0f;      // FluidSynth 잔향 출력 배율(귀로 맞춤)
static const float SFZ_WET = 0.67f;  // reverb.h 출력 배율: FluidSynth 잔향과 전체 크기(RMS)가 같아지는 값(윈도우 앱에서 맞춤)
static const float LIMIT = 1.0f;    // 맥 피크 리미터: 1.0을 넘는 순간만 누름

// 음원 파일 읽기(FluidSynth 기본 대신). "fd:N"은 앱이 이미 연 파일 번호를 그대로 씀(안드로이드에서 사용자가 고른 폴더의 파일:
// /proc/self/fd/N 경로로 다시 열면 큰 sf2의 샘플을 나중에 읽을 때 권한에 막혀 무음). 그 밖은 경로를 연다.
// 위치 지정 읽기(pread)라 같은 파일을 여러 곳에서 읽어도 섞이지 않는다
typedef struct { int fd, own; long long pos, size; } SfFile;

static void *sf_open(const char *name) {
    int fd, own = 0;
    if (strncmp(name, "fd:", 3) == 0) fd = atoi(name + 3);
    else { fd = open(name, O_RDONLY | O_CLOEXEC); own = 1; }
    if (fd < 0) return NULL;
    struct stat st;
    if (fstat(fd, &st) != 0) { if (own) close(fd); return NULL; }
    SfFile *f = calloc(1, sizeof *f);
    f->fd = fd; f->own = own; f->size = st.st_size;
    return f;
}

static int sf_read(void *buf, fluid_long_long_t count, void *h) {
    SfFile *f = h;
    char *p = buf;
    long long left = count;
    while (left > 0) {
        ssize_t n = pread(f->fd, p, (size_t)left, (off_t)f->pos);
        if (n < 0 && errno == EINTR) continue;
        if (n <= 0) return FLUID_FAILED;
        p += n; left -= n; f->pos += n;
    }
    return FLUID_OK;
}

static int sf_seek(void *h, fluid_long_long_t off, int origin) {
    SfFile *f = h;
    long long to = origin == SEEK_SET ? off : origin == SEEK_CUR ? f->pos + off : f->size + off;
    if (to < 0 || to > f->size) return FLUID_FAILED;
    f->pos = to;
    return FLUID_OK;
}

static fluid_long_long_t sf_tell(void *h) { return ((SfFile *)h)->pos; }

static int sf_close(void *h) {
    SfFile *f = h;
    if (f->own) close(f->fd);
    free(f);
    return FLUID_OK;
}

static void add_loader(fluid_synth_t *s, fluid_settings_t *st) {
    fluid_sfloader_t *l = new_fluid_defsfloader(st);
    fluid_sfloader_set_callbacks(l, sf_open, sf_read, sf_seek, sf_tell, sf_close);
    fluid_synth_add_sfloader(s, l);
}

static fluid_settings_t *base_settings(double rate, int groups, int reverb) {
    fluid_settings_t *s = new_fluid_settings();
    fluid_settings_setnum(s, "synth.sample-rate", rate);
    fluid_settings_setint(s, "synth.audio-groups", groups);
    fluid_settings_setint(s, "synth.audio-channels", groups);
    fluid_settings_setint(s, "synth.effects-groups", groups);
    fluid_settings_setint(s, "synth.chorus.active", 0);
    fluid_settings_setint(s, "synth.reverb.active", reverb);
    fluid_settings_setint(s, "synth.polyphony", 256);
    fluid_settings_setint(s, "synth.dynamic-sample-loading", 1); // 큰 sf2(TOH 440MB)는 고른 악기 샘플만 메모리에
    fluid_settings_setnum(s, "synth.gain", 1.0);
    return s;
}

Engine *eng_create(double rate) {
    Engine *e = calloc(1, sizeof *e);
    e->rate = rate;
    e->bs = base_settings(rate, ENG_PARTS, 1);
    e->cs = base_settings(rate, 1, 0);
    e->band = new_fluid_synth(e->bs);
    e->click = new_fluid_synth(e->cs);
    add_loader(e->band, e->bs);
    add_loader(e->click, e->cs);
    // 홀 잔향(맥 mediumHall 근사)
    fluid_synth_set_reverb_group_roomsize(e->band, -1, 0.7);
    fluid_synth_set_reverb_group_damp(e->band, -1, 0.4);
    fluid_synth_set_reverb_group_width(e->band, -1, 1.0);
    fluid_synth_set_reverb_group_level(e->band, -1, 0.9);
    fluid_synth_set_channel_type(e->band, 4, CHANNEL_TYPE_DRUM);
    fluid_synth_set_channel_type(e->click, 0, CHANNEL_TYPE_DRUM);
    for (int i = 0; i < ENG_PARTS; i++) { e->gain[i] = 1; atomic_store(&e->volume[i], 1.0f); }
    e->click_id = -1;
    rv_init(&e->reverb, rate);
    e->lim = 1;
    e->lim_release = 1 - expf(-1.0f / (0.024f * (float)rate)); // 맥 PeakLimiter 기본 decay 24ms
    return e;
}

void eng_destroy(Engine *e) {
    if (!e) return;
    delete_fluid_synth(e->band); delete_fluid_synth(e->click);
    delete_fluid_settings(e->bs); delete_fluid_settings(e->cs);
    for (int i = 0; i < e->nsf; i++) free(e->paths[i]);
    free(e->click_path);
    for (int i = 0; i < ENG_PARTS; i++) { if (e->sfz[i]) sfizz_free(e->sfz[i]); free(e->sfz_path[i]); }
    rv_free(&e->reverb);
    free(e);
}

int eng_load_sf2(Engine *e, const char *path) {
    for (int i = 0; i < e->nsf; i++) if (strcmp(e->paths[i], path) == 0) return e->ids[i];
    if (e->nsf == MAX_SF) return -1;
    atomic_store(&e->loading, 1);
    int id = fluid_synth_sfload(e->band, path, 0);
    atomic_store(&e->loading, 0);
    if (id == FLUID_FAILED) return -1;
    e->paths[e->nsf] = strdup(path); e->ids[e->nsf] = id; e->nsf++;
    return id;
}

int eng_load_click_sf2(Engine *e, const char *path) {
    if (e->click_path && strcmp(e->click_path, path) == 0) return e->click_id;
    atomic_store(&e->loading, 1);
    int id = fluid_synth_sfload(e->click, path, 0);
    if (id != FLUID_FAILED) {
        fluid_synth_program_select(e->click, 0, id, 128, 0);
        fluid_synth_cc(e->click, 0, 7, 127);
    }
    atomic_store(&e->loading, 0);
    if (id == FLUID_FAILED) return -1;
    free(e->click_path); e->click_path = strdup(path); e->click_id = id;
    return id;
}

static void set_sfz(Engine *e, int ch, sfizz_synth_t *s, const char *path) {
    sfizz_synth_t *old = atomic_exchange(&e->sfz[ch], s);
    char *p = path ? strdup(path) : NULL;
    free(e->sfz_path[ch]); e->sfz_path[ch] = p;
    if (!old) return;
    while (atomic_load(&e->rendering)) sched_yield(); // 이번 렌더까지만 old를 쓸 수 있음
    sfizz_free(old);
}

static char *read_text(const char *path) {
    FILE *f = fopen(path, "rb");
    if (!f) return NULL;
    size_t n = 0, cap = 1 << 16, r;
    char *t = malloc(cap + 1);
    while ((r = fread(t + n, 1, cap - n, f)) > 0) { n += r; if (n == cap) t = realloc(t, (cap *= 2) + 1); }
    fclose(f);
    t[n] = 0;
    return t;
}

void eng_set_offline(Engine *e) { e->offline = 1; }

int eng_select_sfz(Engine *e, int ch, const char *path, float gain_db) {
    if (ch < 0 || ch >= ENG_PARTS) return -1;
    if (!e->sfz_path[ch] || strcmp(e->sfz_path[ch], path) != 0) {
        char *text = read_text(path); // 파일 번호로 읽는 경로(sfz_files.c)도 되게 글은 여기서 읽음
        if (!text) return -1;
        sfizz_synth_t *s = sfizz_create_synth();
        sfizz_set_sample_rate(s, (float)e->rate);
        sfizz_set_samples_per_block(s, BLOCK);
        sfizz_set_num_voices(s, 128);
        if (e->offline) sfizz_enable_freewheeling(s);
        int ok = sfizz_load_string(s, path, text) && sfizz_get_num_preloaded_samples(s) > 0;
        free(text);
        if (!ok) { sfizz_free(s); return -1; }
        fluid_synth_all_sounds_off(e->band, ch); // sf2로 울리던 음
        set_sfz(e, ch, s, path);
    }
    e->gain[ch] = powf(10.0f, gain_db / 20.0f);
    e->on[ch] = 1;
    return 0;
}

int eng_select(Engine *e, int ch, int sfid, int program, int drum, float gain_db) {
    if (ch < 0 || ch >= ENG_PARTS) return -1;
    atomic_store(&e->loading, 1);
    set_sfz(e, ch, NULL, NULL);
    fluid_synth_all_sounds_off(e->band, ch);
    int r = 0;
    if (sfid < 0) e->on[ch] = 0;
    else {
        r = fluid_synth_program_select(e->band, ch, sfid, drum ? 128 : 0, program);
        e->on[ch] = r == FLUID_OK;
        fluid_synth_cc(e->band, ch, 7, 127);  // 크기는 gain으로(샘플 뒤에서 곱함)
        fluid_synth_cc(e->band, ch, 91, 127); // 잔향 보냄 최대(잔향 양은 WET·reverb level로)
    }
    e->gain[ch] = powf(10.0f, gain_db / 20.0f);
    atomic_store(&e->loading, 0);
    return r == FLUID_OK ? 0 : -1;
}

void eng_set_volume(Engine *e, int ch, float scale) {
    if (ch >= 0 && ch < ENG_PARTS) atomic_store(&e->volume[ch], scale);
}

void eng_push(Engine *e, double frame, int channel, int status, int d1, int d2) {
    unsigned t = atomic_load_explicit(&e->tail, memory_order_relaxed);
    unsigned h = atomic_load_explicit(&e->head, memory_order_acquire);
    if (t - h >= QSIZE) return; // 가득 참: 버림(150ms 앞만 보내므로 일어나지 않아야 함)
    e->q[t & (QSIZE - 1)] = (Ev){frame, channel, status, d1, d2};
    atomic_store_explicit(&e->tail, t + 1, memory_order_release);
}

// eng_push와 같은 스레드에서 부른다
void eng_silence(Engine *e) {
    atomic_store(&e->silence_upto, atomic_load_explicit(&e->tail, memory_order_relaxed));
    atomic_store(&e->silence_req, 1);
}

double eng_frame(Engine *e) { return atomic_load(&e->frame); }

static void apply(Engine *e, const Ev *v) {
    fluid_synth_t *s = v->channel == ENG_CLICK ? e->click : e->band;
    int ch = v->channel == ENG_CLICK ? 0 : v->channel;
    if (v->channel != ENG_CLICK && !e->on[ch]) return;
    sfizz_synth_t *z = v->channel == ENG_CLICK ? NULL : atomic_load(&e->sfz[ch]);
    if (z) {
        int kind = v->status & 0xF0;
        if (kind == 0x90 && v->d2 > 0) sfizz_send_note_on(z, 0, v->d1, v->d2);
        else if (kind == 0x90 || kind == 0x80) sfizz_send_note_off(z, 0, v->d1, 0);
        else if (kind == 0xB0) sfizz_send_cc(z, 0, v->d1, v->d2);
        return;
    }
    switch (v->status & 0xF0) {
        case 0x90: if (v->d2 > 0) { fluid_synth_noteon(s, ch, v->d1, v->d2); break; } // fallthrough: 세기 0은 뗌
        case 0x80: fluid_synth_noteoff(s, ch, v->d1); break;
        case 0xB0: fluid_synth_cc(s, ch, v->d1, v->d2); break;
    }
}

static void peak_max(_Atomic float *p, float v) {
    float old = atomic_load_explicit(p, memory_order_relaxed);
    while (v > old && !atomic_compare_exchange_weak(p, &old, v)) {}
}

// [0, n) 샘플을 합성해 out(interleaved)에 씀
static void synth_block(Engine *e, float *out, int n) {
    float *dry[ENG_PARTS * 2], *fx[ENG_PARTS * 4], *cl[2];
    for (int i = 0; i < ENG_PARTS * 2; i++) { dry[i] = e->buf[i]; memset(dry[i], 0, n * sizeof(float)); }
    for (int i = 0; i < ENG_PARTS * 4; i++) { fx[i] = e->buf[ENG_PARTS * 2 + i]; memset(fx[i], 0, n * sizeof(float)); }
    for (int i = 0; i < 2; i++) { cl[i] = e->buf[ENG_PARTS * 6 + i]; memset(cl[i], 0, n * sizeof(float)); }
    fluid_synth_process(e->band, n, ENG_PARTS * 4, fx, ENG_PARTS * 2, dry);
    fluid_synth_process(e->click, n, 0, NULL, 2, cl);
    int isSfz[ENG_PARTS];
    for (int c = 0; c < ENG_PARTS; c++) {
        sfizz_synth_t *z = atomic_load(&e->sfz[c]);
        if ((isSfz[c] = z != NULL)) sfizz_render_block(z, &dry[2 * c], 2, n);
    }
    float g[ENG_PARTS], pk[ENG_PARTS] = {0};
    for (int c = 0; c < ENG_PARTS; c++) g[c] = e->gain[c] * atomic_load_explicit(&e->volume[c], memory_order_relaxed);
    float total = 0;
    for (int k = 0; k < n; k++) {
        float L = 0, R = 0, send = 0;
        for (int c = 0; c < ENG_PARTS; c++) {
            float dl = dry[2 * c][k] * g[c], dr = dry[2 * c + 1][k] * g[c];
            float a = fabsf(dl) > fabsf(dr) ? fabsf(dl) : fabsf(dr);
            if (a > pk[c]) pk[c] = a;
            L += DRY * dl + WET * g[c] * fx[4 * c][k];
            R += DRY * dr + WET * g[c] * fx[4 * c + 1][k];
            if (isSfz[c]) send += dl + dr;
        }
        L += SFZ_WET * rv_side(&e->reverb, 0, send * 0.015f);
        R += SFZ_WET * rv_side(&e->reverb, 1, send * 0.015f);
        // 피크 리미터: 넘는 순간 바로 누르고 24ms에 걸쳐 돌아옴
        float a = fabsf(L) > fabsf(R) ? fabsf(L) : fabsf(R);
        float target = a > LIMIT ? LIMIT / a : 1.0f;
        if (target < e->lim) e->lim = target; else e->lim += (1.0f - e->lim) * e->lim_release;
        L = (L * e->lim + cl[0][k]) * MASTER;
        R = (R * e->lim + cl[1][k]) * MASTER;
        out[2 * k] = L; out[2 * k + 1] = R;
        float m = fabsf(L) > fabsf(R) ? fabsf(L) : fabsf(R);
        if (m > total) total = m;
    }
    for (int c = 0; c < ENG_PARTS; c++) peak_max(&e->peak[c], pk[c]);
    peak_max(&e->peak[ENG_PARTS], total);
}

static void render(Engine *e, float *out, int frames) {
    if (atomic_load(&e->loading)) { memset(out, 0, frames * 2 * sizeof(float)); return; }
    double now = atomic_load_explicit(&e->frame, memory_order_relaxed);
    if (atomic_exchange(&e->silence_req, 0)) {
        atomic_store(&e->head, atomic_load(&e->silence_upto)); // 정지 전 예약 버림
        for (int c = 0; c < ENG_PARTS; c++) {
            fluid_synth_all_sounds_off(e->band, c);
            sfizz_synth_t *z = atomic_load(&e->sfz[c]);
            if (z) sfizz_all_sound_off(z);
        }
        fluid_synth_all_sounds_off(e->click, 0);
    }
    int pos = 0;
    while (pos < frames) {
        // 지금 시각까지 온 사건을 적용
        unsigned h = atomic_load_explicit(&e->head, memory_order_relaxed);
        unsigned t = atomic_load_explicit(&e->tail, memory_order_acquire);
        double next = now + frames;
        while (h != t) {
            Ev *v = &e->q[h & (QSIZE - 1)];
            if (v->frame > now + pos) { next = v->frame; break; }
            apply(e, v);
            h++;
        }
        atomic_store_explicit(&e->head, h, memory_order_release);
        int until = (int)ceil(next - now);
        if (until > frames) until = frames;
        if (until <= pos) until = pos + 1;
        if (until - pos > BLOCK) until = pos + BLOCK;
        synth_block(e, out + 2 * pos, until - pos);
        pos = until;
    }
    atomic_store_explicit(&e->frame, now + frames, memory_order_relaxed);
}

void eng_render(Engine *e, float *out, int frames) {
    atomic_store(&e->rendering, 1);
    render(e, out, frames);
    atomic_store(&e->rendering, 0);
}

void eng_take_peaks(Engine *e, float *peaks) {
    for (int i = 0; i <= ENG_PARTS; i++) peaks[i] = atomic_exchange(&e->peak[i], 0.0f);
}
