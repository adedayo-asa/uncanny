cmake_minimum_required(VERSION 3.22)
project(uncanny_jni LANGUAGES CXX)

# The shared, platform-independent core. Same sources as the iOS build and the
# host test build, so algorithm behaviour cannot diverge per platform.
add_subdirectory(${CMAKE_CURRENT_SOURCE_DIR}/../../../../../core core_build)

add_library(uncanny_jni SHARED CoreBridge.cpp)

target_link_libraries(uncanny_jni PRIVATE uncanny_core log)
