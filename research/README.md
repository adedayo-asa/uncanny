# Research sandbox

Offline environment for prototyping and validating the signal pipeline before any of it is
written in C++. The flow is deliberate: prove an algorithm here against reference data, freeze
its parameters to `params/v1.json`, export golden vectors to `core/tests/golden/`, and only then
port it to `core/`.

## Setup

```bash
python3 -m venv .venv && source .venv/bin/activate
pip install -e ".[dev]"
pytest
```

## Adding recordings

Drop night recordings in `research/data/<night-id>/`:

```
research/data/2026-08-29-night/
  audio.wav          # 16 kHz mono preferred; anything soundfile reads works
  reference.csv      # timestamp_s,breaths_per_minute — belt trace or manual annotation
  notes.md           # room, devices, partner present, fan, window open, anything unusual
```

`research/data/` is gitignored and stays gitignored. These are recordings of people sleeping;
see [DATA.md](./DATA.md) before collecting any.

## The Python/C++ contract

`params/v1.json` is the only place DSP constants are written by hand. Everything downstream is
generated from it:

```bash
python scripts/export_golden.py   # regenerates the header and the golden vectors
```

- `core/include/uncanny/DspConstants.h` — filter coefficients and thresholds, generated.
- `core/tests/golden/{filter,rate,detrend}_vectors.json` — inputs and expected outputs.

`tests/test_golden_export.py` fails if the checked-in artefacts drift from the JSON, and
`core/tests/GoldenParityTest.cpp` fails if the C++ port drifts from these outputs, so changing a
constant without regenerating breaks CI on both sides.

Two consequences worth knowing before editing the prototype:

- **The reference is causal.** No `sosfiltfilt`, no lookahead, no whole-night normalisation —
  anything the streaming extractor cannot do at 3 a.m. with 30 seconds of history cannot go in
  here either.
- **Parity tolerance is 1e-9 absolute on envelope samples and 1e-6 on estimator outputs.** Both
  sides run the same arithmetic in float64, so only summation order should differ. A failure at
  this tolerance means a real algorithmic divergence, not drift; loosening the tolerance to make
  it pass defeats the purpose of the vectors. Golden inputs are float64: the on-device path is
  float32, which alone shifts the envelope by ~5e-9 relative and would mask genuine differences.
