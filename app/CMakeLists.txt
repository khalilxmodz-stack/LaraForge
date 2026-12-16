cmake_minimum_required(VERSION 3.22.1)
project(LaraForgeOpenLara LANGUAGES C CXX)

set(OPENLARA_ROOT "${CMAKE_CURRENT_SOURCE_DIR}/../OpenLara/src")

# The external level-viewer dataset contains playable TR1 levels but no TITLE.PHD.
# OpenLara's default Android entry point always tries TITLE.PHD first. Patch only
# the Android bootstrap so a valid GYM.PHD can be launched directly when needed.
set(OPENLARA_ANDROID_MAIN "${OPENLARA_ROOT}/platform/android/app/src/main/cpp/main.cpp")
file(READ "${OPENLARA_ANDROID_MAIN}" OPENLARA_ANDROID_MAIN_CONTENT)
set(OPENLARA_DEFAULT_INIT "    Game::init();")
string(FIND "${OPENLARA_ANDROID_MAIN_CONTENT}" "${OPENLARA_DEFAULT_INIT}" OPENLARA_INIT_POSITION)
if(OPENLARA_INIT_POSITION EQUAL -1)
    message(FATAL_ERROR "Could not locate OpenLara Android Game::init entry point")
endif()

set(LARAFORGE_GAME_INIT [=[
    const bool hasPcGym = Stream::existsContent("DATA/GYM.PHD") || Stream::existsContent("GYM.PHD");
    const bool hasPsxGym = Stream::existsContent("PSXDATA/GYM.PSX");
    const bool hasSaturnGym = Stream::existsContent("DATA/GYM.SAT");
    if (hasPcGym) {
        const char* gymFile = Stream::existsContent("DATA/GYM.PHD") ? "DATA/GYM.PHD" : "GYM.PHD";
        if (Stream::existsContent("DATA/TITLE.PHD") || Stream::existsContent("TITLE.PHD")) Game::init();
        else Game::init(gymFile);
    } else if (hasPsxGym) {
        if (Stream::existsContent("PSXDATA/TITLE.PSX")) Game::init();
        else Game::init("PSXDATA/GYM.PSX");
    } else if (hasSaturnGym) {
        if (Stream::existsContent("DATA/TITLE.SAT")) Game::init();
        else Game::init("DATA/GYM.SAT");
    } else {
        Game::init();
    }
]=])
string(REPLACE "${OPENLARA_DEFAULT_INIT}" "${LARAFORGE_GAME_INIT}" OPENLARA_ANDROID_MAIN_CONTENT "${OPENLARA_ANDROID_MAIN_CONTENT}")
set(LARAFORGE_PATCHED_ANDROID_MAIN "${CMAKE_CURRENT_BINARY_DIR}/laraforge_openlara_main.cpp")
file(WRITE "${LARAFORGE_PATCHED_ANDROID_MAIN}" "${OPENLARA_ANDROID_MAIN_CONTENT}")

# Expose OpenLara's existing Game::init(levelName) entry point to Android.
# This executes on the GLSurfaceView thread after the previous level is deinitialized.
set(LARAFORGE_LOAD_LEVEL_JNI [=[
JNI_METHOD(void, nativeLoadLevel)(JNIEnv* env, jobject obj, jstring jlevelFile) {
    if (!jlevelFile) return;
    const char* levelFile = env->GetStringUTFChars(jlevelFile, NULL);
    if (levelFile && levelFile[0]) {
        Game::deinit();
        Game::init(levelFile);
    }
    if (levelFile) env->ReleaseStringUTFChars(jlevelFile, levelFile);
}
]=])
set(LARAFORGE_NATIVE_FREE_MARKER "JNI_METHOD(void, nativeFree)(JNIEnv* env) {")
string(FIND "\${OPENLARA_ANDROID_MAIN_CONTENT}" "\${LARAFORGE_NATIVE_FREE_MARKER}" LARAFORGE_FREE_POSITION)
if(LARAFORGE_FREE_POSITION EQUAL -1)
    message(FATAL_ERROR "Could not locate OpenLara nativeFree JNI function")
endif()
string(REPLACE "\${LARAFORGE_NATIVE_FREE_MARKER}" "\${LARAFORGE_LOAD_LEVEL_JNI}\n\${LARAFORGE_NATIVE_FREE_MARKER}" OPENLARA_ANDROID_MAIN_CONTENT "\${OPENLARA_ANDROID_MAIN_CONTENT}")
file(WRITE "\${LARAFORGE_PATCHED_ANDROID_MAIN}" "\${OPENLARA_ANDROID_MAIN_CONTENT}")

add_library(game SHARED
    "${LARAFORGE_PATCHED_ANDROID_MAIN}"
    "${OPENLARA_ROOT}/libs/stb_vorbis/stb_vorbis.c"
    "${OPENLARA_ROOT}/libs/minimp3/minimp3.cpp"
    "${OPENLARA_ROOT}/libs/tinf/tinflate.c"
)

target_include_directories(game PRIVATE "${OPENLARA_ROOT}")
target_compile_features(game PRIVATE cxx_std_11)
target_compile_options(game PRIVATE -fno-rtti -fno-exceptions -fvisibility=hidden -Wall -Wno-invalid-source-encoding)
target_compile_definitions(game PRIVATE ANDROID)
target_link_libraries(game PRIVATE GLESv3 OpenSLES log android)
