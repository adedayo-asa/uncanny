import dataclasses
import json

import pytest

from uncanny_research.params import PARAMS_DIR, Params, load_params


def test_v1_loads():
    params = load_params(1)
    assert params.version == 1
    assert params.sample_rate_hz == 16_000


def test_json_and_dataclass_stay_in_sync():
    raw = json.loads((PARAMS_DIR / "v1.json").read_text())
    fields = {field.name for field in dataclasses.fields(Params)}
    assert set(raw) == fields


def test_derived_values():
    params = load_params()
    assert params.epoch_samples == 480_000
    assert params.envelope_decimation == 1_600


def test_band_is_ordered_and_inside_nyquist():
    params = load_params()
    assert 0 < params.band_low_hz < params.band_high_hz < params.sample_rate_hz / 2
    assert params.min_rate_bpm < params.max_rate_bpm


def test_missing_version_raises():
    with pytest.raises(FileNotFoundError):
        load_params(99)
