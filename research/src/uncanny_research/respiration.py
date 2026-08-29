"""Respiratory rate, confidence and variability from the envelope (E1.3).

Autocorrelation rather than an FFT peak: the breathing envelope is a sharp,
non-sinusoidal pulse train, so its spectrum spreads across harmonics while its
autocorrelation still has one clean peak at the cycle length.
"""

from __future__ import annotations

from dataclasses import dataclass

import numpy as np

from uncanny_research.params import Params


@dataclass(frozen=True)
class RateEstimate:
    rate_bpm: float
    confidence: float
    variability: float

    def trusted(self, params: Params) -> bool:
        return self.confidence >= params.confidence_threshold


def autocorrelation(envelope: np.ndarray) -> np.ndarray:
    """Unbiased-ish normalised autocorrelation, ``acf[0] == 1``."""
    x = envelope - envelope.mean()
    if not np.any(x):
        return np.zeros(envelope.size)
    n = x.size
    padded = np.fft.rfft(x, n=2 * n)
    acf = np.fft.irfft(padded * np.conj(padded), n=2 * n)[:n]
    return acf / acf[0]


def _parabolic_peak(acf: np.ndarray, index: int) -> float:
    """Sub-sample peak location; at 10 Hz one lag sample is ~0.5 bpm at 14 bpm."""
    if index <= 0 or index >= acf.size - 1:
        return float(index)
    prev, here, nxt = acf[index - 1], acf[index], acf[index + 1]
    denominator = prev - 2 * here + nxt
    if denominator == 0:
        return float(index)
    return float(index + 0.5 * (prev - nxt) / denominator)


def estimate_rate(envelope: np.ndarray, params: Params) -> RateEstimate:
    """Estimate breathing rate over one epoch of envelope samples."""
    min_lag = int(round(60.0 / params.max_rate_bpm * params.envelope_rate_hz))
    max_lag = int(round(60.0 / params.min_rate_bpm * params.envelope_rate_hz))

    acf = autocorrelation(envelope)
    if acf.size <= max_lag + 1 or not np.any(acf):
        return RateEstimate(0.0, 0.0, 0.0)

    window = acf[min_lag : max_lag + 1]
    peak_index = min_lag + int(np.argmax(window))
    lag = _parabolic_peak(acf, peak_index)
    rate_bpm = 60.0 * params.envelope_rate_hz / lag

    # Confidence is peak prominence over the search band, not the raw peak: a
    # noise-driven envelope has a high but featureless autocorrelation, and only
    # prominence separates "one rhythm" from "slowly decaying noise".
    baseline = float(np.median(window))
    confidence = float(np.clip((acf[peak_index] - baseline) / (1.0 - baseline + 1e-9), 0.0, 1.0))

    return RateEstimate(
        rate_bpm=float(np.clip(rate_bpm, params.min_rate_bpm, params.max_rate_bpm)),
        confidence=confidence,
        variability=cycle_variability(envelope, lag),
    )


def cycle_variability(envelope: np.ndarray, lag: float) -> float:
    """Coefficient of variation of breath-to-breath intervals.

    Peaks are located by taking the highest sample in each nominal cycle window,
    which is robust enough at 10 Hz and needs no peak-finding library on device.
    """
    if lag <= 1 or envelope.size < 3 * lag:
        return 0.0

    step = int(round(lag))
    peaks = []
    for start in range(0, envelope.size - step, step):
        segment = envelope[start : start + step]
        peaks.append(start + int(np.argmax(segment)))

    if len(peaks) < 3:
        return 0.0
    intervals = np.diff(np.asarray(peaks, dtype=np.float64))
    mean_interval = intervals.mean()
    if mean_interval <= 0:
        return 0.0
    return float(intervals.std() / mean_interval)
