cmake_minimum_required(VERSION 3.22.1)
project(accomp C CXX) # CXX는 sfizz 링크용
set(CMAKE_C_STANDARD 11)

# FluidSynth 2.6.3 안드로이드 빌드(미리 빌드된 .so, THIRD_PARTY.md)
add_library(fluidsynth SHARED IMPORTED)
set_target_properties(fluidsynth PROPERTIES IMPORTED_LOCATION ${CMAKE_SOURCE_DIR}/../jniLibs/${ANDROID_ABI}/libfluidsynth.so)

# sfizz 1.2.3(sfz 재생, tools/sfizz/build_sfizz.sh로 만든 정적 라이브러리)
add_library(sfizz STATIC IMPORTED)
set_target_properties(sfizz PROPERTIES IMPORTED_LOCATION ${CMAKE_SOURCE_DIR}/lib/${ANDROID_ABI}/libsfizz.a)

add_library(accomp SHARED engine.c jni.c sfz_files.c)
set_target_properties(accomp PROPERTIES LINKER_LANGUAGE CXX)
target_include_directories(accomp PRIVATE ${CMAKE_SOURCE_DIR}/include)
# fopen·stat·lstat: 고른 폴더의 파일을 파일 번호로 읽게 바꿔 끼움(sfz_files.c)
target_link_options(accomp PRIVATE -Wl,--wrap=fopen,--wrap=stat,--wrap=lstat -Wl,--exclude-libs,ALL)
target_link_libraries(accomp fluidsynth sfizz aaudio log m)
