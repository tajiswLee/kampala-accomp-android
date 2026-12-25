# kampala-반주앱 안드로이드판 — 코드 저장소

갤럭시탭 S9(안드로이드 16)용. 맥 앱(`../261128_맥용악보반주`)과 같은 기능·같은 UI/UX. 맥 코드는 고치지 않는다.
결정 사항·단계의 기준: Google Drive 프로젝트 폴더 `@AI_Works/@261127_악보반주/계획안.md`의 Q31, 안드로이드 단계 A1~A5. 응답·문서는 한국어.

## 구조
- `core/`: 순수 Kotlin(JVM). 맥 `Sources/AccompCore`의 Song·Chord·Conductor·Arranger를 그대로 옮긴 것과, 맥 `Player.tick()`의 음 만들기 부분을 옮긴 `Sequencer`. 안드로이드 없이 맥에서 시험: `./gradlew :core:test`
- `app/`: 안드로이드 앱(Jetpack Compose). `ui/MainScreen.kt`가 맥 ContentView와 같은 화면(0.7부터 맥 A안: 툴바 | 곡 목록 · 구간 줄·악보·상태 줄 · 인스펙터, 설정 창·반주 세기 설명 창), `ui/ScoreView.kt`가 맥 ScoreView·BarGrid(마디 칸 모양 `BoxStyle` 5가지, 마디 칸 누르기, 시작 지점 0.7초 길게 누르기, 손가락 넘김, 두 손가락 확대 1~4배), `ui/SongFolder.kt`가 곡 폴더(안드로이드 폴더 선택, 권한 유지), `ui/AppSettings.kt`가 설정 한 벌·기기 저장
- 맥과 다른 점: 곡 열기는 곡 폴더를 한 번 고르고 목록에서 곡을 고름(파일 하나만 받으면 옆의 악보 그림을 못 읽음). 안드로이드 16은 큰 화면에서 방향 고정이 안 돼 세로 화면도 지원(설정 줄은 폭이 모자라면 다음 줄로)
- 화면 방향·크기(12/2, 0.4~0.5): 방향 고정 없음(휴대폰도 자동 회전), `configChanges`로 회전·폴드 접기/펴기 때 화면을 다시 만들지 않음(곡·재생 유지). `MainScreen`은 폭이나 높이가 600dp 미만이면 작은 화면: 설정은 「설정 ▼」로 펼쳐 악보 자리에 보이고 단축키 표시를 뺌. 큰 화면(탭·폴드 펼침)은 설정을 악보 아래 화면 높이 절반까지 보이고 「설정 ▲」로 접음. 확인: S22 실제 기기(0.4, 사용자), 폴드 펼침·휴대폰·탭 크기 에뮬레이터(0.5)
- 화면 배치(12/12, 0.7): compact = 폭이나 높이 600dp 미만(휴대폰: 곡 목록은 창, 인스펙터는 「설정 ▼」로 악보 자리에). 좁은 탭 = compact 아니고 폭 1000dp 미만(탭 세로: 곡 목록·인스펙터 처음 접힘, 하나를 펴면 다른 쪽은 접힘). 넓은 화면(탭 가로)은 둘 다 펼침. 펼침 상태는 넓은/좁은/작은 화면마다 따로 `rememberSaveable`. 확인: 에뮬레이터 2960×1848·1848×2960 @320, 1080×2400 @420
- `app/src/main/cpp/engine.c`: 소리 엔진(C). FluidSynth 둘(악기 5채널+잔향 / 카운트인), 채널마다 크기(dB) → 잔향 → 피크 리미터(1.0) → 전체 0.8(맥 Player 경로). 사건은 샘플 시각으로 예약(단일 생산자 고리). `jni.c`가 AAudio 출력과 Kotlin 연결
- `app/.../audio/Player.kt`: 맥 Player와 같은 이름·역할. 10ms마다 Scheduler에서 150ms 앞 사건만 엔진에 보냄
- `core/.../Scheduler.kt`: 맥 Player.tick의 예약 계산(카운트인, 흔들기, 피아노 여리게, "없음" 빼기). `Sounds.kt`: 악기 메뉴(맥과 같은 목록, 맥 내장 자리는 GeneralUser). `Gains.kt`: 도구가 쓴 크기값
- `tools/measure/`: 맥에서 engine.c를 FluidSynth 맥판(brew, 같은 2.6.3)으로 오프라인 렌더해 재는 도구(소리 안 남). `calibrate.py`가 음원 44개 크기를 맥 기준값에 맞춰 Gains.kt를 씀
- 곡 파일 마디 묶음 형식(12/1): `Song.parse`가 `measures: [{n, bar, melody, box}]`를 bars·melody·barBoxes로 풀어 읽음(맥 `Song.decode`와 같은 규칙, n이 1부터 차례대로가 아니면 IllegalArgumentException). 예전 목록 셋 형식도 읽음
- 악보 그림 읽기(12/1, 0.3): `SongFolder.kt`의 `sameName`이 한글을 NFC로 맞춰 비교(맥 Drive 파일 이름은 자모 분리형 NFD일 수 있음), `decodeScore`가 긴 변 4096px 넘는 그림을 2배씩 줄여 읽음(3874×7038 그림이 안드로이드 그리기 한도를 넘음)
- `tools/golden/`: 맥 Swift 코드로 기준 음 목록을 뽑는 도구. `tools/golden/make_golden.sh`(맥 저장소를 읽기만 함) → `core/src/test/resources/golden/`. 12/25에 `Fermata.swift`를 함께 컴파일하고 조 올리기(`keyUp`) 시나리오를 넣음
- `core/src/test/resources/songs/`: 시험용 곡 파일 사본(Drive `songs/`에서 복사). 곡 파일 형식 기준은 Google Drive 프로젝트 폴더의 `score-to-song/SKILL.md`(12/2 맥 저장소에서 옮김)

## 같은 동작 보장
- `GoldenTest`: 곡 12개(12/25: 코드 종류 시험 `chords_시험`, 페르마타 `fermata_찬108` 추가. 진행 86개) × 시나리오(`tools/golden/scenarios.json`)마다 걸음별 음(악기·높이·세기·시작·길이·누름·뗌)이 맥과 같아야 통과
- 맥 핵심 로직이 바뀌면: 맥 커밋 후 `make_golden.sh` 재실행 → Kotlin을 고쳐 `GoldenTest` 통과. 기준을 뽑은 맥 커밋은 `golden/SOURCE.txt`(지금은 "68ad93b + 커밋 전 변경(12/25)" = 맥 커밋 `897dcdf`의 코드)
- 사람처럼 흔들기(±6ms·세기 ±6), 멜로디 켜면 피아노 -12, "없음" 악기 빼기, 예약 시각은 재생기(A2)에서 맥 Player와 같게

## 소리 측정(11/28)
- 맥 기준값(맥 앱 기본값, 「주님의 선하심」 풀·멜로디 켬, 앞 12초, 0.5초 최대값 평균): 피아노 0.31 베이스 0.35 패드 0.09 멜로디 0.23 드럼 0.29, 전체 최대 0.80
- 안드로이드 엔진(맥 오프라인): 0.310 / 0.348 / 0.090 / 0.230 / 0.290, 전체 최대 0.778, 끊김 0. 음원 44개 모두 기준과 0.1dB 이내
- 에뮬레이터(안드로이드 17) 실제 재생: 같은 곡 0.5초 로그 평균 피아노≈0.30 멜로디≈0.23 드럼≈0.30, 전체 최대 0.73
- 다시 재기: 사건 뽑기 `./gradlew :core:dumpEvents "-Pargs=곡.json|출력|12.5|2|1|0"` → `clang -O2 -std=c11 -I$(brew --prefix fluid-synth)/include -L$(brew --prefix fluid-synth)/lib -lfluidsynth app/src/main/cpp/engine.c tools/measure/measure.c -o measure` → `tools/measure/calibrate.py measure 사건파일 음원폴더 GeneralUser.sf2`
- 갤럭시탭 S9 Ultra(SM-X916N, 안드로이드 16) 실제 재생(11/28): 0.310 / 0.348 / 0.090 / 0.227 / 0.310, 전체 최대 0.743, 끊김 0, 오디오 언더런 0, 메모리(PSS) 약 336MB
- 탭 실제 크기: logcat 태그 `AccompLevel`(0.5초마다)

## 시험 실행(탭·에뮬레이터)
- 탭에는 지금 정식 APK가 깔려 있음. 디버그 APK를 깔려면 서명이 달라 먼저 지워야 함(설정·폴더 권한이 지워짐)
- 설치 `adb install -r app/build/outputs/apk/debug/app-debug.apk`
- 자동 재생: `adb shell am start -n app.kampala.accomp/.MainActivity --es song <곡.json> --es banks <음원폴더> --ez play true --ez countIn false --ei dynamics 2`
- 탭 파일 위치(지금): 음원은 앱 내부 `files/SoundBanks`(YDP·MuseScore만, run-as로 넣음), 곡은 `/sdcard/Download/kampala-songs/`(곡 열기 창으로 고름)
- 안드로이드 17 에뮬레이터에서는 adb로 `Android/data/<앱>/files`에 넣은 파일을 앱이 못 읽음(권한 거부) → `adb shell "cat 파일 | run-as app.kampala.accomp sh -c 'cat > files/…'"`로 앱 내부 폴더에 넣어 시험. 탭용 정식 방법(폴더 골라 가져오기)은 A4·A5

## 주의
- 단축키(`MainScreen.kt`의 `onPreviewKeyEvent`): 키 번호 계산은 `nativeKeyCode`로 한다(`Key.keyCode`는 실제 번호가 위 32비트에 있어 빼서 Int로 바꾸면 늘 0). 앱이 안 쓰는 키는 반드시 `false`를 돌려줘야 음량 버튼 등이 시스템으로 넘어감. 단축키를 고치면 `adb shell input keyevent 24`(음량 +)·`25`(음량 −)를 재생 중에 눌러 확인
- 스페이스·페달 키(12/25): 화면을 누른 뒤 첫 키를 시스템이 삼켜 `onPreviewKeyEvent`까지 오지 않음 → `MainActivity`의 `KeyFrame`이 `dispatchKeyEventPreIme`에서 먼저 받음. 단축키를 고치면 화면을 한 번 누른 직후의 첫 키도 시험
- 고른 폴더의 sf2는 `fd:N`(앱이 연 파일 번호)으로 소리 엔진에 넘기고, engine.c의 바꿔 끼운 파일 읽기(pread)가 그대로 읽는다. `/proc/self/fd/N` 경로로 다시 열게 하면 큰 sf2(MuseScore·TOH)의 샘플을 나중에 읽을 때 막혀 **무음**(11/29 탭에서 확인). 연 파일은 앱이 끝날 때까지 닫지 않음(번호가 다시 쓰이면 엔진이 같은 경로를 이미 읽은 음원으로 착각)
- adb로 넣은 공유 저장소 파일은 미디어 색인에 없으면 폴더 고르는 창에 안 보임 → `adb shell content call --method scan_volume --uri content://media --arg external_primary`
- Download 폴더 자체는 안드로이드가 고르지 못하게 막음(하위 폴더만). 곡 폴더·음원 폴더 고르는 창은 각각 Download/kampala-songs, Download/kampala-SoundBanks에서 열림
- FluidSynth 경고·오류는 logcat 태그 `fluidsynth`
- Swift와 다르게 되기 쉬운 곳: 빈 칸 나누기(`words()`), 반올림(`roundHalfAway`), UInt8 자르기(`clampByte`), 정수 나눗셈
- 버전(11/28 최신 안정판): Gradle 9.9.3, AGP 9.5.3(Kotlin 내장 → kotlin-android 플러그인 안 씀), Kotlin 2.4.21, Compose BOM 2026.09.00(2026.11.01은 SDK 플랫폼 37.1 이상을 요구, 이 맥은 37.0), compileSdk 37 · targetSdk 36(안드로이드 16) · minSdk 31. JDK는 Android Studio 내장(25), 결과물은 17 수준
- `settings.gradle.kts`: Android SDK가 없으면 `:app`을 빼고 `:core`만 구성(핵심 로직 시험용)
- TOH 음원은 개인·비상업 전용, APK에 넣지 않는다

## 진행 상황
- 1.0(12/25, 커밋 `0ff7e13`, versionCode 10): 맥 `897dcdf`의 연주·예배 기능을 옮김
  - core: `Fermata.kt`(holds·Hold.apply), `TapTempo.kt`, `ScoreLayout.kt`(악보 맞춤 3가지, 두 단으로 나눌 빈 줄 찾기), `Chord`(종류 확대·`handIntervals`), `Song`(fermatas, 열 때 점검, `countInBeats`, `withValue`로 값 하나만 저장), `Conductor.nextSectionBar`, `Sequencer`(조 올리기·필인 기록), `Scheduler`(pause·resume·catchUp·requestChanged·raiseKey·muteMelody)
  - app: 재생/일시 정지와 정지 버튼, 조 올리기, 탭 템포, `Setlist.kt`(세트리스트·페달 동작·예배 전 점검), 예배 모드, 악보 맞춤, 페르마타 표시, 연주 중 다른 곡 열기·뒤로 가기 확인, 연주 중 화면 켜 둠
  - 확인: `:core:test` 통과(GoldenTest 맥과 같음, 새 시험 `UpdateTest` 12개), 정식 APK → Drive `android-apk/kampala-반주앱-1.0.apk`. 에뮬레이터(탭·휴대폰 크기)에서 0.9 위에 덮어 설치, 재생·일시 정지·페달 키·조 올리기·세트리스트·점검·예배 모드·두 단 보기. 소리 엔진은 안 바꿔 크기는 다시 재지 않음. **실제 기기·블루투스 페달·청취는 확인 전**
- 0.9(12/16, 커밋 `0a5f7ce`, versionCode 9): 새 기본 건반 「Salamander 그랜드 (sfz)」. sfz 채널은 sfizz 1.2.3(`app/src/main/cpp/lib/`, `tools/sfizz/build_sfizz.sh`)으로 렌더, 잔향은 `reverb.h`. 고른 폴더의 샘플은 `sfz_files.c`가 fopen·stat·lstat을 바꿔 끼워 파일 번호로 읽음. YDP를 쓰던 기기는 새 음원이 폴더에 있을 때 한 번만 바꿈. 건반 0.310으로 맞춤. **실제 기기·청취 확인 전**
- 0.8(12/15, 커밋 `456d530`, versionCode 8): 곡을 연 뒤 음량 버튼을 누르면 음량은 안 바뀌고 첫 구간으로 이동(정지 중이면 재생 시작)하던 문제와, 숫자 키 2~9가 모두 첫 구간으로 가던 문제 수정. 원인은 `MainScreen.kt` 단축키의 숫자 키 계산(아래 주의). 0.7까지의 버전에 있음(코드는 `423b64a`부터, 눌러 확인한 것은 0.7)
  - 확인: `:core:test` 24개 통과, 정식 APK v2 서명(0.7과 같은 인증서) → Drive `android-apk/kampala-반주앱-0.8.apk`. 에뮬레이터에서 정식 0.7 위에 덮어 설치(곡 폴더 설정 유지), 정지·재생 중 음량 버튼은 기기 음량만 바꿈, 숫자 1~4는 각 구간으로, 없는 구간 번호는 무시. **실제 기기 설치는 확인 전**
- 0.7(12/12, 커밋 `0286b6e`, versionCode 7): 맥 `c179921`(템포 −/+·템포 저장)·`3cfcf4d`(새 화면 A안)를 옮김. 맥 핵심 로직(AccompCore)은 `bab4b8b` 뒤로 안 바뀌어 기준 음 목록은 다시 뽑지 않음
  - 템포: 툴바 − / +(40~160)와 인스펙터 슬라이더는 재생 템포만 바꿈. 「템포 저장」(Ctrl/Meta+S)만 곡 파일에 씀(`savedTempo`, 알림 "템포 N 저장함"). 조옮김·인트로 저장 때는 `savedTempo`를 씀(재생 템포가 새어 들어가지 않게). 단축키 `]` `[`로 ±1
  - 화면: 툴바(☰ 곡 목록, 제목·조·마디 수, ▶/■, 엔딩, 구간 반복, 예약 취소, 반주 세기 ∨∧, 템포, ⚙, 패널 ▸), 곡 목록(230dp, 곡 폴더…·↻), 구간 줄(FilterChip, 재생 중 구간 강조, 이동 시점), 상태 줄(위치·주황 예약·알림), 인스펙터(310dp: 반주법·템포·가이드 멜로디·곡·악기·화면), `PrefsDialog`(곡 폴더·악기 라이브러리·설정 한 벌), `DynamicsHelpDialog`(비교표)
  - 마디 칸 모양 `BoxStyle`: CLASSIC·THIN(기본)·CORNER·STRIP·TILE. 맥 소문자 이름과도 맞음(`of`가 대소문자 무시). 설정 한 벌 `AppSettings.boxStyle`(예전 저장본엔 없음 → null), 기기 저장 키 "boxStyle"
  - 곡 목록은 `MainActivity.onResume`마다 다시 읽음(`resumed` 값). 곡을 열 때 재생을 멈추고, 악보 그림이 없으면 "악보 그림(…)을 찾지 못했습니다"
  - 확인: `:core:test` 24개 통과, 정식 APK(약 60MB, v2 서명 검증) → Drive `android-apk/kampala-반주앱-0.7.apk`. 에뮬레이터에서 템포 +·저장(곡 파일 `"tempo": 79`), 반주 세기, 재생·이동 예약·구간 강조, 재생 중 조옮김 막힘, 설정 창·설명 창·칸 모양 5가지, 회전 때 패널 규칙, 실제 폴더(Download/kampala-songs) 고르기·곡 목록. **실제 기기 설치·소리·키보드 단축키는 확인 전**
  - 빌드 환경(12/12): Android Studio 재설치(내장 JDK의 `bin/java`가 없어져 있었음, 원인 모름). 이 맥에 `timeout` 명령이 없어 에뮬레이터 부팅은 `sys.boot_completed` 반복 확인
- 시작 지점 쉼표 건너뛰기(12/2, 0.6, 맥 `bab4b8b`와 같은 동작): 시작 지점(cues)은 beat 1이어도 늘 부분 마디(`Step.Partial`)로 시작하고, 그 박 뒤 첫 음까지의 쉼표를 건너뜀(`Song.leadingRest`). 시작 지점으로 넘어가기로 정해진 마디(`Conductor.willJumpToCueAfterCurrent`)는 끝 쉼표(`Song.trailingRest`)만큼 일찍 끊음(`Scheduler.cutTail`: 끊는 곳 20ms 앞에 울리던 음을 떼고 그 뒤 누름은 버림). 카운트인은 시작 박 수만큼. `Sequencer.Step.beats`는 Double. 시험 24개 통과(새 시험 `cueSkipsRests`·`schedulerCutsTailBeforeCue`, 기준 음 목록에 「그가 오신 이유」 추가 — 기존 곡 기준 목록은 바뀌지 않음). 기준 음 목록은 맥 커밋 `bab4b8b`에서 뽑음. 실제 기기 청취 전
- 아이콘(11/29): 맥 assets/AppIcon.png(A안)에서 뽑은 적응형 아이콘(배경 그라데이션 `res/drawable/ic_launcher_background.xml`, 앞층·단색 `res/drawable-nodpi/ic_launcher_foreground.png`). 앱 이름은 맥과 같은 kampala-반주앱
- A5(11/29): 정식 APK(`./gradlew :app:assembleRelease` → `app/build/outputs/apk/release/app-release.apk`, 약 60MB, APK 서명 v2). 서명 키 `release-key/`(git 제외, **이 맥에만 — 잃으면 같은 앱으로 업데이트 못 하고 지웠다 다시 설치**, 다른 곳에 따로 보관 권장). 시험용 실행 인자·크기 로그는 디버그 빌드에서만. 탭의 디버그 앱을 지우고 정식 APK 설치(사용자 승인). Google Drive 폴더를 곡 폴더로 고를 수 있음(사용자 확인)
- A4(11/29): 악기 라이브러리 폴더 고르기(`audio/SoundLibrary.kt`: 앱 내부 기본 폴더 / 고른 폴더를 복사 없이 그 자리에서). 탭 `Download/kampala-SoundBanks`에 맥 음원 폴더 전체(904MB) 넣음, 사용자가 폴더 고름. TOH 콘서트 그랜드 건반으로 재생: 카운트인 뒤 건반 0.337 베이스 0.326 패드 0.088 멜로디 0.217 드럼 0.285, 전체 최대 0.800, 무음 0
- A3(11/29): 악보 위 마디 화면 완료, 탭에서 adb로 조작 확인(마디 누르기 시작·재생 중 이동 예약·시작 지점 길게 누르기·손가락 넘김·세로 화면). 확인 못 한 것: 두 손가락 확대(adb로 못 함), 곡 폴더 고르기(시스템 창), 키보드 단축키. 악기 메뉴·설정 저장/불러오기·초기화도 같은 화면에 넣음(A4 범위 미리, 폴더 선택만 남음)
- A2(11/28): 소리 엔진·재생기·청취 화면 완료. 시험 21개 통과, 맥 오프라인 측정·에뮬레이터 재생 확인. 탭 재생·측정·사용자 청취 확인 완료(11/29, 커밋 `1dcc661`). 남은 것: 잔향 양은 귀로 맞춰야 함(WET, reverb level), 박 타이밍 오프라인 측정
- A1(11/28): 핵심 로직·시험 이식 완료. `./gradlew :core:test` 19개 통과(CoreTest 18 + GoldenTest: 시나리오 44개·2,012걸음·음 55,728개가 맥과 일치). 일부러 세기 하나를 바꾸면 GoldenTest가 실패하는 것도 확인
- 시험 실행: `JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home" ./gradlew :core:test`
- `:app` 디버그 APK 빌드 성공(`./gradlew :app:assembleDebug` → `app/build/outputs/apk/debug/app-debug.apk`, 약 30MB). 탭 설치·실행은 아직 안 해 봄. SDK 경로는 `local.properties`(git 제외) 맥 Player 관련 시험 3개(기본 음원 포함·"없음" 메뉴·음원 없을 때 대체)는 A2·A4에서
