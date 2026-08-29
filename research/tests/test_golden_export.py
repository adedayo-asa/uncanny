"""The checked-in C++ constants and golden vectors must match the parameter file.

If this fails, `research/params/v1.json` was changed without re-running
`python research/scripts/export_golden.py`, so the C++ core and the Python
prototype are no longer the same algorithm.
"""

import json

import numpy as np
import pytest
from export_golden import (
    GOLDEN_DIR,
    HEADER_PATH,
    RATE_CASES,
    analytic_signal,
    build_detrend_vectors,
    build_filter_vectors,
    build_rate_vectors,
    render_header,
)

from uncanny_research.params import load_params

PARAMS = load_params()


def as_float(token: str) -> float | None:
    try:
        return float(token.rstrip(",};"))
    except ValueError:
        return None


def test_header_matches_params():
    generated = render_header(PARAMS).split()
    # The checked-in copy is clang-formatted; compare on tokens, not whitespace.
    checked_in = HEADER_PATH.read_text().split()
    assert len(generated) == len(checked_in)
    for a, b in zip(checked_in, generated, strict=True):
        expected, actual = as_float(a), as_float(b)
        if expected is None or actual is None:
            assert a == b
        else:
            assert expected == pytest.approx(actual, rel=1e-9, abs=1e-12)


def assert_payload_matches(checked_in: object, generated: object, where: str) -> None:
    """Compare two golden payloads: structure exactly, floats to 1e-9 relative.

    Bit-exact equality is not portable --- a different numpy/scipy build reorders
    vectorised sums and shifts filtered samples in the last couple of digits, so
    an exact comparison fails on CI while passing locally. The tolerance matches
    the one the C++ parity tests use: tighter than that and near-zero envelope
    samples, where the absolute floor decides, fail on some numpy builds while
    passing on others.
    """
    if isinstance(checked_in, dict):
        assert isinstance(generated, dict)
        assert checked_in.keys() == generated.keys(), where
        for key in checked_in:
            assert_payload_matches(checked_in[key], generated[key], f"{where}.{key}")
    elif isinstance(checked_in, list):
        assert isinstance(generated, list)
        assert len(checked_in) == len(generated), where
        for i, (a, b) in enumerate(zip(checked_in, generated, strict=True)):
            assert_payload_matches(a, b, f"{where}[{i}]")
    elif isinstance(checked_in, float) or isinstance(generated, float):
        assert checked_in == pytest.approx(generated, rel=1e-9, abs=1e-12), where
    else:
        assert checked_in == generated, where


def test_golden_files_are_up_to_date():
    for filename, payload in (
        ("filter_vectors.json", build_filter_vectors(PARAMS)),
        ("rate_vectors.json", build_rate_vectors(PARAMS)),
        ("detrend_vectors.json", build_detrend_vectors(PARAMS)),
    ):
        checked_in = json.loads((GOLDEN_DIR / filename).read_text())
        assert_payload_matches(checked_in, payload, filename)


def test_rate_vectors_cover_every_case():
    vectors = json.loads((GOLDEN_DIR / "rate_vectors.json").read_text())["vectors"]
    assert [v["name"] for v in vectors] == [name for name, _ in RATE_CASES]
    assert all(len(v["envelope"]) == 300 for v in vectors)


def test_analytic_signal_is_reproducible():
    a = analytic_signal(2.0, [(400.0, 0.2)], 0.25, 1.0, PARAMS)
    b = analytic_signal(2.0, [(400.0, 0.2)], 0.25, 1.0, PARAMS)
    np.testing.assert_array_equal(a, b)
    assert a.size == 2 * PARAMS.sample_rate_hz
