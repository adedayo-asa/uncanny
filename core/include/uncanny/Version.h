#pragma once

#include <string>

namespace uncanny {

// Version of the shared signal-processing core. Bump the minor version when
// algorithm behaviour changes in a way that invalidates stored features.
constexpr int kCoreVersionMajor = 0;
constexpr int kCoreVersionMinor = 1;

std::string coreVersionString();

}  // namespace uncanny
