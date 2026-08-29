#include <gtest/gtest.h>

#include <vector>

#include "uncanny/ScheduleAdvisor.h"
#include "uncanny/WakeProfile.h"

namespace {

using uncanny::assessDay;
using uncanny::bucketOf;
using uncanny::CalendarEvent;
using uncanny::DayAssessment;
using uncanny::DayBucket;
using uncanny::defaultScheduleConfig;
using uncanny::keywordWeight;

constexpr int kHour = 60;

CalendarEvent event(std::string_view title, int start_minutes, bool has_location = false) {
  CalendarEvent e;
  e.title = title;
  e.start_minutes = start_minutes;
  e.has_location = has_location;
  return e;
}

DayAssessment assess(const std::vector<CalendarEvent>& events, int must_be_up_by) {
  return assessDay(events.data(), events.size(), must_be_up_by, defaultScheduleConfig());
}

TEST(ScheduleAdvisor, EmptyDayIsCalmAndUnhurried) {
  const std::vector<CalendarEvent> none;
  const DayAssessment day = assessDay(none.data(), none.size(), 8 * kHour, defaultScheduleConfig());
  EXPECT_EQ(bucketOf(day.day_intensity), DayBucket::kCalm);
  EXPECT_DOUBLE_EQ(day.urgency, 0.0);
  EXPECT_EQ(day.first_event_minutes, -1);
  EXPECT_EQ(day.timed_event_count, 0);
}

TEST(ScheduleAdvisor, NullEventsBehaveLikeAnEmptyDay) {
  const DayAssessment day = assessDay(nullptr, 3, 8 * kHour, defaultScheduleConfig());
  EXPECT_DOUBLE_EQ(day.day_intensity, 0.0);
  EXPECT_EQ(day.timed_event_count, 0);
}

TEST(ScheduleAdvisor, WeekendLieInStaysCalm) {
  const DayAssessment day = assess({event("Brunch", 13 * kHour)}, 11 * kHour);
  EXPECT_EQ(bucketOf(day.day_intensity), DayBucket::kCalm);
  EXPECT_LT(day.urgency, 0.4);
}

TEST(ScheduleAdvisor, PackedDayIsDemanding) {
  const DayAssessment day = assess(
      {
          event("Standup", 9 * kHour + 30),
          event("Design review", 10 * kHour + 30, true),
          event("1:1", 12 * kHour),
          event("Client meeting", 13 * kHour + 30, true),
          event("Presentation", 15 * kHour),
          event("Retro", 16 * kHour + 30),
      },
      8 * kHour);
  EXPECT_EQ(bucketOf(day.day_intensity), DayBucket::kDemanding);
}

TEST(ScheduleAdvisor, SixAmFlightIsMaximallyUrgent) {
  const DayAssessment day = assess({event("Flight BA284 to SFO", 6 * kHour, true)}, 4 * kHour);
  EXPECT_GE(day.urgency, 0.95);
  // A single event, but a 06:00 departure with a commute is still a demanding
  // morning; the urgency is what removes the smart window's slack.
  EXPECT_EQ(bucketOf(day.day_intensity), DayBucket::kDemanding);

  const uncanny::WakeProfile profile = uncanny::wakeProfileFor(day.day_intensity, day.urgency);
  EXPECT_FALSE(profile.allow_smart_slack);
  EXPECT_EQ(profile.ramp_seconds, 180);
}

TEST(ScheduleAdvisor, TightSlackBeforeTheFirstEventRaisesUrgency) {
  const DayAssessment rushed = assess({event("Dentist", 8 * kHour, true)}, 7 * kHour + 45);
  const DayAssessment relaxed = assess({event("Dentist", 12 * kHour, true)}, 7 * kHour + 45);
  EXPECT_GT(rushed.urgency, relaxed.urgency);
  EXPECT_GE(rushed.urgency, 0.7);
}

TEST(ScheduleAdvisor, AllDayEventsCountForKeywordsButNotForTiming) {
  const DayAssessment day = assess(
      {
          [] {
            CalendarEvent e;
            e.title = "Wedding";
            e.all_day = true;
            return e;
          }(),
      },
      8 * kHour);
  EXPECT_EQ(day.timed_event_count, 0);
  EXPECT_EQ(day.first_event_minutes, -1);
  EXPECT_GT(day.day_intensity, 0.0);
  EXPECT_NEAR(day.urgency, 0.6, 1e-9);
}

TEST(ScheduleAdvisor, EarlierFirstEventIsMoreIntense) {
  const DayAssessment early = assess({event("Class", 7 * kHour)}, 6 * kHour);
  const DayAssessment late = assess({event("Class", 13 * kHour)}, 6 * kHour);
  EXPECT_GT(early.day_intensity, late.day_intensity);
}

TEST(ScheduleAdvisor, KeywordsMatchCaseInsensitivelyAndAsSubstrings) {
  const auto& config = defaultScheduleConfig();
  EXPECT_DOUBLE_EQ(keywordWeight("FLIGHT to Berlin", config), 1.0);
  EXPECT_DOUBLE_EQ(keywordWeight("Morning flights", config), 1.0);
  EXPECT_DOUBLE_EQ(keywordWeight("Coffee with Sam", config), 0.0);
}

TEST(ScheduleAdvisor, TheStrongestKeywordWins) {
  const auto& config = defaultScheduleConfig();
  EXPECT_DOUBLE_EQ(keywordWeight("Gym then interview", config), 0.9);
}

TEST(ScheduleAdvisor, KeywordTableIsConfigurableWithoutTouchingCode) {
  const uncanny::KeywordWeight keywords[] = {{"pottery", 0.9}};
  uncanny::ScheduleConfig config = defaultScheduleConfig();
  config.keywords = keywords;
  config.keyword_count = 1;

  EXPECT_DOUBLE_EQ(keywordWeight("Pottery class", config), 0.9);
  // The built-in words are gone, because the table --- not the code --- is the
  // source of truth.
  EXPECT_DOUBLE_EQ(keywordWeight("Flight to Oslo", config), 0.0);
}

TEST(ScheduleAdvisor, BucketBoundaries) {
  EXPECT_EQ(bucketOf(0.0), DayBucket::kCalm);
  EXPECT_EQ(bucketOf(0.33), DayBucket::kCalm);
  EXPECT_EQ(bucketOf(0.34), DayBucket::kModerate);
  EXPECT_EQ(bucketOf(0.66), DayBucket::kModerate);
  EXPECT_EQ(bucketOf(0.9), DayBucket::kDemanding);
}

}  // namespace
