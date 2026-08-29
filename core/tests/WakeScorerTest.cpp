#include <gtest/gtest.h>

#include <vector>

#include "uncanny/WakeScorer.h"

namespace {

using uncanny::WakeContext;
using uncanny::WakeDecision;
using uncanny::WakeSample;
using uncanny::WakeScorer;

WakeContext window(double minutes = 30.0) {
  WakeContext context;
  context.window_minutes = minutes;
  return context;
}

WakeSample sample(double minutes, double p_light, double deep_pressure = 0.0) {
  WakeSample s;
  s.minutes_from_earliest = minutes;
  s.p_light = p_light;
  s.deep_pressure = deep_pressure;
  return s;
}

WakeDecision decide(const WakeScorer& scorer, const std::vector<WakeSample>& samples,
                    const WakeContext& context) {
  return scorer.decide(samples.data(), samples.size(), context);
}

TEST(WakeScorer, FiresInLightSleepInsideTheWindow) {
  const WakeScorer scorer;
  const WakeDecision decision =
      decide(scorer, {sample(10.0, 0.9), sample(20.0, 0.3), sample(28.0, 0.2)}, window());
  EXPECT_TRUE(decision.fire);
  EXPECT_FALSE(decision.deadline);
  EXPECT_DOUBLE_EQ(decision.minutes_from_earliest, 10.0);
}

TEST(WakeScorer, NeverFiresBeforeTheWindowOpens) {
  const WakeScorer scorer;
  const WakeDecision decision = decide(scorer, {sample(-5.0, 1.0)}, window());
  EXPECT_FALSE(decision.fire);
}

TEST(WakeScorer, FiresAtTheDeadlineWhenNoGoodMomentExists) {
  const WakeScorer scorer;
  // Deep sleep for the whole window: no epoch is worth firing on.
  for (double t = 0.0; t < 30.0; t += 5.0) {
    const WakeDecision waiting = decide(scorer, {sample(t, 0.05, 0.9)}, window());
    EXPECT_FALSE(waiting.fire) << "fired early at t=" << t;
  }
  const WakeDecision deadline = decide(scorer, {sample(30.0, 0.05, 0.9)}, window());
  EXPECT_TRUE(deadline.fire);
  EXPECT_TRUE(deadline.deadline);
}

TEST(WakeScorer, WaitsWhenABetterMomentIsForecastInsideTheWindow) {
  const WakeScorer scorer;
  const WakeDecision decision = decide(scorer, {sample(5.0, 0.6), sample(12.0, 1.0)}, window());
  EXPECT_FALSE(decision.fire);
}

TEST(WakeScorer, DoesNotWaitForABetterMomentBeyondTheDeadline) {
  const WakeScorer scorer;
  const WakeDecision decision = decide(scorer, {sample(25.0, 0.9), sample(45.0, 1.0)}, window());
  EXPECT_TRUE(decision.fire);
  EXPECT_FALSE(decision.deadline);
}

TEST(WakeScorer, HardDeadlineMorningsNeverFireEarlyButStillFireOnTime) {
  const WakeScorer scorer;
  WakeContext context = window();
  context.allow_smart_slack = false;

  EXPECT_FALSE(decide(scorer, {sample(10.0, 1.0)}, context).fire);

  const WakeDecision deadline = decide(scorer, {sample(30.0, 1.0)}, context);
  EXPECT_TRUE(deadline.fire);
  EXPECT_TRUE(deadline.deadline);
}

TEST(WakeScorer, DeepSleepIsPenalisedRelativeToLightSleep) {
  const WakeScorer scorer;
  const WakeContext context = window();
  EXPECT_GT(scorer.score(sample(10.0, 0.9, 0.0), context),
            scorer.score(sample(10.0, 0.9, 1.0), context));
}

TEST(WakeScorer, AllElseEqualLaterScoresHigher) {
  const WakeScorer scorer;
  const WakeContext context = window();
  EXPECT_GT(scorer.score(sample(25.0, 0.8), context), scorer.score(sample(5.0, 0.8), context));
}

TEST(WakeScorer, SleepDebtBiasesTowardsFiringLater) {
  const WakeScorer scorer;
  WakeContext rested = window();
  WakeContext in_debt = window();
  in_debt.sleep_debt_hours = 4.0;

  const WakeSample early = sample(5.0, 0.9);
  EXPECT_LT(scorer.score(early, in_debt), scorer.score(early, rested));

  // A borderline-good early moment that fires for a rested sleeper should not
  // fire for a sleep-deprived one.
  EXPECT_TRUE(decide(scorer, {early}, rested).fire);
  EXPECT_FALSE(decide(scorer, {early}, in_debt).fire);
}

TEST(WakeScorer, WeightsAreInjectable) {
  uncanny::WakeWeights weights;
  weights.fire_threshold = 0.95;
  const WakeScorer strict(weights);
  EXPECT_DOUBLE_EQ(strict.weights().fire_threshold, 0.95);
  EXPECT_FALSE(decide(strict, {sample(10.0, 0.9)}, window()).fire);
}

TEST(WakeScorer, EmptyLookaheadDoesNotFire) {
  const WakeScorer scorer;
  EXPECT_FALSE(scorer.decide(nullptr, 0, window()).fire);
  const std::vector<WakeSample> none;
  EXPECT_FALSE(scorer.decide(none.data(), 0, window()).fire);
}

}  // namespace
