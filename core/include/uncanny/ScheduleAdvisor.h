#pragma once

#include <cstddef>
#include <string_view>

namespace uncanny {

// One of tomorrow's calendar events, already stripped of anything identifying
// beyond what the scoring needs.
struct CalendarEvent {
  std::string_view title;
  // Minutes from midnight of the day being assessed. Ignored when all_day.
  int start_minutes = 0;
  bool all_day = false;
  // The event has a location, i.e. it probably needs a commute.
  bool has_location = false;
};

struct KeywordWeight {
  std::string_view keyword;
  // How much this word raises both intensity and urgency, in [0, 1].
  double weight = 0.0;
};

// Everything tunable about the assessment. The keyword table is data, so the
// platform layer can load it from JSON and ship new words without a release.
struct ScheduleConfig {
  const KeywordWeight* keywords = nullptr;
  std::size_t keyword_count = 0;
  // Timed-event count at which the day is "packed".
  double dense_day_events = 6.0;
  // A first event at or before early_start_minutes is maximally demanding; at
  // or after late_start_minutes it demands nothing.
  int early_start_minutes = 480;  // 08:00
  int late_start_minutes = 720;   // 12:00
  // Minutes of slack between must-be-up-by and the first event below which the
  // morning is tight regardless of what the events are.
  double tight_slack_minutes = 90.0;
  double density_share = 0.35;
  double first_event_share = 0.25;
  double keyword_share = 0.30;
  double commute_share = 0.10;
};

enum class DayBucket {
  kCalm,       // intensity < 1/3
  kModerate,   // 1/3 .. 2/3
  kDemanding,  // > 2/3
};

struct DayAssessment {
  // How much the day ahead asks of the sleeper, in [0, 1].
  double day_intensity = 0.0;
  // How unforgiving the morning is, in [0, 1]. Drives whether the smart window
  // gets any slack at all.
  double urgency = 0.0;
  // Start of the first timed event, or -1 when the day has none.
  int first_event_minutes = -1;
  int timed_event_count = 0;
};

// Default keyword table and shares. Referenced, not copied: the returned
// config points at static storage.
const ScheduleConfig& defaultScheduleConfig() noexcept;

// Largest weight of any configured keyword occurring in `title`, matched
// case-insensitively as a substring so "Flight BA284" and "flights" both hit.
double keywordWeight(std::string_view title, const ScheduleConfig& config) noexcept;

// Pure function: tomorrow's events plus the hard wake deadline (minutes from
// midnight) become an intensity and an urgency.
DayAssessment assessDay(const CalendarEvent* events, std::size_t count, int must_be_up_by_minutes,
                        const ScheduleConfig& config) noexcept;

DayBucket bucketOf(double day_intensity) noexcept;

}  // namespace uncanny
