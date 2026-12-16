cmake_minimum_required(VERSION 3.22.1)
project(LaraForgeOpenLara LANGUAGES C CXX)

set(OPENLARA_ROOT "${CMAKE_CURRENT_SOURCE_DIR}/../OpenLara/src")

add_library(game SHARED
    "${OPENLARA_ROOT}/platform/android/app/src/main/cpp/main.cpp"
    "${OPENLARA_ROOT}/libs/stb_vorbis/stb_vorbis.c"
    "${OPENLARA_ROOT}/libs/minimp3/minimp3.cpp"
    "${OPENLARA_ROOT}/libs/tinf/tinflate.c"
)

target_include_directories(game PRIVATE "${OPENLARA_ROOT}")
target_compile_features(game PRIVATE cxx_std_11)
target_compile_options(game PRIVATE -fno-rtti -fno-exceptions -fvisibility=hidden -Wall -Wno-invalid-source-encoding)
target_compile_definitions(game PRIVATE ANDROID)
target_link_libraries(game PRIVATE GLESv3 OpenSLES log android)
