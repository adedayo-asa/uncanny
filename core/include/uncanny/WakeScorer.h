#pragma once

#include <cstddef>

namespace uncanny {

// Weights for the PLAN.md §2.3 scoring function. Injected, never hardcoded:
// Epic 6 fits them per user against the morning check-in score.
struct WakeWeights {
  double p_light = 1.0;
  double sleep_debt = 0.5;
  double cycle_cut = 0.8;
  double earliness = 0.4;
  // Minimum score before firing early is worth it. Below this the deadline is
  // the better answer.
  double fire_threshold = 0.45;
  // Sleep debt, in hours, at which the debt penalty saturates.
  double debt_saturation_hours = 4.0;
};

// One candidate wake moment: either now or a forecast point.
struct WakeSample {
  // Minutes after `earliest`. Negative means before the window opens.
  double minutes_from_earliest = 0.0;
  // p(light or wake) from StageEstimator, measured for now and forecast ahead.
  double p_light = 0.0;
  // How costly interrupting the current cycle is, in [0, 1]. Typically
  // 1 - p_light of the preceding stretch, or a deep-sleep run length.
  double deep_pressure = 0.0;
};

struct WakeContext {
  // Length of [earliest, must_be_up_by] in minutes.
  double window_minutes = 30.0;
  // Rolling 7-night debt (Epic 3.5). Positive means under-slept.
  double sleep_debt_hours = 0.0;
  // False for a hard-deadline morning (flight, exam): no early firing at all.
  bool allow_smart_slack = true;
};

struct WakeDecision {
  bool fire = false;
  // True when this is the guaranteed deadline firing rather than a chosen
  // moment. The deadline alarm stays armed until an early alarm actually fires.
  bool deadline = false;
  double minutes_from_earliest = 0.0;
  double score = 0.0;
};

class WakeScorer {
 public:
  WakeScorer() noexcept;
  explicit WakeScorer(const WakeWeights& weights) noexcept;

  // PLAN.md §2.3:
  //   score(t) = w1*p_light - w2*debt_penalty - w3*cycle_cut - w4*earliness
  double score(const WakeSample& sample, const WakeContext& context) const noexcept;

  // `lookahead[0]` is now; the rest are forecast points inside the window,
  // ascending in time. Fires now only when now is at least as good as every
  // point ahead, and always fires once the deadline is reached.
  WakeDecision decide(const WakeSample* lookahead, std::size_t count,
                      const WakeContext& context) const noexcept;

  const WakeWeights& weights() const noexcept {
    return weights_;
  }

 private:
  WakeWeights weights_;
};

}  // namespace uncanny
