import numpy as np
import soundfile as sf

from uncanny_research.audio import TARGET_SAMPLE_RATE, load_mono, spectrogram_db


def test_load_mono_downmixes_and_resamples(tmp_path):
    source_rate = 48_000
    duration_s = 1.0
    t = np.linspace(0, duration_s, int(source_rate * duration_s), endpoint=False)
    stereo = np.stack([np.sin(2 * np.pi * 220 * t), np.sin(2 * np.pi * 220 * t)], axis=1)

    path = tmp_path / "tone.wav"
    sf.write(path, stereo.astype(np.float32), source_rate)

    mono = load_mono(path)

    assert mono.ndim == 1
    assert abs(len(mono) - TARGET_SAMPLE_RATE) <= 1
    assert mono.dtype == np.float32


def test_spectrogram_db_peaks_at_tone_frequency():
    t = np.arange(TARGET_SAMPLE_RATE, dtype=np.float32) / TARGET_SAMPLE_RATE
    tone = np.sin(2 * np.pi * 220 * t).astype(np.float32)

    frequencies, times, power_db = spectrogram_db(tone)

    assert power_db.shape == (len(frequencies), len(times))
    peak_frequency = frequencies[power_db.mean(axis=1).argmax()]
    assert abs(peak_frequency - 220) < 20
