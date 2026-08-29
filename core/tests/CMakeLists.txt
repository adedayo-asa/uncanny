include(FetchContent)

FetchContent_Declare(
  googletest
  GIT_REPOSITORY https://github.com/google/googletest.git
  GIT_TAG v1.15.2
)
set(gtest_force_shared_crt ON CACHE BOOL "" FORCE)

# Only the tests read the golden vectors, so the JSON dependency stays out of
# the shipped core.
FetchContent_Declare(
  nlohmann_json
  GIT_REPOSITORY https://github.com/nlohmann/json.git
  GIT_TAG v3.11.3
)

FetchContent_MakeAvailable(googletest nlohmann_json)

add_executable(uncanny_core_tests
  AudioFeatureExtractorTest.cpp
  GoldenParityTest.cpp
  ScheduleAdvisorTest.cpp
  StageEstimatorTest.cpp
  VersionTest.cpp
  WakeProfileTest.cpp
  WakeScorerTest.cpp
)

target_link_libraries(uncanny_core_tests PRIVATE
  uncanny_core
  GTest::gtest_main
  nlohmann_json::nlohmann_json
)

target_compile_definitions(uncanny_core_tests PRIVATE
  UNCANNY_GOLDEN_DIR="${CMAKE_CURRENT_SOURCE_DIR}/golden"
)

include(GoogleTest)
gtest_discover_tests(uncanny_core_tests)
