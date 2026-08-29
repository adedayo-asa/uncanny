#include <gtest/gtest.h>

#include "uncanny/Version.h"

TEST(Version, ReportsMajorMinor) {
  EXPECT_EQ(uncanny::coreVersionString(), "0.1");
}
