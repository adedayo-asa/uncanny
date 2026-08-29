import numpy as np
import pytest

from uncanny_research.synth import BreathingSpec, synthesize


def test_shape_and_dtype():
    audio = synthesize(BreathingSpec(duration_s=5.0))
    assert audio.dtype == np.float32
    assert audio.size == 5 * 16_000


def test_same_seed_is_deterministic():
    a = synthesize(BreathingSpec(duration_s=3.0, seed=7))
    b = synthesize(BreathingSpec(duration_s=3.0, seed=7))
    np.testing.assert_array_equal(a, b)


def test_different_seed_differs():
    a = synthesize(BreathingSpec(duration_s=3.0, seed=1))
    b = synthesize(BreathingSpec(duration_s=3.0, seed=2))
    assert not np.array_equal(a, b)


def test_breath_energy_sits_in_the_breathing_band():
    audio = synthesize(BreathingSpec(duration_s=10.0, noise_level=0.0))
    spectrum = np.abs(np.fft.rfft(audio.astype(np.float64)))
    freqs = np.fft.rfftfreq(audio.size, 1.0 / 16_000)
    in_band = spectrum[(freqs >= 100) & (freqs <= 1000)].sum()
    out_of_band = spectrum[freqs > 1500].sum()
    assert in_band > 10 * out_of_band


def test_snoring_adds_low_band_energy():
    quiet = synthesize(BreathingSpec(duration_s=10.0, seed=3))
    snoring = synthesize(BreathingSpec(duration_s=10.0, seed=3, snore=True))
    freqs = np.fft.rfftfreq(quiet.size, 1.0 / 16_000)
    # The buzz fundamental, where the added energy is concentrated.
    band = (freqs >= 105) & (freqs <= 115)
    quiet_energy = np.abs(np.fft.rfft(quiet.astype(np.float64)))[band].sum()
    snore_energy = np.abs(np.fft.rfft(snoring.astype(np.float64)))[band].sum()
    assert snore_energy > 10 * quiet_energy


@pytest.mark.parametrize("rate_bpm", [10.0, 14.0, 18.0])
def test_modulation_frequency_matches_requested_rate(rate_bpm):
    spec = BreathingSpec(rate_bpm=rate_bpm, duration_s=60.0, jitter=0.0, noise_level=0.0)
    audio = synthesize(spec)
    # Amplitude modulation is visible in the spectrum of the rectified signal.
    rectified = np.abs(audio.astype(np.float64))
    rectified -= rectified.mean()
    spectrum = np.abs(np.fft.rfft(rectified))
    freqs = np.fft.rfftfreq(rectified.size, 1.0 / 16_000)
    low = (freqs > 0.05) & (freqs < 1.0)
    peak_hz = freqs[low][np.argmax(spectrum[low])]
    assert peak_hz * 60.0 == pytest.approx(rate_bpm, abs=1.0)
