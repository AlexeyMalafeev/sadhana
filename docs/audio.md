# Audio: music, chimes and mixing

Everything audible except speech is synthesised in real time by plain
Kotlin code in `core/src/main/kotlin/sadhana/core/audio/`; there are no audio
files in the app. `app/.../audio/AudioOutput.kt` streams it to the speaker.
Described as implemented in v0.1.0.

## Signal path

```
music preset × music gain ─┐            ┌─ dry ──────────────┐
                           ├─ each bus ─┤                    ├─ sum ─ limiter ─ AudioTrack
chimes × chime volume ─────┘            └─ send ─ reverb ────┘
```

- Every voice writes into a `Bus`: a stereo dry signal and a stereo reverb
  send, each voice with its own send amount.
- `Mixer` (`Mixer.kt`) renders in blocks of 256 samples. It mixes the
  current music, an outgoing one while crossfading between presets, and the
  active chimes, through one shared reverb, then a peak limiter (instant
  attack, about 300 ms release, ceiling 0.9) and a hard clip at ±1.
- Music gain is the product of: the preset fade (in over 8 s at the start
  of a practice, out over 8 s at the end), music on/off, ducking (×0.45 while
  the voice speaks, reached in 0.3 s and released over 1.2 s) and the music
  volume setting (60% by default). With the music off the preset isn't
  rendered at all once its level has faded, which saves battery.
- `AudioOutput` uses the device's native sample rate (typically 48 kHz;
  48 kHz if the device reports something outside 22–96 kHz), opens a stereo
  32-bit float `AudioTrack` (usage media, content type music) and runs
  `Mixer.render` in 1024-frame chunks on a dedicated thread at audio
  priority. Any exception there is logged and ends the audio without
  crashing the app.
- Thread safety: `Mixer`'s volume, enable and duck fields are `@Volatile`;
  `startMusic`, `stopMusic` and `chime` post commands to a lock-free queue
  that the audio thread drains before each chunk.

## Building blocks (`Dsp.kt`, `Voices.kt`, `Reverb.kt`)

- `Osc`: sine (table lookup), triangle and polyBLEP band-limited saw.
- `Svf`: Zavalishin's state-variable filter (low-pass output, band-pass in
  `band`); coefficients set once per block.
- `Env`: exponential approach to 1 (attack) or 0 (release); times are
  roughly the time to get within 5%.
- `Lfo`: slow sine, stepped once per block.
- `Rng`: xorshift64*, allocation-free, seeded per preset.
- `PadVoice`: several oscillators (`OscSpec`: wave, frequency ratio for
  detune, gain) summed through a low-pass, with an envelope, pan and send.
  Optional automatic release after a hold, a cutoff sweep, and a start delay
  so sequenced notes can begin mid-block.
- `BellVoice`: struck metal. Inharmonic sine partials with exponential
  decays; each partial can be a pair a few tenths of a hertz to a few hertz
  apart, which gives singing bowls their slow beating. A 4 ms attack and an
  optional burst of soft noise for the mallet.
- `WindVoice`: noise through a band-pass whose centre (650 ± 400 Hz),
  loudness and pan drift on slow LFOs (29–53 s).
- `Reverb`: Freeverb (eight damped combs and four allpasses per channel),
  room size 0.9, damping 0.35: a long soft tail.

## The presets

Each is a `Music` class: `render(bus, n)` plus `root`, the MIDI note of its
tonic. Every practice starts a new instance with a new random seed, so key,
mode and details change each time. `MusicPreset.SHUFFLE` picks one of the
three at random per practice.

### Deep drone (`DroneMusic.kt`, the default)

- **Key and mode**: tonic D2, E2, F2, G2 or A2 (73–110 Hz); mode Dorian,
  Aeolian, Phrygian, Lydian or Mixolydian.
- **Ground**: four sustained voices on the current ground degree: the root
  (three saws detuned −6, 0, +7 cents, plus a quiet sine an octave below),
  the fifth, the octave, and a soft triangle an octave and a fifth up. One
  shared low-pass breathes on two LFOs: 650 Hz ± 250 (47 s) ± 90 (13 s).
  The cutoff is set to let harmonics through, because phone speakers barely
  reproduce the fundamentals.
- **Wandering**: after 100–170 s the ground moves to degree IV, V, VI or VII,
  stays 50–90 s, comes home, and stays 120–200 s; each move crossfades over
  12 s.
- **Pads**: three voices (triangle, saw and sine) on chord tones 1, 3, 5, 7
  or 9 of the current ground, one to three octaves above the root, never on
  the same note or a semitone apart. One is replaced every 9–18 s (8–12 s
  attack, 10 s release). Cutoff 1400 ± 400 Hz (31 s LFO).
- **Shimmer**: up to three very quiet high sines (three octaves above the
  root, on scale tones), each fading in over 14 s, holding 10–30 s and
  fading out over 14 s, mostly in the reverb.
- **Bells**: every 10–32 s a soft bell three octaves up on scale degrees 1,
  2, 3, 5, 6 or the octave above; 35% of the time a second one follows within
  1.4 s.
- **Air**: the wind voice, very quiet.

### Night (`NightMusic.kt`)

After the "Night" theme of the user's Everlasting Summer text RPG
(`~/code/everlasting-summer-textrpg-cl/js/audio.js`, `T.night`).

- Minor key on E3–B3; 52 bpm; an 8-bar cycle with one chord every 2 bars.
- Five progressions: i–VI–III–VII (the original: Am9, Fmaj7, Cmaj7, Gsus4 in
  A minor), i–iv–VI–v, i–III–VI–VII, i–VII–VI–iv, i–VI–iv–v, with m9, m7,
  maj7, add9, sus2 and sus4 colours. A new one is picked at random every two
  cycles, from the third cycle on.
- Each chord: four pad notes of three detuned saws whose filter opens from
  700 to 1500 Hz over the first 60% of the chord (1.4 s attack, 2.2 s
  release), and a triangle-and-sine bass an octave below.
- Every bar: one to three bells from the minor pentatonic an octave above
  the tonic, on random eighth notes.

### Tanpura (`TanpuraMusic.kt`)

The Indian drone instrument.

- Sa on C3–E3; the first string is Pa (a fourth below Sa) three times out of
  four, Ma (a fifth below) otherwise. Strings: first, Sa, Sa, low Sa.
- Plucked in an endless cycle of 4.6–5.2 s: the four strings about a second
  apart, with a slightly longer gap after the fourth, ±30 ms timing jitter
  and 0.75–1.0 velocity.
- Each string is a Karplus-Strong waveguide (a delay line with a gentle
  low-pass and an allpass for exact tuning), ringing for about 11 s and
  re-plucked while still ringing, excited with soft noise shaped by a
  pluck-position comb.
- The *jawari* buzz of the curved bridge is approximated by a soft
  saturator feeding a band-pass that sweeps from 900 Hz up to 3200 Hz after
  each pluck, mixed in at 30%, then a 4.5 kHz low-pass.
- A faint reed drone (saws on low Sa and on the first string's note, fading
  in over 15–20 s) keeps the sound continuous between plucks.

## Chimes

All chimes are tuned to the music: the bowl's fundamental is the music's
tonic moved by octaves into 280–470 Hz (D4 with the music off).

| Chime | Sound |
|---|---|
| Start | singing bowl: partials 1, 2.74, 5.18, 8.16 × f, each a beating pair (0.9–3.4 Hz), ringing 9 s / 5.5 s / 3.2 s / 1.8 s, with a soft mallet |
| End | the same bowl a fourth lower and softer |
| Switch | a small bright bell (tingsha-like partials, two octaves up, 3 s) |
| Tick | a tiny bell, very short; Sun Salutation movements when the voice is off |
| Finish | three start-bowls 2.8 s apart |

## Levels

`./gradlew :core:renderDemos` measures each preset over three minutes. At
v0.1.0 (before the music volume setting, which scales the music by 0.6 by
default):

| Render | Peak | RMS |
|---|---|---|
| Deep drone | −13 dBFS | −26.5 dBFS |
| Night | −14 dBFS | −26.5 dBFS |
| Tanpura | −9 dBFS | −28 dBFS |
| Chimes (sequence, music off) | −12 dBFS | −32 dBFS |

No NaNs, no sample-to-sample jumps over 0.2 (clicks). Spectra: the drone
has about 5% of its energy below 100 Hz and the rest in 100–1000 Hz; Night
is mostly 100–1000 Hz; the tanpura is the brightest, with about half its
energy in 1–3 kHz. On a Mac the JVM renders 160–260× faster than real time;
the user has practised with it on their phone with no playback problems
reported.

Keep new presets near these levels, check them on a phone speaker (which
loses everything below about 150 Hz), and send the user samples: nobody on
the dev side can judge the sound.

## Adding a preset

1. Write a class implementing `Music` in `core/.../audio/`: schedule notes by
   sample time inside `render`, keep voices in lists and drop finished ones
   with `renderAll`, keep allocation out of per-sample loops.
2. Add it to `MusicPreset` (label and one-line description, shown in
   Settings), to `MusicPreset.playable` and to `createMusic`.
3. Add it to `RenderDemos` (automatic through `playable`), render, check the
   levels and spectrum against the table above, and convert a sample for the
   user (`AGENTS.md`).
4. Update this file and the Settings description in `docs/ui.md`.
