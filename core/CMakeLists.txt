cmake_minimum_required(VERSION 3.22)
project(uncanny_core LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_CXX_EXTENSIONS OFF)

option(UNCANNY_CORE_BUILD_TESTS "Build uncanny_core unit tests" ON)

add_library(uncanny_core STATIC
  src/AudioFeatureExtractor.cpp
  src/BandEnvelope.cpp
  src/ScheduleAdvisor.cpp
  src/StageEstimator.cpp
  src/Version.cpp
  src/WakeProfile.cpp
  src/WakeScorer.cpp
)

target_include_directories(uncanny_core PUBLIC include)

target_compile_options(uncanny_core PRIVATE
  -Wall -Wextra -Wpedantic -Werror
)

if(NOT ANDROID AND NOT IOS)
  # Host-only harness for running a recording through the real extractor.
  add_executable(feature_dump tools/feature_dump.cpp)
  target_link_libraries(feature_dump PRIVATE uncanny_core)
  target_compile_options(feature_dump PRIVATE -Wall -Wextra -Wpedantic -Werror)
endif()

if(UNCANNY_CORE_BUILD_TESTS AND NOT ANDROID AND NOT IOS)
  enable_testing()
  add_subdirectory(tests)
endif()
