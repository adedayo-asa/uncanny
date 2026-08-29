cmake_minimum_required(VERSION 3.22)
project(uncanny_core LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_CXX_EXTENSIONS OFF)

option(UNCANNY_CORE_BUILD_TESTS "Build uncanny_core unit tests" ON)

add_library(uncanny_core STATIC
  src/Version.cpp
)

target_include_directories(uncanny_core PUBLIC include)

target_compile_options(uncanny_core PRIVATE
  -Wall -Wextra -Wpedantic -Werror
)

if(UNCANNY_CORE_BUILD_TESTS AND NOT ANDROID AND NOT IOS)
  enable_testing()
  add_subdirectory(tests)
endif()
