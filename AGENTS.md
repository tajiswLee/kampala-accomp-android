# kampala-반주앱 안드로이드판 — 코드 저장소

갤럭시탭 S9(안드로이드 16)용. 맥 앱(`../261128_맥용악보반주`)과 같은 기능·같은 UI/UX. 맥 코드는 고치지 않는다.
결정 사항·단계의 기준: Google Drive 프로젝트 폴더 `@AI_Works/@261127_악보반주/계획안.md`의 Q31, 안드로이드 단계 A1~A5. 응답·문서는 한국어.

## 구조
- `core/`: 순수 Kotlin(JVM). 맥 `Sources/AccompCore`의 Song·Chord·Conductor·Arranger를 그대로 옮긴 것과, 맥 `Player.tick()`의 음 만들기 부분을 옮긴 `Sequencer`. 안드로이드 없이 맥에서 시험: `./gradlew :core:test`
- `app/`: 안드로이드 앱(Jetpack Compose). A1은 자리표시 화면만. 소리(FluidSynth, A2)·악보 화면(A3)은 다음 단계
- `tools/golden/`: 맥 Swift 코드로 기준 음 목록을 뽑는 도구. `tools/golden/make_golden.sh`(맥 저장소를 읽기만 함) → `core/src/test/resources/golden/`
- `core/src/test/resources/songs/`: 시험용 곡 파일 사본(Drive `songs/`에서 복사). 곡 파일 형식 기준은 맥 저장소 `skills/score-to-song/SKILL.md`

## 같은 동작 보장
- `GoldenTest`: 곡 7개 × 시나리오(`tools/golden/scenarios.json`)마다 걸음별 음(악기·높이·세기·시작·길이·누름·뗌)이 맥과 같아야 통과
- 맥 핵심 로직이 바뀌면: 맥 커밋 후 `make_golden.sh` 재실행 → Kotlin을 고쳐 `GoldenTest` 통과. 기준을 뽑은 맥 커밋은 `golden/SOURCE.txt`
- 사람처럼 흔들기(±6ms·세기 ±6), 멜로디 켜면 피아노 -12, "없음" 악기 빼기, 예약 시각은 재생기(A2)에서 맥 Player와 같게

## 주의
- Swift와 다르게 되기 쉬운 곳: 빈 칸 나누기(`words()`), 반올림(`roundHalfAway`), UInt8 자르기(`clampByte`), 정수 나눗셈
- 버전(11/28 최신 안정판): Gradle 9.9.3, AGP 9.5.3(Kotlin 내장 → kotlin-android 플러그인 안 씀), Kotlin 2.4.21, Compose BOM 2026.09.00(2026.11.01은 SDK 플랫폼 37.1 이상을 요구, 이 맥은 37.0), compileSdk 37 · targetSdk 36(안드로이드 16) · minSdk 31. JDK는 Android Studio 내장(25), 결과물은 17 수준
- `settings.gradle.kts`: Android SDK가 없으면 `:app`을 빼고 `:core`만 구성(핵심 로직 시험용)
- TOH 음원은 개인·비상업 전용, APK에 넣지 않는다

## 진행 상황
- A1(11/28): 핵심 로직·시험 이식 완료. `./gradlew :core:test` 19개 통과(CoreTest 18 + GoldenTest: 시나리오 44개·2,012걸음·음 55,728개가 맥과 일치). 일부러 세기 하나를 바꾸면 GoldenTest가 실패하는 것도 확인
- 시험 실행: `JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home" ./gradlew :core:test`
- `:app` 디버그 APK 빌드 성공(`./gradlew :app:assembleDebug` → `app/build/outputs/apk/debug/app-debug.apk`, 약 30MB). 탭 설치·실행은 아직 안 해 봄. SDK 경로는 `local.properties`(git 제외) 맥 Player 관련 시험 3개(기본 음원 포함·"없음" 메뉴·음원 없을 때 대체)는 A2·A4에서
