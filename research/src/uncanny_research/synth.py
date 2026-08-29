"""Synthetic night audio with known ground truth.

Real nights (E1.1) are the only way to close the accuracy gate, but a generator
with a *known* breathing rate lets the estimator, the frozen parameters and the
C++ port be validated and regression-tested without any recordings. Each hard
case from the execution plan — fan, partner, snoring, speech — is a knob here.
"""

from __future__ import annotations

from dataclasses import dataclass, field

import numpy as np
from scipy.signal import butter, sosfiltfilt


@dataclass
class BreathingSpec:
    """Ground truth for a synthetic clip."""

    rate_bpm: float = 14.0
    duration_s: float = 30.0
    sample_rate_hz: int = 16_000
    #: Breath-to-breath jitter as a fraction of the cycle, i.e. respiratory variability.
    jitter: float = 0.03
    #: Broadband level of the breath sound itself.
    breath_level: float = 0.05
    #: Stationary broadband noise (fan, traffic hum).
    noise_level: float = 0.005
    #: Second sleeper at a different rate, mixed in at this level.
    partner_rate_bpm: float | None = None
    partner_level: float = 0.02
    #: Low-band periodic bursts locked to inspiration.
    snore: bool = False
    snore_level: float = 0.12
    #: Impulsive/speech-like events, as (start_s, duration_s) pairs.
    disturbances: list[tuple[float, float]] = field(default_factory=list)
    disturbance_level: float = 0.25
    seed: int = 0


def _bandlimited_noise(
    rng: np.random.Generator, n: int, low_hz: float, high_hz: float, sample_rate_hz: int
) -> np.ndarray:
    """White noise restricted to a band, so each source lands where it really does.

    Breath turbulence sits roughly in 100-1000 Hz and speech in 300-4000 Hz; if
    every source were full-band white noise the band-ratio heuristics could not
    be calibrated against this generator at all.
    """
    nyquist = 0.5 * sample_rate_hz
    sos = butter(
        4,
        [low_hz / nyquist, min(high_hz / nyquist, 0.99)],
        btype="bandpass",
        output="sos",
    )
    noise = sosfiltfilt(sos, rng.normal(0.0, 1.0, size=n))
    return noise / (noise.std() + 1e-12)


def _breath_envelope(spec: BreathingSpec, rate_bpm: float, rng: np.random.Generator) -> np.ndarray:
    """Envelope of one sleeper: a raised-cosine inspiration/expiration cycle."""
    n = int(spec.duration_s * spec.sample_rate_hz)
    period_s = 60.0 / rate_bpm

    # Jitter accumulates in phase, which is what breath-to-breath variability
    # actually looks like: cycles drift rather than each being independently long.
    phase = np.zeros(n, dtype=np.float64)
    t = np.arange(n) / spec.sample_rate_hz
    if spec.jitter > 0:
        drift = rng.normal(0.0, spec.jitter, size=int(np.ceil(spec.duration_s)) + 2)
        drift = np.interp(t, np.arange(len(drift)), drift)
    else:
        drift = np.zeros(n)
    phase = 2 * np.pi * (t / period_s + np.cumsum(drift) / spec.sample_rate_hz)

    # Inspiration is louder and shorter than expiration; squaring the raised
    # cosine sharpens it enough for the envelope to have a clear fundamental.
    return (0.5 * (1.0 - np.cos(phase))) ** 2


def synthesize(spec: BreathingSpec) -> np.ndarray:
    """Render ``spec`` to mono float32 audio."""
    rng = np.random.default_rng(spec.seed)
    n = int(spec.duration_s * spec.sample_rate_hz)
    t = np.arange(n) / spec.sample_rate_hz

    # Breath sound is band-limited noise amplitude-modulated by the envelope.
    carrier = _bandlimited_noise(rng, n, 100.0, 1000.0, spec.sample_rate_hz)
    envelope = _breath_envelope(spec, spec.rate_bpm, rng)
    audio = spec.breath_level * envelope * carrier

    if spec.partner_rate_bpm is not None:
        partner_env = _breath_envelope(spec, spec.partner_rate_bpm, rng)
        partner_carrier = _bandlimited_noise(rng, n, 100.0, 1000.0, spec.sample_rate_hz)
        audio += spec.partner_level * partner_env * partner_carrier

    if spec.snore:
        # Snoring is a low, buzzy tone gated by the loud part of inspiration.
        buzz = np.sin(2 * np.pi * 110.0 * t) + 0.5 * np.sin(2 * np.pi * 220.0 * t)
        gate = (envelope > 0.6).astype(np.float64)
        audio += spec.snore_level * gate * buzz

    for start_s, duration_s in spec.disturbances:
        begin = int(start_s * spec.sample_rate_hz)
        end = min(n, begin + int(duration_s * spec.sample_rate_hz))
        if begin >= n:
            continue
        span = end - begin
        # Speech-like: mid/high-band noise modulated at syllable rate.
        syllables = 0.5 * (1 + np.sin(2 * np.pi * 4.0 * np.arange(span) / spec.sample_rate_hz))
        speech = _bandlimited_noise(rng, span, 300.0, 4000.0, spec.sample_rate_hz)
        audio[begin:end] += spec.disturbance_level * syllables * speech

    # Fan/traffic hum: stationary and dominated by low frequencies.
    audio += spec.noise_level * _bandlimited_noise(rng, n, 40.0, 600.0, spec.sample_rate_hz)
    return audio.astype(np.float32)
