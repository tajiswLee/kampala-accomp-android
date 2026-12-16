// 잔향(Freeverb: Jezar, 공개 도메인 알고리즘). FluidSynth 잔향은 그 안의 악기에만 걸려서 sfz 악기용으로 따로 둔다.
// 설정은 engine.c의 FluidSynth 잔향과 같음(roomsize 0.7, damp 0.4, width 1). 윈도우 앱 Reverb.cs와 같은 식
#pragma once
#include <math.h>
#include <stdlib.h>

typedef struct { float *buf; int size, i; float store; } RvLine;
typedef struct { RvLine comb[2][8], all[2][4]; } Reverb;

static void rv_init(Reverb *r, double rate) {
    static const int C[8] = {1116, 1188, 1277, 1356, 1422, 1491, 1557, 1617}, A[4] = {556, 441, 341, 225};
    for (int s = 0; s < 2; s++) {
        for (int i = 0; i < 8; i++) { RvLine *l = &r->comb[s][i]; l->size = (int)((C[i] + 23 * s) * rate / 44100); l->buf = calloc(l->size, sizeof(float)); }
        for (int i = 0; i < 4; i++) { RvLine *l = &r->all[s][i]; l->size = (int)((A[i] + 23 * s) * rate / 44100); l->buf = calloc(l->size, sizeof(float)); }
    }
}

static void rv_free(Reverb *r) {
    for (int s = 0; s < 2; s++) {
        for (int i = 0; i < 8; i++) free(r->comb[s][i].buf);
        for (int i = 0; i < 4; i++) free(r->all[s][i].buf);
    }
}

// 잔향만 내보냄(원음 없음). s: 0 왼쪽 1 오른쪽
static float rv_side(Reverb *r, int s, float in) {
    const float feedback = 0.7f * 0.28f + 0.7f, damp = 0.4f * 0.4f;
    float out = 0;
    for (int i = 0; i < 8; i++) {
        RvLine *l = &r->comb[s][i];
        float y = l->buf[l->i];
        l->store = y * (1 - damp) + l->store * damp;
        l->buf[l->i] = in + l->store * feedback;
        if (++l->i >= l->size) l->i = 0;
        out += y;
    }
    for (int i = 0; i < 4; i++) {
        RvLine *l = &r->all[s][i];
        float b = l->buf[l->i], y = b - out;
        l->buf[l->i] = out + b * 0.5f;
        if (++l->i >= l->size) l->i = 0;
        out = y;
    }
    return out;
}
