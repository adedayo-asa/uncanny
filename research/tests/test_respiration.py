import numpy as np
import pytest

from uncanny_research.envelope import breathing_envelope
from uncanny_research.params import load_params
from uncanny_research.respiration import autocorrelation, estimate_rate
from uncanny_research.synth import BreathingSpec, synthesize

PARAMS = load_params()


def test_autocorrelation_starts_at_one():
    x = np.random.default_rng(0).normal(size=128)
    assert autocorrelation(x)[0] == pytest.approx(1.0)


def test_autocorrelation_peaks_at_the_period():
    period = 25
    x = np.sin(2 * np.pi * np.arange(500) / period)
    acf = autocorrelation(x)
    assert int(np.argmax(acf[10:40])) + 10 == pytest.approx(period, abs=1)


@pytest.mark.parametrize("rate_bpm", [10.0, 12.0, 14.0, 16.0, 18.0])
def test_rate_is_recovered_from_clean_synthetic_breathing(rate_bpm):
    spec = BreathingSpec(rate_bpm=rate_bpm, duration_s=30.0, jitter=0.0)
    estimate = estimate_rate(breathing_envelope(synthesize(spec), PARAMS), PARAMS)
    assert estimate.trusted(PARAMS)
    assert estimate.rate_bpm == pytest.approx(rate_bpm, abs=1.0)


def test_rate_survives_a_fan_and_a_partner():
    spec = BreathingSpec(rate_bpm=13.0, duration_s=30.0, noise_level=0.02, partner_rate_bpm=17.0)
    estimate = estimate_rate(breathing_envelope(synthesize(spec), PARAMS), PARAMS)
    assert estimate.trusted(PARAMS)
    assert estimate.rate_bpm == pytest.approx(13.0, abs=2.0)


def test_speech_epoch_is_not_trusted():
    spec = BreathingSpec(duration_s=30.0, disturbances=[(2.0, 6.0), (15.0, 8.0)])
    estimate = estimate_rate(breathing_envelope(synthesize(spec), PARAMS), PARAMS)
    assert not estimate.trusted(PARAMS)


def test_silence_yields_zero_confidence():
    estimate = estimate_rate(np.zeros(300), PARAMS)
    assert estimate.confidence == 0.0
    assert estimate.rate_bpm == 0.0


def test_rate_is_clamped_to_the_physiological_window():
    for rate_bpm in (6.0, 26.0):
        spec = BreathingSpec(rate_bpm=rate_bpm, duration_s=30.0, jitter=0.0)
        estimate = estimate_rate(breathing_envelope(synthesize(spec), PARAMS), PARAMS)
        assert PARAMS.min_rate_bpm <= estimate.rate_bpm <= PARAMS.max_rate_bpm


def test_jitter_raises_variability():
    steady = BreathingSpec(rate_bpm=14.0, duration_s=30.0, jitter=0.0, seed=5)
    jittery = BreathingSpec(rate_bpm=14.0, duration_s=30.0, jitter=0.15, seed=5)
    steady_estimate = estimate_rate(breathing_envelope(synthesize(steady), PARAMS), PARAMS)
    jittery_estimate = estimate_rate(breathing_envelope(synthesize(jittery), PARAMS), PARAMS)
    assert jittery_estimate.variability > steady_estimate.variability
