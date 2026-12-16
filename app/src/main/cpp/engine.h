// 소리 엔진: FluidSynth 둘(악기 5개 + 잔향 / 카운트인, 잔향 없음)과 sfz 악기용 sfizz를 샘플 단위 예약 사건으로 돌린다.
// 안드로이드(AAudio, jni.c)와 맥 측정 도구(tools/measure)가 같은 코드를 쓴다. 맥 Player의 소리 경로를 따른다:
//   악기마다 크기(dB) → 잔향 → 피크 리미터(1.0) → 전체 0.8,  카운트인 → 전체 0.8
#pragma once
#include <stdint.h>

#ifdef __cplusplus
extern "C" {
#endif

enum { ENG_PARTS = 5, ENG_CLICK = 5 }; // 채널 0 피아노 1 베이스 2 패드 3 멜로디 4 드럼, 5 카운트인

typedef struct Engine Engine;

Engine *eng_create(double sample_rate);
void eng_destroy(Engine *e);

// 정지 중에만 부른다(불러오는 동안 소리 엔진은 무음을 낸다). 같은 경로는 한 번만 읽고 번호를 돌려준다. 실패 -1
int eng_load_sf2(Engine *e, const char *path);
int eng_load_click_sf2(Engine *e, const char *path);
// 채널에 음원을 고른다. drum이면 타악기 뱅크(128). gain_db는 악기 크기. sfid<0이면 그 채널은 끔
int eng_select(Engine *e, int channel, int sfid, int program, int drum, float gain_db);
// 채널에 sfz 음원을 고른다(eng_select로 sf2를 고르면 풀림). 같은 경로면 크기만 바꿈. 실패 -1(고르던 것 그대로)
int eng_select_sfz(Engine *e, int channel, const char *path, float gain_db);
// 측정용: 실제 속도보다 빨리 렌더할 때 sfz 샘플을 디스크에서 다 읽을 때까지 기다림. eng_select_sfz 전에
void eng_set_offline(Engine *e);
// 다음 사건부터 그 채널 크기만 바꿈(가이드 멜로디 크기 슬라이더, 0~1 배)
void eng_set_volume(Engine *e, int channel, float scale);

// 사건 예약(한 스레드에서만 부름). frame은 eng_frame() 기준 절대 샘플 시각
void eng_push(Engine *e, double frame, int channel, int status, int data1, int data2);
// 울리는 음을 모두 끄고 지금까지의 예약을 버림(다음 렌더 시작에). eng_push와 같은 스레드에서
void eng_silence(Engine *e);
// 지금까지 렌더한 샘플 수(재생 시각 계산용)
double eng_frame(Engine *e);

// 오디오 스레드: 스테레오 interleaved float로 frames만큼 렌더
void eng_render(Engine *e, float *out, int frames);

// 측정용: 지난 eng_take_peaks 이후 채널별(리미터 전, 크기 적용 후) 최대값과 전체 출력 최대값. peaks[6], 마지막이 전체
void eng_take_peaks(Engine *e, float *peaks);

#ifdef __cplusplus
}
#endif
