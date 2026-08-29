# Sleep recording data

## Rules

1. **Nothing in `research/data/` is ever committed.** It is gitignored; keep it that way.
2. **Informed consent from everyone audible**, in writing, before recording. That includes a
   partner sharing the bed, not just the primary subject.
3. **Record provenance for every night**: who, which device, room conditions, and the consent
   record. A night without provenance is not usable for validation.
4. **Deletion on request is unconditional** — if a subject asks, the night is deleted from every
   machine that holds it.
5. Recordings live on the machine that produced them. Do not sync them to shared storage.

## Why this matters beyond ethics

The product's core privacy promise is that audio is analysed on-device and never stored. If
development practice does not hold that line, the promise is not credible.

## Provenance template

```markdown
# 2026-08-29-night
- Subject(s): <name(s)>, consent recorded <date/location of record>
- Device: <phone model, Android version>, placement: <bedside table, 60cm from head>
- Room: <window open, fan on, partner present, pets>
- Reference signal: <chest belt model / manual annotation of N clips>
- Anything unusual: <woke at 03:00, alcohol, illness, travel>
```
