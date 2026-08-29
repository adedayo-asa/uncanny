"""Audio loading helpers shared by notebooks and tests."""

from __future__ import annotations

from pathlib import Path

import numpy as np
import soundfile as sf
from scipy.signal import resample_poly, spectrogram

TARGET_SAMPLE_RATE = 16_000


def load_mono(path: str | Path, sample_rate: int = TARGET_SAMPLE_RATE) -> np.ndarray:
    """Load an audio file as mono float32 at ``sample_rate``.

    Downmixing and resampling happen here rather than in each notebook so every
    experiment sees identical input conditioning to the on-device pipeline.
    """
    samples, source_rate = sf.read(str(path), dtype="float32", always_2d=True)
    mono = samples.mean(axis=1)

    if source_rate != sample_rate:
        mono = resample_poly(mono, sample_rate, source_rate).astype(np.float32)

    return mono


def spectrogram_db(
    samples: np.ndarray,
    sample_rate: int = TARGET_SAMPLE_RATE,
    window_seconds: float = 0.064,
) -> tuple[np.ndarray, np.ndarray, np.ndarray]:
    """Return ``(frequencies, times, power_db)`` for ``samples``.

    Breathing energy sits below ~2 kHz, so the default window is long enough to
    resolve it while staying short enough to keep snore bursts visible.
    """
    nperseg = int(window_seconds * sample_rate)
    frequencies, times, power = spectrogram(
        samples, fs=sample_rate, nperseg=nperseg, noverlap=nperseg // 2
    )
    return frequencies, times, 10.0 * np.log10(power + 1e-12)
