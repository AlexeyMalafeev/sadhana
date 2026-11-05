# Audio: music, chimes and mixing

Everything audible except speech is synthesised in real time by plain
Kotlin code in `core/src/main/kotlin/sadhana/core/audio/`; there are no audio
files in the app. `app/.../audio/AudioOutput.kt` streams it to the speaker.
Described as implemented in v0.1.0, plus the presets and the ambience
layers added since (unreleased).

## Signal path

```
music preset (+ ambience) × music gain ─┐            ┌─ dry ──────────────┐
                           ├─ each bus ─┤                    ├─ sum ─ limiter ─ AudioTrack
chimes × chime volume ────────────────┘            └─ send ─ reverb ────┘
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
eleven at random per practice.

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

The Indian drone instrument, played as a pair, as on a concert stage. A
single tanpura repeats the same four notes, which the user found too
repetitive, so the variety comes from what a real performance has.

- Sa on C3–E3; the first string starts on Pa (a fourth below Sa) three
  times out of four, Ma (a fifth below) otherwise. Strings: first, Sa, Sa,
  low Sa.
- Each tanpura plucks its four strings in an endless cycle, about a second
  apart with a slightly longer gap after the fourth, ±40 ms timing jitter.
  The first string is plucked at 0.8–1.0 velocity, the others at 0.6–0.95;
  each pluck also varies in brightness (the excitation's low-pass) and in
  how much jawari buzz it has (18–40%).
- The lower tanpura cycles every 4.7–5.2 s, the second, an octave higher
  and spread wider, every 4.3–4.6 s, so the two drift in and out of step
  and the combined pattern keeps changing. Each one's tempo also wanders
  ±6% over 80–150 s. The second tanpura joins after 25–50 s at 35–60% level
  (6 s fades), plays 50–110 s, and half the time rests for 30–60 s.
- Every 150–240 s the first string is retuned on both tanpuras (the old
  string rings out): from Pa to Ma (70%) or Ni, a semitone below Sa (30%),
  and back to Pa after 70–130 s.
- Every 45–100 s (first after 30–60 s) a swarmandal stroke: a quick
  glissando of six to eleven harp notes up (60%) or down across a
  pentatonic scale that fits the first string, 45–80 ms apart, sweeping
  across the stereo field, mostly in the reverb.
- Each string is a Karplus-Strong waveguide (a delay line with a gentle
  low-pass and an allpass for exact tuning), ringing for about 11 s and
  re-plucked while still ringing, excited with soft noise shaped by a
  pluck-position comb (into a preallocated buffer).
- The *jawari* buzz of the curved bridge is approximated by a soft
  saturator feeding a band-pass that sweeps from 900 Hz up to 3200 Hz after
  each pluck, mixed in at the pluck's buzz amount, then a 4.5 kHz low-pass.
- A faint reed drone (saws on low Sa and on the first string's note, fading
  in over 15–20 s, following its retuning) keeps the sound continuous.
- As Bansuri's accompaniment (`solo = false`) the first string is never
  retuned and there is no harp, so nothing clashes with the raga.

### Singing bowls (`BowlsMusic.kt`)

- Five bowls on the root, second, fifth, sixth and octave of a tonic on
  C3–F3 (no semitones, so any two blend). Bowl partials as for the chimes
  (1, 2.74, 5.18, 8.16 × f, each a beating pair), but ringing longer: the
  lowest bowl's fundamental about 22 s, the highest about 16 s.
- A strike every 7–18 s at strength 0.6–1.0 with a soft mallet; 30% of the
  time a second bowl answers 1.5–4 s later, softer. Bowls are placed left to
  right from low to high.
- Every 70–130 s (first after 40–70 s) one of the three lowest bowls is
  "sung" around its rim: its fundamental and second partial as sustained
  sine pairs 0.8 Hz apart, swelling in over 9 s, holding 12–22 s, fading
  over 12 s.
- The sparsest preset: about 8% of two-second stretches are near-silent
  while the bowls ring out.
- **Singing bowls and pad** (`BOWLS_PAD`, `pad = true`): the same bowls over
  a soft pad, for when the silences feel empty. A low root (triangle and
  sine, an octave below the lowest bowl) and three voices on the bowls'
  pitch classes (root, second, fifth, sixth) across two octaves, each two
  triangles ±6 cents and a sine through a low-pass at 950 ± 250 Hz (41 s
  LFO), never within three semitones of each other. One voice moves every
  14–24 s (9–13 s attack, 12 s release). The pad has its own random
  generator, so for the same seed the bowls play exactly as in the plain
  variant. No near-silent stretches.

### Shruti box (`ShrutiMusic.kt`)

- Free reeds on Sa (C3–E3), Pa, upper Sa and a quieter low Sa; each reed is
  two saws 3–6 cents apart (the harmonium's beating) plus a little second
  harmonic, through a low-pass.
- The bellows: every 5–7 s a quick push to full, then a slow sag to 70%.
  Loudness follows at ±10% and the filter opens with it (1300–1900 Hz), and
  a faint air hiss (band-pass at 2.4 kHz) rides on each push.
- Every 50–100 s the upper Sa reed closes or opens (8 s fades). Every few
  minutes Pa gives way to Ma for 40–70 s, as a player switching reeds would.
- **Shruti box and bells** (`SHRUTI_BELLS`, `bells = true`): the same drone
  with a soft mallet bell (partials 1, 2 and 3.98 × f, slowly beating,
  ringing 4.5 s) playing sparse melodies from Pa to Pa around the Sa two
  octaves above the drone's. Phrases of two to five notes 1–2.6 s apart,
  walking by steps of up to a third in a pentatonic scale picked per
  practice (Sa Re Ga Pa Dha, Sa Re Ma Pa Dha or Sa Re Ma Pa komal Ni),
  ending on Sa or Pa, then 7–15 s of rest; the first starts after 8–14 s.
  While the Ma reed sounds, Ga is played as Ma. The bells have their own
  random generator, so the drone is the same as in the plain variant.

### Bansuri (`BansuriMusic.kt`)

- A quiet tanpura (`TanpuraMusic` at 55% level, same Sa) under a flute
  whose Sa is an octave above (C4–E4).
- Raga-like scale, one per practice: Bhupali, Durga, Malkauns, Yaman,
  Bhairavi or Khamaj, each with its resting tones (Sa and Pa or Ma, and the
  raga's characteristic note where it has one). The flute's range is Pa
  below Sa to Pa an octave and a half above.
- Phrases of three to seven notes: a random walk of small steps (up to a
  third) leaning back towards Sa when it strays, notes of 0.6–2.2 s, the
  last moved to the nearest resting tone and held 2.5–5 s. 35% of steps
  glide (meend, about 0.2 s); the others change in 25 ms with a small breath
  accent. Phrases are separated by 5–14 s of tanpura alone; the first starts
  after 10–16 s.
- The flute: a sine with a little second and third harmonic, breath noise
  through a band-pass at twice the pitch, a breathy chiff and a 60-cent
  scoop up into the first note of a phrase, 0.18 s attack, 1 s release.
  Vibrato at 5.2 Hz grows in over about a second, on long notes only.

### Choir (`ChoirMusic.kt`)

- Four parts (bass on the root of the chord, tenor, alto, soprano in
  overlapping ranges up to two and a half octaves above a tonic on A2–D3),
  in one of the five modes.
- Each note is sung by two small sections, left and right, of three saws
  detuned up to ±13 cents. Each section goes through three formant
  band-passes (aah 730/1090/2440 Hz, oh 570/840/2410, ooh 300/870/2240) and
  drifts on its own to a new vowel every 10–22 s, gliding over a few
  seconds.
- A new chord every 14–22 s: a triad on the tonic or on degree II, III, IV,
  V or VI, returning home about half the time. The upper parts move to the
  nearest tone of the new chord, each at its own moment within 3 s (4–5 s
  attack, 5 s release); parts whose note is still in the chord hold it.

### Kalimba (`KalimbaMusic.kt`)

- Tines in a pentatonic scale (major, minor or suspended) over two octaves
  above a tonic on G3–C4, at 62–70 bpm in eighth notes.
- A two-bar pattern: an anchor low note on the downbeat, another at the
  half, and a loose line on about half of the remaining off-beat steps.
  It repeats three to six times, changing one step 40% of the time, before
  a new one; 30% of new patterns begin with a bar of rest. Timing jitter
  ±12 ms; downbeats are a little louder.
- Each tine: a sine with a weak octave and a fast-decaying partial at 5.93×
  (the tine's second mode), ringing 1.6–3.2 s (shorter higher up), with a
  tiny pluck click. Low tines sit in the middle and higher ones alternate
  left and right, as on the instrument.
- A faint drone on the tonic below and the fourth below keeps it grounded.

### Handpan (`HandpanMusic.kt`)

- A central low ding on C3–E3 and eight tone fields in a minor scale, one
  per practice: Kurd, Celtic minor or Integral.
- 66–76 bpm in sixteenth notes, in two-bar grooves: the ding on the first
  beat of each bar, the fields on about 60% of the eighth notes in a line of
  small steps, and 30% of the time a quiet ghost note just before a beat.
  A groove repeats four to eight times, changing a note 35% of the time,
  before a new one; 8% of bars are ding alone. Timing jitter ±10 ms.
- Each note: partials at 1, 2 and 3 × f (a handpan's tuned fundamental,
  octave and compound fifth), each a beating pair 0.35–1.1 Hz apart,
  ringing about 5 s (the ding 7.5 s, higher fields a little less), with a
  soft hand thump. Fields alternate left and right around the ding.

## Ambience (`Ambience.kt`)

A nature sound that plays under any preset (`Ambience`: Off, Rain, Stream,
Forest, Wind; setting `ambience`). `createMusic` wraps the preset and the
ambience in one `Music` (`Layered`), so the ambience shares the music's
fade, volume, on/off toggle and ducking, crossfades with it, and stops when
the music is turned off. The chimes follow the preset's key.

- **Rain**: a broad hiss (noise between about 400 Hz and 4.5 kHz, separate
  noise left and right), a soft low body, both swelling ±25% over 45–75 s;
  drops ticking at about 35 per second (1.8–5.5 kHz sines decaying in
  4–12 ms) and about one plip a second into a puddle (0.9–1.6 kHz, rising).
- **Stream**: mostly bubbles, which is what running water is: about 170 a
  second, short sines at 500–3200 Hz (smaller ones higher, shorter and
  quieter) decaying in 4–20 ms and rising 15–45% in pitch as they collapse.
  Their rate surges between 0.35× and 1.7× every 80–400 ms as the water
  tumbles. About two larger bubbles a second gurgle at 180–480 Hz, and a
  faint sparkle (noise at 2.5–7 kHz in random 4–15 ms flecks) sits on top.
  No steady noise bed: the first version had one, a band-pass wash, and
  sounded like wind.
- **Forest**: leaves rustling (noise between 1.4 and 5.5 kHz in slow
  gusts), a little low wind (the wind voice), and birds. Three birds are
  made up per practice, each with its own call of two to six chirps (a
  rising, falling or trilled sweep at 2.2–4.8 kHz); a call comes every
  5–16 s, from somewhere in the stereo field, mostly in the reverb.
- **Wind**: calm wind across open ground. Wide noise (separate left and
  right) through a low-pass whose cutoff (250–1150 Hz) and loudness follow
  irregular gusts: a new gust strength every 4–10 s, mostly moderate,
  approached over about 3 s, on top of a slow 90–140 s swell. A faint
  hollow tone (a narrow band-pass at 300–750 Hz) rises in pitch and
  loudness with each gust, drifting a little in the stereo field. Nothing
  changes faster than a second or two.
- Drops and bubbles come from a fixed pool of short sines (`Blips`), so
  nothing is allocated on the audio thread; when the pool is full the
  quietest is replaced.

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

`./gradlew :core:renderDemos` measures each preset over three minutes and
each ambience over 90 s (on its own, through the reverb). Before the music
volume setting, which scales the music by 0.6 by default; energy split of
the mid signal below 150 Hz / 150–1000 Hz / 1–3 kHz / above 3 kHz:

| Render | Peak | RMS | Energy split |
|---|---|---|---|
| Deep drone | −13 dBFS | −26.5 dBFS | 17 / 69 / 11 / 3% |
| Night | −14 dBFS | −26.5 dBFS | 32 / 56 / 9 / 3% |
| Tanpura | −10 dBFS | −28.5 dBFS | 3 / 32 / 37 / 27% |
| Singing bowls | −10.5 dBFS | −30.5 dBFS | 10 / 80 / 8 / 2% |
| Singing bowls and pad | −10 dBFS | −28.5 dBFS | 13 / 76 / 9 / 2% |
| Shruti box | −14.5 dBFS | −27.5 dBFS | 17 / 67 / 11 / 4% |
| Shruti box and bells | −14 dBFS | −27 dBFS | 16 / 67 / 13 / 4% |
| Bansuri | −11.5 dBFS | −28.5 dBFS | 4 / 67 / 18 / 10% |
| Choir | −11.5 dBFS | −27.5 dBFS | 3 / 71 / 21 / 5% |
| Kalimba | −14.5 dBFS | −29 dBFS | 21 / 66 / 11 / 3% |
| Handpan | −12.5 dBFS | −28.5 dBFS | 12 / 78 / 8 / 2% |
| Rain (ambience) | −21 dBFS | −36.5 dBFS | 2 / 18 / 29 / 51% |
| Stream (ambience) | −15.5 dBFS | −37.5 dBFS | 9 / 59 / 22 / 10% |
| Wind (ambience) | −20.5 dBFS | −38 dBFS | 19 / 60 / 16 / 5% |
| Forest (ambience) | −22 dBFS | −40 dBFS | 0 / 6 / 25 / 69% |
| Chimes (sequence, music off) | −12 dBFS | −32 dBFS | 4 / 76 / 15 / 5% |

No NaNs, no sample-to-sample jumps over 0.2 (clicks; the largest is 0.11,
in the tanpura). The ambiences sit 8–12 dB below the presets, so they stay
underneath. The bowls are the sparsest preset and have near-silent
stretches between strikes; every other preset is continuous. On a Mac the JVM renders 160–260× faster than real time;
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
3. Render it (`RenderDemos` picks it up through `playable`), check the
   levels, jumps and energy split against the table above, and convert a sample for the
   user (`AGENTS.md`).
4. Update this file and the Settings description in `docs/ui.md`.
