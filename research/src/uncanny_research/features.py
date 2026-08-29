"""Per-epoch feature vector (E1.3 + E1.7).

This is the *only* thing that leaves the audio path: one `EpochFeatures` per 30
seconds, ~10 floats. Raw audio is never persisted or uploaded (ADR 0003), so
every downstream stage — sleep staging, wake scoring, the morning report — is
built on these numbers alone.

`core/AudioFeatureExtractor` is a direct port of this module; the golden vectors
in `core/tests/golden/` are generated from it.
"""

from __future__ import annotations

from dataclasses import asdict, dataclass

import numpy as np

from uncanny_research.envelope import band_envelope, breathing_envelope, envelope_entropy
from uncanny_research.params import Params
from uncanny_research.respiration import estimate_rate


@dataclass(frozen=True)
class EpochFeatures:
    rate_bpm: float
    confidence: float
    variability: float
    envelope_entropy: float
    ambient_dbfs: float
    movement_energy: float
    snore_density: float
    snore: bool
    disturbance: bool

    def as_dict(self) -> dict[str, float | bool]:
        return asdict(self)


def snore_density(samples: np.ndarray, breathing: np.ndarray, params: Params) -> float:
    """Fraction of the epoch spent in low-band bursts locked to inspiration.

    Both conditions matter: loud low-band frames alone are a truck outside, and
    phase-locking to the breathing envelope is what makes them snoring.
    """
    low = band_envelope(samples, params.snore_band_low_hz, params.snore_band_high_hz, params)
    n = min(low.size, breathing.size)
    if n < 4:
        return 0.0
    low, breathing = low[:n], breathing[:n]

    floor = float(np.median(low))
    if floor <= 0:
        return 0.0
    bursts = low > params.snore_burst_ratio_threshold * floor
    if not bursts.any():
        return 0.0

    # Phase lock: bursts must coincide with the loud half of the breath cycle.
    inspiration = breathing > np.median(breathing)
    locked = np.logical_and(bursts, inspiration).sum()
    if locked < 0.5 * bursts.sum():
        return 0.0
    return float(bursts.mean())


def disturbance_flag(samples: np.ndarray, params: Params) -> bool:
    """True for speech, traffic or impulsive noise rather than breathing.

    Two independent triggers: energy sitting in the 1.5-6 kHz band where breath
    turbulence has almost none, or a high crest factor, which catches thumps and
    door slams that are broadband but brief.
    """
    x = samples.astype(np.float64)
    rms = float(np.sqrt(np.mean(x**2)))
    if rms <= 0:
        return False

    high = band_envelope(
        samples, params.disturbance_band_low_hz, params.disturbance_band_high_hz, params
    )
    breath_band = band_envelope(samples, params.band_low_hz, params.band_high_hz, params)
    denominator = float(np.mean(breath_band)) + 1e-12
    ratio = float(np.mean(high)) / denominator

    crest_db = 20.0 * np.log10(float(np.max(np.abs(x))) / rms + 1e-12)
    return bool(
        ratio > params.disturbance_ratio_threshold or crest_db > params.disturbance_crest_threshold
    )


def movement_energy(samples: np.ndarray, params: Params) -> float:
    """Variability of short-term loudness, a proxy for rolling over / rustling."""
    frame = max(1, int(0.1 * params.sample_rate_hz))
    usable = samples.size - (samples.size % frame)
    if usable < 2 * frame:
        return 0.0
    frames = samples[:usable].astype(np.float64).reshape(-1, frame)
    loudness = np.sqrt((frames**2).mean(axis=1))
    mean = float(loudness.mean())
    if mean <= 0:
        return 0.0
    return float(loudness.std() / mean)


def extract_epoch(samples: np.ndarray, params: Params) -> EpochFeatures:
    """Reduce one epoch of audio to its feature vector."""
    envelope = breathing_envelope(samples, params)
    estimate = estimate_rate(envelope, params)
    rms = float(np.sqrt(np.mean(samples.astype(np.float64) ** 2)))
    density = snore_density(samples, envelope, params)

    return EpochFeatures(
        rate_bpm=estimate.rate_bpm,
        confidence=estimate.confidence,
        variability=estimate.variability,
        envelope_entropy=envelope_entropy(envelope),
        ambient_dbfs=20.0 * np.log10(rms + 1e-12),
        movement_energy=movement_energy(samples, params),
        snore_density=density,
        snore=density >= params.snore_density_threshold,
        disturbance=disturbance_flag(samples, params),
    )


def extract_night(samples: np.ndarray, params: Params) -> list[EpochFeatures]:
    """Split a whole recording into epochs and reduce each one."""
    step = params.epoch_samples
    epochs = samples.size // step
    return [extract_epoch(samples[i * step : (i + 1) * step], params) for i in range(epochs)]


__all__ = ["EpochFeatures", "extract_epoch", "extract_night"]
