"""Generate the C++ DSP constants and the golden vectors (E1.4).

Run from anywhere:

    python research/scripts/export_golden.py

Outputs, all checked in:

  core/include/uncanny/DspConstants.h   filter coefficients + thresholds
  core/tests/golden/filter_vectors.json audio -> band envelope, analytic inputs
  core/tests/golden/rate_vectors.json   envelope -> rate/confidence/variability

The filter vectors use analytic inputs (sums of amplitude-modulated sines) so the
C++ test can regenerate the exact same audio without porting numpy's RNG; the
rate vectors carry the envelope itself, which is small at 10 Hz.

`research/params/v1.json` is the single source of truth. Nothing here is
hand-tuned: change the JSON, re-run, and the C++ side follows.
"""

from __future__ import annotations

import json
import shutil
import subprocess
from pathlib import Path

import numpy as np

from uncanny_research.envelope import (
    band_envelope,
    band_sos,
    breathing_envelope,
    detrend,
    envelope_entropy,
    smoothing_sos,
)
from uncanny_research.params import Params, load_params
from uncanny_research.respiration import estimate_rate
from uncanny_research.synth import BreathingSpec, synthesize

REPO_ROOT = Path(__file__).resolve().parents[2]
HEADER_PATH = REPO_ROOT / "core" / "include" / "uncanny" / "DspConstants.h"
GOLDEN_DIR = REPO_ROOT / "core" / "tests" / "golden"

#: Analytic filter-stage cases: (name, duration_s, [(carrier_hz, amplitude)], am_hz, am_depth).
FILTER_CASES: list[tuple[str, float, list[tuple[float, float]], float, float]] = [
    ("silence", 6.0, [], 0.0, 0.0),
    ("dc_offset", 6.0, [(0.0, 0.5)], 0.0, 0.0),
    ("mains_hum_50hz", 6.0, [(50.0, 0.3)], 0.0, 0.0),
    ("in_band_400hz", 6.0, [(400.0, 0.2)], 0.0, 0.0),
    ("in_band_am_0p25hz", 20.0, [(400.0, 0.2)], 0.25, 1.0),
    ("breath_like_two_tone", 20.0, [(220.0, 0.1), (700.0, 0.05)], 0.2, 0.8),
    ("snore_band_110hz", 10.0, [(110.0, 0.25)], 0.3, 1.0),
    ("high_band_3khz", 10.0, [(3000.0, 0.2)], 0.0, 0.0),
    ("mixed_bands", 20.0, [(120.0, 0.1), (500.0, 0.1), (2500.0, 0.1)], 0.2, 0.5),
    ("clipping_loud", 6.0, [(300.0, 1.0), (900.0, 1.0)], 0.0, 0.0),
]

#: Estimator-stage cases: BreathingSpec kwargs, chosen to cover the hard cases.
RATE_CASES: list[tuple[str, dict[str, object]]] = [
    ("clean_10bpm", {"rate_bpm": 10.0, "jitter": 0.0}),
    ("clean_12bpm", {"rate_bpm": 12.0, "jitter": 0.0}),
    ("clean_14bpm", {"rate_bpm": 14.0, "jitter": 0.0}),
    ("clean_16bpm", {"rate_bpm": 16.0, "jitter": 0.0}),
    ("clean_18bpm", {"rate_bpm": 18.0, "jitter": 0.0}),
    ("jitter_low_13bpm", {"rate_bpm": 13.0, "jitter": 0.03, "seed": 1}),
    ("jitter_high_15bpm", {"rate_bpm": 15.0, "jitter": 0.12, "seed": 2}),
    ("fan_14bpm", {"rate_bpm": 14.0, "noise_level": 0.02, "seed": 3}),
    ("loud_fan_14bpm", {"rate_bpm": 14.0, "noise_level": 0.05, "seed": 4}),
    ("partner_13_vs_17bpm", {"rate_bpm": 13.0, "partner_rate_bpm": 17.0, "seed": 5}),
    (
        "partner_loud_11_vs_19bpm",
        {
            "rate_bpm": 11.0,
            "partner_rate_bpm": 19.0,
            "partner_level": 0.04,
            "seed": 6,
        },
    ),
    ("snoring_12bpm", {"rate_bpm": 12.0, "snore": True, "seed": 7}),
    ("quiet_snoring_16bpm", {"rate_bpm": 16.0, "snore": True, "snore_level": 0.05, "seed": 8}),
    ("speech_burst_14bpm", {"rate_bpm": 14.0, "disturbances": [(5.0, 3.0)], "seed": 9}),
    (
        "speech_heavy_14bpm",
        {
            "rate_bpm": 14.0,
            "disturbances": [(2.0, 6.0), (15.0, 8.0)],
            "seed": 10,
        },
    ),
    (
        "thump_14bpm",
        {
            "rate_bpm": 14.0,
            "disturbances": [(12.0, 0.05)],
            "disturbance_level": 0.9,
            "seed": 11,
        },
    ),
    ("faint_breathing_15bpm", {"rate_bpm": 15.0, "breath_level": 0.01, "seed": 12}),
    ("out_of_window_slow", {"rate_bpm": 6.0, "jitter": 0.0, "seed": 13}),
    ("out_of_window_fast", {"rate_bpm": 26.0, "jitter": 0.0, "seed": 14}),
    (
        "everything_at_once",
        {
            "rate_bpm": 13.0,
            "jitter": 0.06,
            "noise_level": 0.03,
            "partner_rate_bpm": 18.0,
            "snore": True,
            "disturbances": [(20.0, 2.0)],
            "seed": 15,
        },
    ),
]


def analytic_signal(
    duration_s: float,
    components: list[tuple[float, float]],
    am_hz: float,
    am_depth: float,
    params: Params,
) -> np.ndarray:
    """Reproducible test audio: AM-modulated sines, no RNG involved."""
    n = int(duration_s * params.sample_rate_hz)
    t = np.arange(n, dtype=np.float64) / params.sample_rate_hz
    signal = np.zeros(n, dtype=np.float64)
    for carrier_hz, amplitude in components:
        signal += amplitude * (
            np.ones(n) if carrier_hz == 0.0 else np.sin(2 * np.pi * carrier_hz * t)
        )
    if am_hz > 0.0 and am_depth > 0.0:
        signal *= 1.0 - am_depth + am_depth * 0.5 * (1.0 - np.cos(2 * np.pi * am_hz * t))
    return signal


def _sos_rows(sos: np.ndarray) -> list[list[float]]:
    # scipy rows are [b0, b1, b2, a0, a1, a2] with a0 == 1; drop a0.
    return [[float(v) for v in (row[0], row[1], row[2], row[4], row[5])] for row in sos]


def _biquad_literal(rows: list[list[float]]) -> str:
    body = ",\n".join("    {{{}}}".format(", ".join(f"{v:.17g}" for v in row)) for row in rows)
    return "{\n" + body + ",\n}"


def render_header(params: Params) -> str:
    bands = {
        "kBreathBand": band_sos(params.band_low_hz, params.band_high_hz, params),
        "kSnoreBand": band_sos(params.snore_band_low_hz, params.snore_band_high_hz, params),
        "kDisturbanceBand": band_sos(
            params.disturbance_band_low_hz, params.disturbance_band_high_hz, params
        ),
        "kSmoothing": smoothing_sos(params),
    }

    lines = [
        "// GENERATED FILE -- do not edit.",
        "//",
        "// Produced by research/scripts/export_golden.py from research/params/v1.json.",
        "// Re-run that script after changing the parameter file; a Python test fails if",
        "// this header drifts out of sync with the JSON.",
        "#pragma once",
        "",
        "#include <cstddef>",
        "",
        "namespace uncanny::dsp {",
        "",
        "// One second-order section of a cascaded IIR filter, a0 normalised to 1.",
        "struct Biquad {",
        "  double b0;",
        "  double b1;",
        "  double b2;",
        "  double a1;",
        "  double a2;",
        "};",
        "",
        f"constexpr int kParamsVersion = {params.version};",
        f"constexpr int kSampleRateHz = {params.sample_rate_hz};",
        f"constexpr double kEnvelopeRateHz = {params.envelope_rate_hz:.17g};",
        f"constexpr int kEnvelopeDecimation = {params.envelope_decimation};",
        f"constexpr double kEpochSeconds = {params.epoch_seconds:.17g};",
        f"constexpr int kEpochSamples = {params.epoch_samples};",
        f"constexpr int kEpochEnvelopeSamples = "
        f"{params.epoch_samples // params.envelope_decimation};",
        f"constexpr double kMinRateBpm = {params.min_rate_bpm:.17g};",
        f"constexpr double kMaxRateBpm = {params.max_rate_bpm:.17g};",
        f"constexpr double kConfidenceThreshold = {params.confidence_threshold:.17g};",
        f"constexpr double kSnoreBurstRatioThreshold = {params.snore_burst_ratio_threshold:.17g};",
        f"constexpr double kSnoreDensityThreshold = {params.snore_density_threshold:.17g};",
        f"constexpr double kDisturbanceRatioThreshold = {params.disturbance_ratio_threshold:.17g};",
        f"constexpr double kDisturbanceCrestThresholdDb = "
        f"{params.disturbance_crest_threshold:.17g};",
        "",
    ]

    for name, sos in bands.items():
        rows = _sos_rows(np.asarray(sos))
        lines.append(f"constexpr Biquad {name}[{len(rows)}] = {_biquad_literal(rows)};")
        lines.append(f"constexpr std::size_t {name}Sections = {len(rows)};")
        lines.append("")

    lines += ["}  // namespace uncanny::dsp", ""]
    return "\n".join(lines)


def build_filter_vectors(params: Params) -> dict[str, object]:
    vectors = []
    for name, duration_s, components, am_hz, am_depth in FILTER_CASES:
        audio = analytic_signal(duration_s, components, am_hz, am_depth, params)
        vectors.append(
            {
                "name": name,
                "duration_s": duration_s,
                "components": [[carrier, amplitude] for carrier, amplitude in components],
                "am_hz": am_hz,
                "am_depth": am_depth,
                "breath_envelope": band_envelope(
                    audio, params.band_low_hz, params.band_high_hz, params
                ).tolist(),
                "snore_envelope": band_envelope(
                    audio, params.snore_band_low_hz, params.snore_band_high_hz, params
                ).tolist(),
                "disturbance_envelope": band_envelope(
                    audio, params.disturbance_band_low_hz, params.disturbance_band_high_hz, params
                ).tolist(),
            }
        )
    return {
        "params_version": params.version,
        "sample_rate_hz": params.sample_rate_hz,
        "vectors": vectors,
    }


def build_rate_vectors(params: Params) -> dict[str, object]:
    vectors = []
    for name, kwargs in RATE_CASES:
        spec = BreathingSpec(duration_s=params.epoch_seconds, **kwargs)  # type: ignore[arg-type]
        envelope = breathing_envelope(synthesize(spec), params)
        estimate = estimate_rate(envelope, params)
        vectors.append(
            {
                "name": name,
                "reference_rate_bpm": spec.rate_bpm,
                "envelope": envelope.tolist(),
                "rate_bpm": estimate.rate_bpm,
                "confidence": estimate.confidence,
                "variability": estimate.variability,
                "envelope_entropy": envelope_entropy(envelope),
            }
        )
    return {"params_version": params.version, "vectors": vectors}


def build_detrend_vectors(params: Params) -> dict[str, object]:
    """Small explicit cases for the detrender, which is easy to get subtly wrong."""
    inputs = [
        [0.0, 0.0, 0.0, 0.0],
        [1.0, 2.0, 3.0, 4.0, 5.0],
        [5.0, 4.0, 3.0, 2.0, 1.0],
        [0.0, 1.0, 0.0, -1.0, 0.0, 1.0, 0.0, -1.0],
        [2.5],
    ]
    return {
        "params_version": params.version,
        "vectors": [
            {"input": values, "output": detrend(np.asarray(values, dtype=np.float64)).tolist()}
            for values in inputs
        ],
    }


def _clang_format(path: Path) -> None:
    """Keep the generated header inside the repo's format check."""
    binary = shutil.which("clang-format")
    if binary is None:
        print("warning: clang-format not found, generated header left unformatted")
        return
    subprocess.run([binary, "-i", str(path)], check=True)


def main() -> None:
    params = load_params()
    GOLDEN_DIR.mkdir(parents=True, exist_ok=True)

    HEADER_PATH.write_text(render_header(params))
    _clang_format(HEADER_PATH)
    for filename, payload in (
        ("filter_vectors.json", build_filter_vectors(params)),
        ("rate_vectors.json", build_rate_vectors(params)),
        ("detrend_vectors.json", build_detrend_vectors(params)),
    ):
        (GOLDEN_DIR / filename).write_text(json.dumps(payload, indent=2) + "\n")

    print(f"wrote {HEADER_PATH.relative_to(REPO_ROOT)}")
    print(f"wrote {len(FILTER_CASES)} filter, {len(RATE_CASES)} rate vectors")


if __name__ == "__main__":
    main()
