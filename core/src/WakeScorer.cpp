#include "uncanny/WakeScorer.h"

#include <algorithm>

namespace uncanny {
namespace {

double clamp01(double value) noexcept {
  return std::min(1.0, std::max(0.0, value));
}

}  // namespace

WakeScorer::WakeScorer() noexcept : WakeScorer(WakeWeights{}) {}

WakeScorer::WakeScorer(const WakeWeights& weights) noexcept : weights_(weights) {}

double WakeScorer::score(const WakeSample& sample, const WakeContext& context) const noexcept {
  const double window = std::max(context.window_minutes, 1.0);
  // 1 at the start of the window, 0 at the deadline: all else equal, sleep
  // longer.
  const double earliness = clamp01((window - sample.minutes_from_earliest) / window);
  const double debt =
      clamp01(context.sleep_debt_hours / std::max(weights_.debt_saturation_hours, 0.1));

  return weights_.p_light * clamp01(sample.p_light) - weights_.sleep_debt * debt * earliness -
         weights_.cycle_cut * clamp01(sample.deep_pressure) - weights_.earliness * earliness;
}

WakeDecision WakeScorer::decide(const WakeSample* lookahead, std::size_t count,
                                const WakeContext& context) const noexcept {
  WakeDecision decision;
  if (lookahead == nullptr || count == 0) {
    return decision;
  }

  const WakeSample& now = lookahead[0];
  decision.minutes_from_earliest = now.minutes_from_earliest;
  decision.score = score(now, context);

  // The deadline is a guarantee, so it outranks every other rule --- including
  // a hard-deadline morning that forbids early firing.
  if (now.minutes_from_earliest >= context.window_minutes) {
    decision.fire = true;
    decision.deadline = true;
    return decision;
  }
  // The window has not opened yet, or the day forbids slack.
  if (now.minutes_from_earliest < 0.0 || !context.allow_smart_slack) {
    return decision;
  }
  if (decision.score < weights_.fire_threshold) {
    return decision;
  }

  // Wait if any forecast point inside the window scores better; the deadline
  // path above guarantees we still fire if that better moment never arrives.
  for (std::size_t i = 1; i < count; ++i) {
    const WakeSample& ahead = lookahead[i];
    if (ahead.minutes_from_earliest > context.window_minutes) {
      continue;
    }
    if (score(ahead, context) > decision.score) {
      return decision;
    }
  }

  decision.fire = true;
  return decision;
}

}  // namespace uncanny
