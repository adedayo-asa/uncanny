"""Offline DSP research sandbox for Uncanny.

Algorithms are prototyped and validated here against reference data, then the
frozen parameter set is ported to ``core/`` in C++ (see EXECUTION.md, epic 1).
"""

from uncanny_research.audio import load_mono

__all__ = ["load_mono"]
