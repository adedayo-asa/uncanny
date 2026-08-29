import numpy as np
import pytest

from uncanny_research.features import extract_epoch, extract_night
from uncanny_research.params import load_params
from uncanny_research.synth import BreathingSpec, synthesize

PARAMS = load_params()


def test_epoch_features_on_a_clean_clip():
    features = extract_epoch(synthesize(BreathingSpec(rate_bpm=14.0)), PARAMS)
    assert features.rate_bpm == pytest.approx(14.0, abs=1.0)
    assert features.confidence >= PARAMS.confidence_threshold
    assert not features.snore
    assert not features.disturbance
    assert features.ambient_dbfs < 0.0


def test_night_is_split_into_whole_epochs():
    audio = synthesize(BreathingSpec(duration_s=95.0))
    assert len(extract_night(audio, PARAMS)) == 3


def test_snoring_is_detected_and_quiet_breathing_is_not():
    for seed in range(5):
        snoring = extract_epoch(synthesize(BreathingSpec(seed=seed, snore=True)), PARAMS)
        quiet = extract_epoch(synthesize(BreathingSpec(seed=seed)), PARAMS)
        assert snoring.snore
        assert snoring.snore_density > quiet.snore_density
        assert not quiet.snore


def test_speech_and_impulsive_noise_raise_the_disturbance_flag():
    speech = extract_epoch(
        synthesize(BreathingSpec(disturbances=[(5.0, 3.0), (20.0, 2.0)])), PARAMS
    )
    thump = extract_epoch(
        synthesize(BreathingSpec(disturbances=[(12.0, 0.05)], disturbance_level=0.9)), PARAMS
    )
    assert speech.disturbance
    assert thump.disturbance


def test_a_fan_is_not_a_disturbance():
    for seed in range(5):
        assert not extract_epoch(
            synthesize(BreathingSpec(seed=seed, noise_level=0.05)), PARAMS
        ).disturbance


def test_movement_energy_rises_with_rustling():
    still = extract_epoch(synthesize(BreathingSpec(seed=1, jitter=0.0)), PARAMS)
    moving = extract_epoch(
        synthesize(BreathingSpec(seed=1, jitter=0.0, disturbances=[(10.0, 0.2), (18.0, 0.2)])),
        PARAMS,
    )
    assert moving.movement_energy > still.movement_energy


def test_silence_is_reported_without_crashing():
    features = extract_epoch(np.zeros(PARAMS.epoch_samples, dtype=np.float32), PARAMS)
    assert features.confidence == 0.0
    assert features.snore_density == 0.0
    assert not features.disturbance
