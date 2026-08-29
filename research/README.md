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
