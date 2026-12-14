# JNI shim around bergamot-translator (mozilla/translations, inference/).
# Builds one self-contained shared library per platform: libbergamot_jni.dylib / libbergamot_jni.so / bergamot_jni.dll.
# Built by .github/workflows/bergamot-jni.yml; loaded by BergamotNative in the desktop apps.
#
#   cmake -S native/bergamot-jni -B build -DBERGAMOT_SOURCE_DIR=<translations checkout>/inference -DCMAKE_BUILD_TYPE=Release ...
cmake_minimum_required(VERSION 3.16)

# Static MSVC runtime (/MT) everywhere, including subprojects that declare an older cmake_minimum_required.
set(CMAKE_POLICY_DEFAULT_CMP0091 NEW)
set(CMAKE_MSVC_RUNTIME_LIBRARY "MultiThreaded")
# Honor visibility presets on static libraries too, so Bergamot's symbols stay out of the export table.
set(CMAKE_POLICY_DEFAULT_CMP0063 NEW)

project(bergamot_jni CXX C)

set(BERGAMOT_SOURCE_DIR "" CACHE PATH "Path to mozilla/translations inference/")
if(NOT EXISTS "${BERGAMOT_SOURCE_DIR}/CMakeLists.txt")
  message(FATAL_ERROR "Set -DBERGAMOT_SOURCE_DIR=<translations checkout>/inference")
endif()

# Everything static and position independent: the download is a single file.
set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)
set(CMAKE_POSITION_INDEPENDENT_CODE ON)
# Only the three JNIEXPORT functions are exported.
set(CMAKE_C_VISIBILITY_PRESET hidden)
set(CMAKE_CXX_VISIBILITY_PRESET hidden)
set(CMAKE_VISIBILITY_INLINES_HIDDEN ON)

# EXCLUDE_FROM_ALL: only what bergamot_jni links gets built (no translator-cli, no marian executables).
add_subdirectory("${BERGAMOT_SOURCE_DIR}" bergamot EXCLUDE_FROM_ALL)

# JNI headers only. The JVM that loads us provides libjvm; we never link it.
find_package(JNI REQUIRED)

add_library(bergamot_jni SHARED bergamot_jni.cpp)
set_target_properties(bergamot_jni PROPERTIES CXX_STANDARD 17 CXX_STANDARD_REQUIRED ON)
target_include_directories(bergamot_jni PRIVATE ${JNI_INCLUDE_DIRS})
target_link_libraries(bergamot_jni PRIVATE bergamot-translator-source)

if(MINGW)
  # MinGW names DLLs libX.dll by default; keep the same file name as MSVC.
  set_target_properties(bergamot_jni PROPERTIES PREFIX "")
endif()

if(CMAKE_SYSTEM_NAME STREQUAL "Linux")
  target_link_options(bergamot_jni PRIVATE -static-libstdc++ -static-libgcc -Wl,--exclude-libs,ALL -Wl,--no-undefined)
elseif(APPLE)
  target_link_options(bergamot_jni PRIVATE "LINKER:-exported_symbol,_Java_*")
endif()
