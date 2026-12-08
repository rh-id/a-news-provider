# Android JNI smoke bridge for bergamot-translator (spike for a-news-provider #72).
#
# Two supported configurations:
#   1. From the bergamot root CMakeLists (-DCOMPILE_JNI_SMOKE=on): the parent
#      tree already defines bergamot-translator (plus marian, ssplit,
#      sentencepiece, intgemm, onnx-sgemm, pcre2); we just link against it.
#   2. Standalone (AGP externalNativeBuild points at this CMakeLists.txt): pull
#      in the parent bergamot tree ourselves, then link. The parent's own
#      COMPILE_JNI_SMOKE hook is guarded by `NOT TARGET bergamot_jni`, so this
#      does not recurse.
#
# The shared library expects ANDROID_STL=c++_static (set by the outer build).
cmake_minimum_required(VERSION 3.18)
project(bergamot_jni_bridge LANGUAGES CXX)

if(NOT TARGET bergamot-translator)
  add_subdirectory(${CMAKE_CURRENT_LIST_DIR}/.. ${CMAKE_BINARY_DIR}/bergamot-tree)
endif()

if(NOT TARGET bergamot_jni)
  find_library(ANDROID_LOG_LIB log)
  add_library(bergamot_jni SHARED ${CMAKE_CURRENT_LIST_DIR}/bergamot_jni.cpp)
  target_link_libraries(bergamot_jni
    PRIVATE
      bergamot-translator
      ${ANDROID_LOG_LIB})
endif()
