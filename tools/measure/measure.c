// 맥에서 안드로이드 소리 엔진(app/src/main/cpp/engine.c)을 그대로 돌려 크기를 잰다(오프라인, 소리 안 남).
// 사용: measure 설정파일 사건파일 초 [출력.wav]
//   설정파일 줄: 채널 sf2경로 프로그램 타악기(0/1) 크기dB   (경로가 - 이면 그 악기 끔), "click 경로"
// 맥 band 측정과 같은 방식: 0.5초마다 악기별 최대값, 첫 구간을 뺀 평균. 전체 출력 최대도 출력
#include "../../app/src/main/cpp/engine.h"
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
int main(int argc, char **argv) {
    const double rate = 48000;
    Engine *e = eng_create(rate);
    eng_set_offline(e);
    FILE *cf = fopen(argv[1], "r");
    char line[2048];
    while (fgets(line, sizeof line, cf)) {
        char path[1800]; int ch, prog, drum; float g;
        if (sscanf(line, "click %1799s", path) == 1) { eng_load_click_sf2(e, path); continue; }
        if (sscanf(line, "%d %1799s %d %d %f", &ch, path, &prog, &drum, &g) != 5) continue;
        if (strcmp(path, "-") == 0) { eng_select(e, ch, -1, 0, 0, 0); continue; }
        if (strstr(path, ".sfz")) { if (eng_select_sfz(e, ch, path, g) != 0) { fprintf(stderr, "음원 실패: %s\n", path); return 2; } continue; }
        int id = eng_load_sf2(e, path);
        if (id < 0 || eng_select(e, ch, id, prog, drum, g) != 0) { fprintf(stderr, "음원 실패: %s %d\n", path, prog); return 2; }
    }
    fclose(cf);
    FILE *ef = fopen(argv[2], "r");
    double fr; int c, st, d1, d2;
    while (fscanf(ef, "%lf %d %d %d %d", &fr, &c, &st, &d1, &d2) == 5) eng_push(e, fr, c, st, d1, d2);
    fclose(ef);
    double secs = atof(argv[3]);
    int win = (int)(rate / 2), wins = (int)(secs * 2);
    float *buf = malloc(sizeof(float) * 2 * win);
    FILE *wav = argc > 4 ? fopen(argv[4], "wb") : NULL;
    if (wav) { // 32비트 float wav 머리
        unsigned n = (unsigned)(wins * win * 2 * 4), r = (unsigned)rate, br = r * 8; unsigned short f = 3, chs = 2, ba = 8, bits = 32; unsigned sz = 36 + n, fmt = 16;
        fwrite("RIFF", 1, 4, wav); fwrite(&sz, 4, 1, wav); fwrite("WAVEfmt ", 1, 8, wav); fwrite(&fmt, 4, 1, wav);
        fwrite(&f, 2, 1, wav); fwrite(&chs, 2, 1, wav); fwrite(&r, 4, 1, wav); fwrite(&br, 4, 1, wav); fwrite(&ba, 2, 1, wav); fwrite(&bits, 2, 1, wav);
        fwrite("data", 1, 4, wav); fwrite(&n, 4, 1, wav);
    }
    double sum[ENG_PARTS] = {0}; float maxTotal = 0; int rows = 0, gaps[ENG_PARTS] = {0};
    for (int w = 0; w < wins; w++) {
        for (int k = 0; k < win; k += 240) eng_render(e, buf + 2 * k, 240); // 5ms씩(탭 버퍼와 비슷하게)
        if (wav) fwrite(buf, sizeof(float), 2 * win, wav);
        float p[ENG_PARTS + 1]; eng_take_peaks(e, p);
        if (w == 0) continue;
        rows++;
        for (int i = 0; i < ENG_PARTS; i++) { sum[i] += p[i]; if (p[i] < 0.01f) gaps[i]++; }
        if (p[ENG_PARTS] > maxTotal) maxTotal = p[ENG_PARTS];
    }
    if (wav) fclose(wav);
    printf("piano %.3f bass %.3f pad %.3f melody %.3f drums %.3f | 끊김 베이스 %d 드럼 %d /%d | 전체최대 %.3f\n",
        sum[0] / rows, sum[1] / rows, sum[2] / rows, sum[3] / rows, sum[4] / rows, gaps[1], gaps[4], rows, maxTotal);
    eng_destroy(e);
    return 0;
}
