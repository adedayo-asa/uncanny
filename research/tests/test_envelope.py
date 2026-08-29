import numpy as np
import pytest

from uncanny_research.envelope import breathing_envelope, detrend, envelope_entropy
from uncanny_research.params import load_params
from uncanny_research.synth import BreathingSpec, synthesize

PARAMS = load_params()


def test_envelope_is_decimated_to_the_configured_rate():
    audio = synthesize(BreathingSpec(duration_s=30.0))
    envelope = breathing_envelope(audio, PARAMS)
    assert envelope.size == pytest.approx(30 * PARAMS.envelope_rate_hz, abs=1)


def test_envelope_tracks_the_breath_cycle():
    spec = BreathingSpec(duration_s=60.0, rate_bpm=12.0, jitter=0.0, noise_level=0.0)
    envelope = breathing_envelope(synthesize(spec), PARAMS)
    spectrum = np.abs(np.fft.rfft(envelope))
    freqs = np.fft.rfftfreq(envelope.size, 1.0 / PARAMS.envelope_rate_hz)
    usable = freqs > 0.05
    peak_hz = freqs[usable][np.argmax(spectrum[usable])]
    assert peak_hz * 60.0 == pytest.approx(12.0, abs=1.0)


def _steady_state(envelope: np.ndarray) -> np.ndarray:
    """Drop the filter's edge transients, which are not representative."""
    return envelope[20:-20]


def test_out_of_band_tone_is_rejected():
    n = 30 * PARAMS.sample_rate_hz
    t = np.arange(n) / PARAMS.sample_rate_hz
    # Modulated so that a carrier which survives the bandpass produces a large
    # envelope swing, while a rejected one produces almost nothing.
    modulation = 0.5 * (1.0 - np.cos(2 * np.pi * 0.2 * t))
    out_of_band = (modulation * np.sin(2 * np.pi * 4000.0 * t)).astype(np.float32)
    in_band = (modulation * np.sin(2 * np.pi * 400.0 * t)).astype(np.float32)

    rejected = np.abs(_steady_state(breathing_envelope(out_of_band, PARAMS))).max()
    passed = np.abs(_steady_state(breathing_envelope(in_band, PARAMS))).max()
    assert rejected < 0.01 * passed


def test_detrend_removes_a_linear_ramp():
    ramp = np.linspace(0.0, 5.0, 100)
    assert np.abs(detrend(ramp)).max() < 1e-9


def test_entropy_is_lower_for_a_periodic_envelope_than_for_noise():
    periodic = np.sin(2 * np.pi * 0.2 * np.arange(300) / PARAMS.envelope_rate_hz)
    noise = np.random.default_rng(0).normal(size=300)
    assert envelope_entropy(periodic) < envelope_entropy(noise)


def test_short_input_is_handled():
    assert envelope_entropy(np.zeros(2)) == 1.0
    assert breathing_envelope(np.zeros(PARAMS.sample_rate_hz, dtype=np.float32), PARAMS).size > 0
