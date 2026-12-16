# 함께 넣은 외부 구성 요소

| 구성 요소 | 위치 | 라이선스 | 출처 |
|---|---|---|---|
| FluidSynth 2.6.3 (안드로이드 arm64 빌드) | app/src/main/jniLibs/arm64-v8a/libfluidsynth.so, app/src/main/cpp/include | LGPL-2.1-or-later | https://github.com/FluidSynth/fluidsynth/releases/tag/v2.6.3 (fluidsynth-v2.6.3-android24.zip, sha256 bd857239…c8141, GitHub 공개 해시와 일치) |
| Oboe | jniLibs/…/liboboe.so (FluidSynth 배포판에 포함) | Apache-2.0 | https://github.com/google/oboe |
| libsndfile | jniLibs/…/libsndfile.so (같은 배포판) | LGPL-2.1-or-later | https://github.com/libsndfile/libsndfile |
| FLAC, Ogg, Vorbis, Opus | jniLibs/…/libFLAC·libogg·libvorbis*·libopus.so (같은 배포판) | BSD 계열 | xiph.org, opus-codec.org |
| sfizz 1.2.3 (abseil 등 딸린 라이브러리 포함) | app/src/main/cpp/lib/arm64-v8a/libsfizz.a, include/sfizz*.h (tools/sfizz/build_sfizz.sh로 빌드) | BSD-2-Clause 등(assets/sfizz-LICENSES.txt) | https://github.com/sfztools/sfizz/releases/tag/1.2.3 |
| GeneralUser GS 2.0.3 | app/src/main/assets/GeneralUser-GS.sf2 | 소프트웨어 포함 허용(같은 폴더 LICENSE) | S. Christian Collins |

- LGPL 라이브러리는 동적 연결(.so)로만 쓰고 고치지 않았다. 다른 사람에게 APK를 배포하게 되면 위 출처와 라이선스 전문을 함께 알려야 한다
- Timbres of Heaven 등 개인 사용 음원은 APK에 넣지 않는다(탭의 악기 라이브러리 폴더에 따로 둠)
