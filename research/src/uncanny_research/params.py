"""Frozen DSP constants, loaded from JSON rather than hardcoded.

`research/params/v1.json` is the single source of truth: notebooks, the Python
prototype and the C++ port in `core/` all read the same numbers, so a constant
can never drift between the offline experiment and the on-device pipeline.
"""

from __future__ import annotations

import json
from dataclasses import dataclass
from pathlib import Path

PARAMS_DIR = Path(__file__).resolve().parents[2] / "params"


@dataclass(frozen=True)
class Params:
    version: int
    sample_rate_hz: int
    band_low_hz: float
    band_high_hz: float
    band_order: int
    envelope_rate_hz: float
    envelope_smoothing_hz: float
    epoch_seconds: float
    min_rate_bpm: float
    max_rate_bpm: float
    confidence_threshold: float
    snore_band_low_hz: float
    snore_band_high_hz: float
    snore_burst_ratio_threshold: float
    snore_density_threshold: float
    disturbance_band_low_hz: float
    disturbance_band_high_hz: float
    disturbance_ratio_threshold: float
    disturbance_crest_threshold: float

    @property
    def epoch_samples(self) -> int:
        return int(self.epoch_seconds * self.sample_rate_hz)

    @property
    def envelope_decimation(self) -> int:
        return int(self.sample_rate_hz / self.envelope_rate_hz)


def load_params(version: int = 1) -> Params:
    path = PARAMS_DIR / f"v{version}.json"
    return Params(**json.loads(path.read_text()))
