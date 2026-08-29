"""The checked-in C++ constants and golden vectors must match the parameter file.

If this fails, `research/params/v1.json` was changed without re-running
`python research/scripts/export_golden.py`, so the C++ core and the Python
prototype are no longer the same algorithm.
"""

import json

import numpy as np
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


def test_header_matches_params():
    generated = render_header(PARAMS)
    checked_in = HEADER_PATH.read_text()
    # The checked-in copy is clang-formatted; compare on tokens, not whitespace.
    assert generated.split() == checked_in.split()


def test_golden_files_are_up_to_date():
    for filename, payload in (
        ("filter_vectors.json", build_filter_vectors(PARAMS)),
        ("rate_vectors.json", build_rate_vectors(PARAMS)),
        ("detrend_vectors.json", build_detrend_vectors(PARAMS)),
    ):
        assert json.loads((GOLDEN_DIR / filename).read_text()) == payload, filename


def test_rate_vectors_cover_every_case():
    vectors = json.loads((GOLDEN_DIR / "rate_vectors.json").read_text())["vectors"]
    assert [v["name"] for v in vectors] == [name for name, _ in RATE_CASES]
    assert all(len(v["envelope"]) == 300 for v in vectors)


def test_analytic_signal_is_reproducible():
    a = analytic_signal(2.0, [(400.0, 0.2)], 0.25, 1.0, PARAMS)
    b = analytic_signal(2.0, [(400.0, 0.2)], 0.25, 1.0, PARAMS)
    np.testing.assert_array_equal(a, b)
    assert a.size == 2 * PARAMS.sample_rate_hz
