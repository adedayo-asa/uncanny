#include "uncanny/Version.h"

namespace uncanny {

std::string coreVersionString() {
  return std::to_string(kCoreVersionMajor) + "." + std::to_string(kCoreVersionMinor);
}

}  // namespace uncanny
