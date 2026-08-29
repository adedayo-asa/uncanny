#include "uncanny/ScheduleAdvisor.h"

#include <algorithm>

namespace uncanny {
namespace {

double clamp01(double value) noexcept {
  return std::min(1.0, std::max(0.0, value));
}

char lower(char c) noexcept {
  return (c >= 'A' && c <= 'Z') ? static_cast<char>(c - 'A' + 'a') : c;
}

bool containsFolded(std::string_view haystack, std::string_view needle) noexcept {
  if (needle.empty() || needle.size() > haystack.size()) {
    return false;
  }
  const std::size_t last = haystack.size() - needle.size();
  for (std::size_t start = 0; start <= last; ++start) {
    std::size_t i = 0;
    while (i < needle.size() && lower(haystack[start + i]) == lower(needle[i])) {
      ++i;
    }
    if (i == needle.size()) {
      return true;
    }
  }
  return false;
}

// Starting table only: the platform layer is expected to override it from
// config so new words do not need a release.
constexpr KeywordWeight kDefaultKeywords[] = {
    {"flight", 1.00},  {"airport", 0.90},      {"interview", 0.90}, {"exam", 0.85},
    {"surgery", 0.85}, {"presentation", 0.70}, {"deadline", 0.60},  {"wedding", 0.60},
    {"train", 0.55},   {"dentist", 0.40},      {"meeting", 0.35},   {"standup", 0.30},
    {"gym", 0.30},     {"class", 0.30},
};

}  // namespace

const ScheduleConfig& defaultScheduleConfig() noexcept {
  static const ScheduleConfig config = [] {
    ScheduleConfig c;
    c.keywords = kDefaultKeywords;
    c.keyword_count = sizeof(kDefaultKeywords) / sizeof(kDefaultKeywords[0]);
    return c;
  }();
  return config;
}

double keywordWeight(std::string_view title, const ScheduleConfig& config) noexcept {
  double best = 0.0;
  for (std::size_t i = 0; i < config.keyword_count; ++i) {
    const KeywordWeight& entry = config.keywords[i];
    if (entry.weight > best && containsFolded(title, entry.keyword)) {
      best = entry.weight;
    }
  }
  return clamp01(best);
}

DayAssessment assessDay(const CalendarEvent* events, std::size_t count, int must_be_up_by_minutes,
                        const ScheduleConfig& config) noexcept {
  DayAssessment assessment;
  if (events == nullptr) {
    count = 0;
  }

  double keyword_max = 0.0;
  bool commute = false;
  for (std::size_t i = 0; i < count; ++i) {
    const CalendarEvent& event = events[i];
    keyword_max = std::max(keyword_max, keywordWeight(event.title, config));
    if (event.all_day) {
      continue;
    }
    ++assessment.timed_event_count;
    if (assessment.first_event_minutes < 0 ||
        event.start_minutes < assessment.first_event_minutes) {
      assessment.first_event_minutes = event.start_minutes;
    }
    commute = commute || event.has_location;
  }

  const double density = clamp01(static_cast<double>(assessment.timed_event_count) /
                                 std::max(config.dense_day_events, 1.0));

  // No timed event at all: nothing about the clock is demanding.
  double first_event_pressure = 0.0;
  if (assessment.first_event_minutes >= 0) {
    const double span =
        static_cast<double>(std::max(config.late_start_minutes - config.early_start_minutes, 1));
    first_event_pressure = clamp01((static_cast<double>(config.late_start_minutes) -
                                    static_cast<double>(assessment.first_event_minutes)) /
                                   span);
  }

  assessment.day_intensity =
      clamp01(config.density_share * density + config.first_event_share * first_event_pressure +
              config.keyword_share * keyword_max + config.commute_share * (commute ? 1.0 : 0.0));

  // Urgency is about the deadline, not the workload: a single 06:00 flight is
  // the most urgent morning there is even though the day is nearly empty.
  double slack_pressure = 0.0;
  if (assessment.first_event_minutes >= 0) {
    const double slack =
        static_cast<double>(assessment.first_event_minutes - must_be_up_by_minutes);
    slack_pressure = clamp01(1.0 - slack / std::max(config.tight_slack_minutes, 1.0));
  }
  assessment.urgency = clamp01(std::max(keyword_max, slack_pressure));
  return assessment;
}

DayBucket bucketOf(double day_intensity) noexcept {
  if (day_intensity > 2.0 / 3.0) {
    return DayBucket::kDemanding;
  }
  if (day_intensity >= 1.0 / 3.0) {
    return DayBucket::kModerate;
  }
  return DayBucket::kCalm;
}

}  // namespace uncanny
