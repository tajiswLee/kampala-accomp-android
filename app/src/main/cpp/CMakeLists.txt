cmake_minimum_required(VERSION 3.22.1)
project(accomp C)
set(CMAKE_C_STANDARD 11)

# FluidSynth 2.6.3 안드로이드 빌드(미리 빌드된 .so, THIRD_PARTY.md)
add_library(fluidsynth SHARED IMPORTED)
set_target_properties(fluidsynth PROPERTIES IMPORTED_LOCATION ${CMAKE_SOURCE_DIR}/../jniLibs/${ANDROID_ABI}/libfluidsynth.so)

add_library(accomp SHARED engine.c jni.c)
target_include_directories(accomp PRIVATE ${CMAKE_SOURCE_DIR}/include)
target_link_libraries(accomp fluidsynth aaudio log m)
