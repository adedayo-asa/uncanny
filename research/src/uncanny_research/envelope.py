"""Breathing envelope extraction (E1.2).

Pipeline, all constants from `research/params/v1.json`:

    16 kHz mono -> bandpass 100-1000 Hz -> rectify -> lowpass 1 Hz
                -> decimate to 10 Hz -> detrend

The bandpass keeps breath turbulence while rejecting mains hum and most room
tone; the 10 Hz envelope is 1600x smaller than the audio, which is what makes a
whole night cheap to process and means no audio has to be kept.

Filtering is deliberately *causal* (`sosfilt`, not `sosfiltfilt`). On device the
extractor sees a stream and cannot look ahead, so the offline reference must not
either -- otherwise the C++ port could never match these numbers.
"""

from __future__ import annotations

import numpy as np
from scipy.signal import butter, sosfilt

from uncanny_research.params import Params


def bandpass_sos(params: Params) -> np.ndarray:
    """Second-order sections for the breathing band."""
    return band_sos(params.band_low_hz, params.band_high_hz, params)


def band_sos(low_hz: float, high_hz: float, params: Params) -> np.ndarray:
    nyquist = 0.5 * params.sample_rate_hz
    return butter(
        params.band_order,
        [low_hz / nyquist, min(high_hz / nyquist, 0.99)],
        btype="bandpass",
        output="sos",
    )


def smoothing_sos(params: Params) -> np.ndarray:
    """Second-order sections for the envelope smoother."""
    nyquist = 0.5 * params.sample_rate_hz
    return butter(2, params.envelope_smoothing_hz / nyquist, btype="lowpass", output="sos")


def band_envelope(samples: np.ndarray, low_hz: float, high_hz: float, params: Params) -> np.ndarray:
    """Rectified, smoothed, decimated envelope of one band. No detrending."""
    banded = sosfilt(band_sos(low_hz, high_hz, params), samples.astype(np.float64))
    smoothed = sosfilt(smoothing_sos(params), np.abs(banded))
    return smoothed[:: params.envelope_decimation]


def breathing_envelope(samples: np.ndarray, params: Params) -> np.ndarray:
    """Return the detrended breathing envelope at ``params.envelope_rate_hz``."""
    # Plain decimation is safe here: the signal is already lowpassed well below
    # the new Nyquist, and it keeps the C++ port allocation-free.
    return detrend(band_envelope(samples, params.band_low_hz, params.band_high_hz, params))


def detrend(envelope: np.ndarray) -> np.ndarray:
    """Remove mean and linear trend so slow level drift can't fake a breath cycle."""
    if envelope.size < 2:
        return envelope - envelope.mean() if envelope.size else envelope
    x = np.arange(envelope.size, dtype=np.float64)
    slope, intercept = np.polyfit(x, envelope, 1)
    return envelope - (slope * x + intercept)


def envelope_entropy(envelope: np.ndarray) -> float:
    """Spectral entropy of the envelope, normalised to [0, 1].

    Low entropy means one dominant breathing rhythm; high entropy means the
    envelope is noise-like, which is the main "don't trust this epoch" signal
    that isn't already covered by estimator confidence.

    Normalisation is by the total bin count, not the count of non-zero bins: an
    occasional bin landing exactly on zero would otherwise shift the divisor and
    make the value irreproducible across FFT implementations.
    """
    if envelope.size < 4:
        return 1.0
    spectrum = np.abs(np.fft.rfft(envelope - envelope.mean())) ** 2
    total = spectrum.sum()
    if total <= 0:
        return 1.0
    p = spectrum / total
    if p.size < 2:
        return 1.0
    nonzero = p[p > 0]
    return float(-(nonzero * np.log(nonzero)).sum() / np.log(p.size))
