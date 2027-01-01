# Audio: music, chimes and mixing

Plain Kotlin code in `core/src/main/kotlin/sadhana/core/audio/` mixes the music,
nature sounds and chimes live. The phone synthesises all instruments. All playback works offline. `app/.../audio/AudioOutput.kt` streams it to the speaker.

## Signal path

```
music and ambience × separate gains ─┐            ┌─ dry ──────────────┐
                           ├─ each bus ─┤                    ├─ sum ─ limiter ─ AudioTrack
chimes × chime volume ────────────────┘            └─ send ─ reverb ────┘
```

- Every voice writes into a `Bus`: a stereo dry signal and a stereo reverb
  send, each voice with its own send amount.
- `Mixer` (`Mixer.kt`) renders in blocks of 256 samples. It mixes the
  current music, an outgoing one while crossfading between presets, and the
  active chimes, through one shared reverb, then a peak limiter (instant
  attack, about 300 ms release, ceiling 0.9) and a hard clip at ±1.
- The preset fade lasts 8 s in and out of a practice. Music and nature have
  separate volume settings. Both pass through the same on/off and speech
  ducking controls (×0.45 while speech plays, reached in 0.3 s and released
  over 1.2 s). Once those levels reach silence, the mixer stops rendering
  the corresponding layers.
- `AudioOutput` uses the device's native sample rate (typically 48 kHz;
  48 kHz if the device reports something outside 22.05–96 kHz), opens a stereo
  32-bit float `AudioTrack` (usage media, content type music) and runs
  `Mixer.render` in 1024-frame chunks on a dedicated thread at audio
  priority. Any exception there is logged and ends the audio without
  crashing the app.
- Thread safety: `Mixer`'s volume, enable and duck fields are `@Volatile`;
  `startMusic`, `stopMusic` and `chime` post commands to a lock-free queue
  that the audio thread drains before each chunk.

## Building blocks (`Dsp.kt`, `Voices.kt`, `Reverb.kt`, `Tuning.kt`)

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
- `Reverb`: see The reverb, below.

## The reverb (`Reverb.kt`)

One reverb serves the music, the nature sound and the chimes. Its core is
Freeverb: per channel, eight comb filters (delays of 25–37 ms that feed
back into themselves through a gentle low-pass, damping 0.35) summed and
passed through four allpasses. Around that core:

- **Pre-delay**, 20 ms: the send is delayed before it enters the combs, so
  the attack of a pluck or a strike is heard dry before its room answers.
- **Stereo input.** The left combs are fed the left send plus a quarter of
  the right, and the right combs the reverse, so the reverb of a sound
  placed to one side leans to that side (about 9 dB) instead of sitting in
  the middle. A centred sound enters at the level it had when the two
  sends were summed to mono.
- **Drifting combs.** Each comb's length moves ±0.18 ms (±8 samples at
  44.1 kHz, about half a percent) on its own sine, at sixteen different
  rates between 0.11 and 0.47 Hz, read between samples by four-point
  Hermite interpolation. A fixed comb has fixed resonances 27–40 Hz apart:
  a struck note excites the nearest ones and they ring on as a faint
  metallic pitch of the room's own, and a held note gets more or less
  reverb depending on where its pitch falls between them. Drifting spreads
  both out. The cost is a slight chorus in the tail (late reflections end
  up some cents sharp or flat), which is what "slightly" has to stay under:
  raise `MOD_DEPTH_MS` only by ear.
- **A room per preset** (`MusicPreset.room`, 0–1, the Freeverb room size:
  comb feedback 0.7 + 0.28 × room). 0.9 rings about 4.5 s (the time to
  fall 60 dB, at low frequencies; the highs go sooner). The plucked and
  struck presets, whose notes blur in so long a tail, have smaller rooms:

  | Preset | Room | Tail |
  |---|---|---|
  | Kalimba | 0.78 | about 2.6 s |
  | Handpan | 0.8 | about 2.8 s |
  | Handpan grooves | 0.75 | about 2.3 s |
  | Santoor, Custom mix | 0.8 | about 2.8 s |
  | Mehfil | 0.81 | about 2.9 s |
  | Majestic | 0.82 | about 3 s |
  | All other presets | 0.9 | about 4.5 s |

  `Mixer` sets the room when a preset starts (Shuffle is resolved first)
  and the reverb glides there over up to four seconds, so nothing clicks
  during the crossfade. The nature sound and the chimes ring in whatever
  room the current preset has; before any music has started, 0.9.

The drift follows fixed rates and starting points, not a random generator,
so the same input always gives the same output (`ReverbTest`,
`ReplayTest`). `ReverbTest` also checks the pre-delay, the tail length of a
large and a small room, the glide between them, the lean towards a
one-sided sound, and that the tail dies away.

Until v1.5.0 the reverb was plain Freeverb: no pre-delay, the two sends
summed to mono, fixed combs, room 0.9 for everything.

## Tuning and the Music lab (`Tuning.kt`)

`MusicOptions` carries five Music lab switches into `createMusic`. They are
Pure tuning, Ebb and flow, Tabla, Melodies with memory and Raga by time of
day. All default to off in the core API. The app defaults are in `ui.md`.
Pure tuning changes how a preset sounds without changing what it
plays: for one seed a preset picks the same key, scale and notes at the
same times with it on or off (it never touches the random generator), which
is what makes a fair comparison possible. `Mixer.setOptions` starts the
current preset again from its beginning with the same seed under new
options, crossfading from the old instance (3 s in, 4 s out);
`startMusic` takes the options for a new preset.

### Melody echo (`MelodyEcho.kt`)

New Bansuri, Kalimba and Santoor pieces use the filtered repeat
from Mehfil’s Courtyard. Only the flute, tines or hammered strings feed
the effect. The pad, drones, tabla and chimes retain their usual sound.
The delay is 750 ms in free time or three quarters of the tabla beat.
The repeat feeds back at 26% and returns at 16%. An extra 32% of the
melody goes to the existing room, along with the echo. To compensate,
the flute plays 2 dB lower and the tines or strings 1.5 dB lower with
echo. Solo Bansuri ignores Tabla, including its tempo. Choir and Custom
mix keep their original flute. Mehfil keeps its own balance and always uses its effect.
`DEMO_ONLY=echo ./gradlew :core:renderDemos` includes matched takes
with the effect on and off. For seed 42 the three-minute renders differ
by at most 0.4 LU after compensation. Using the six mixer seeds and
measurement window from `measureLoudness`, echo changes mean loudness
by +0.12 LU for Bansuri, +0.13 with tabla, +0.16 for Solo Bansuri,
−0.04 for Kalimba and +0.05 for Santoor. Both flute presets used Melodies
with memory. The [listening page](../tools/listening/index.html)
pairs excerpts from 0:14 to 0:49 for each instrument.

### Tabla (`Tabla.kt`, `TablaPhrases.kt`)

The Music lab **Tabla** switch is off by default. Mehfil has its own
**Percussion** switch, on by default, for tabla, cajón and shaker.
Bansuri and Night can add a pair
of Indian hand drums. The lower drum (bayan) bends in pitch as palm
pressure changes. The higher drum (dayan) rings on the tonic or gives a
short, muted tap. Each strike combines decaying membrane tones with a
brief, filtered fingertip sound. Both drums sit near the centre and send
a little sound to the room. The bayan emphasises its higher overtones
so the bend carries on speakers that reproduce little bass. The first
strokes start at 65% of their usual level. Saved Bansuri pieces without
`meteredFlute` retain their free timing and the original drum rests on replay.

Both drums take their reference pitch from the piece’s tonic (Sa).
The dayan uses the preset root, raised one octave if below 180 Hz.
The bayan sits two octaves below the dayan. Both start slightly sharp
and settle quickly. Open bass strokes also bend up or down before
returning towards Sa. Night keeps this reference across chord changes.

The drums adapt two [traditional tabla patterns](https://tonalics.com/play/tabla).
Each syllable names a stroke. A slash marks the halfway point.

- **Night** uses eight-beat Keharwa, *Dha Ge Na Ti / Na Ke Dhin Na*.
  It enters on the second chord, about 9.4 seconds in. Each cycle shares
  Night’s 52 bpm clock and lasts exactly one chord.
- **Bansuri** and saved **plain Shruti box** pieces use six-beat Dadra, *Dha Dhin Na / Dha Tin Na*.
  Bansuri opens with a minute of flute and pad, then adds tabla at
  43–50 bpm. Shruti box starts the drums after 12 seconds at 34–41 bpm.
  Shruti box and bells ignores Tabla, including on replay.

**One rhythm per piece.** The seed chooses one of eight written patterns
for the cycle length. That choice lasts for the whole piece, including
later rises and falls and saved replays. Each pattern has its own rests,
accents and two short endings. The twelve positions in a beat allow
pairs, triplets and quicker groups within the same pulse.

Each rise and fall lasts fourteen cycles. The bass marks the first beat,
then the two halves become audible. The main accents come in before
the lighter taps. Once established, the pattern repeats. In cycles
seven and nine the drummer adds a few strokes to the last beat, leading
back to the familiar first beat. Both endings keep the original strokes
in place. The pattern thins out and, except in new Bansuri pieces,
rests for one cycle. Strike
strength and timing still vary slightly from one stroke to the next.

**Sharing the beat.** New Bansuri pieces with tabla keep the first minute
free. Once the drums enter, flute phrases start on beat one or four.
The nearest of these accents must leave at least one second for a breath.
Note changes and releases land on the nearest half beat. Both players
count samples from the same entrance, so rounding never accumulates.
The flute still draws its notes, glides and vibrato independently.
After the initial build the drums keep marking both halves of the cycle
through the quiet turnaround, subject to the energy and practice rests
below. Bansuri without tabla and Solo Bansuri stay in free time.

**Following the flute.** The accompaniment includes extra light strokes in fixed places. A sustained
note can invite a few more taps, also written into the pattern. The
whole drum beat must fit under the note, starting at least a quarter
of a beat after its attack. A new flute phrase or a breath leaves the
underlying rhythm intact. Reading the note consumes no flute random
numbers.

The rise and fall continues with Ebb and flow off. With it on, energy
also controls strike strength and limits how busy the next cycle can be.
Below 0.40 the full variations drop out, below 0.32 the playing simplifies
further and below 0.26 the drums mark at most the two halves. At or below
0.18 no new strokes start.

During practice preparation, savasana and the closing 45 seconds, the mixer stops
new strikes even with Ebb and flow off. Existing strokes decay naturally.

`WithTabla` adds drums after the lead’s trim, using its own seeded random
sequence. Night and Shruti box keep their original notes and timing. Saved pieces use
`MusicPiece.tabla` for optional tabla on those three presets and for the
separate percussion setting on Mehfil. A missing field means off. Before the shared beat,
adding tabla across six seeds raised mean loudness by about
0.2 LU for each of the three presets. The trims stay
the same. `TablaTest` subtracts the lead and checks the level of the drums
alone, since the full mix changes very little even when the drums are faint.
Run
`DEMO_ONLY=tabla ./gradlew :core:renderDemos` for the three presets.
The Bansuri examples compare seed 42 with no drums, the previous timing,
the shared beat and the shared beat with echo. A second piece uses seed 207.
All use neutral energy and Melodies with memory for Bansuri. The listening
page takes 0:55 to 2:55 from each accompanied Bansuri render. In seed 42
the old loop leaves 16 seconds between strokes from 2:36 to 2:52 in the
full render. The new loop keeps the two accents four seconds apart there.

### Percussion for future presets

Keep a recognisable rhythm throughout a piece. Put most of the variety
between pieces. The approved tabla arrangements above are the reference
for how audible and busy the accompaniment should feel during practice.

- **Choose once per piece.** Write several complete patterns that suit
  the preset, each with its own quieter form, fuller form and short fills.
  Use the piece’s seed to choose one. Return to it after rests and on
  replay. Choosing a fresh reply every cycle made even good individual
  phrases sound unrelated over a minute of listening.
- **Give the listener a pulse to follow.** Keep the main accents, rests
  and return to the first beat recognisable. Write uneven spacing,
  syncopation and occasional fast groups into the recurring pattern.
  Small differences in touch and timing can make repeats feel played.
- **Develop gradually.** Establish the rhythm, add lighter strokes,
  sustain the fuller rhythm for several cycles, then thin it out.
  Place occasional fills at predictable phrase boundaries and return
  to the familiar pattern. The exact cycle length and number of
  variations can suit the new preset.
- **Accompany the lead.** Align with its pulse or chord changes where
  available. Leave room for entrances and busy passages. Longer notes
  can support quicker subdivisions in familiar places. Following every
  change in a free melody made the drums sound unsettled. Preserve the
  original lead unless the arrangement calls for a shared beat, as in
  Bansuri. Keep the percussion random sequence independent.
- **Check pitch and balance.** Give clearly ringing drums a stable
  pitch that works with the drone, scale and chord changes. Start with
  the tonic. Brief bends and muted taps can move freely. Keep the
  percussion audible on a phone while the lead remains easy to follow.
  Preserve the practice silences described above.

**Listening check.** Compare the same piece with and without drums.
Listen through a full build and cooldown with all instruments playing.
Can you anticipate the next strong beat through a fill? Does the lead
still have space? Then compare two different pieces from the preset.
Each should have its own recognisable rhythm. Short isolated loops and
average stroke counts alone missed the problem in earlier versions.

### Pure tuning

**Pure tuning** (`pureTuning`) is off by default.
Off, every note is equal-tempered (`midiToHz`), exactly as before the
switch existed. On, the presets in `MusicPreset.pureTunable` take their
frequencies from `Tuning`: five-limit just intonation against the tonic,
by semitone 1, 16/15, 9/8, 6/5, 5/4, 4/3, 45/32, 3/2, 8/5, 5/3, 9/5, 15/8.
The tonic and its octaves don't move, so the chimes are unaffected; the
other notes move by up to 18 cents (the major third 14 cents down, the
major sixth 16 down, the minor seventh 18 up). The aim is to stop thirds
and sixths beating slowly against a drone.

- **Tanpura, Bansuri, Shruti box** (strings, harp, flute, reeds, bells):
  every note against Sa.
- **Deep drone**: the ground note against the tonic; the ground's fifth,
  octave and twelfth, the pads and the shimmer against the ground they were
  started on, so each chord is pure over its own bass. Pads still sounding
  from before a ground change keep their tuning until replaced. The bells
  are tuned against the tonic.
- **Choir**: each chord's root against the tonic, each part's note against
  the chord's root when it starts. A part that holds a common tone into the
  next chord keeps its pitch, which can leave it a comma (22 cents) from
  where the new chord would put it; the sections' own detuning (up to ±13
  cents) is of that order. Expect the effect to be subtle here.
- **Singing bowls**: a chain of pure fifths (root, fifth, second, sixth:
  1, 3/2, 9/8, 27/16) rather than 5/3 for the sixth, so any two bowls still
  blend; a 5/3 sixth would sit a narrow, beating fifth above the second.
  The bowls' own partials are inharmonic, so expect little change.
- **Santoor**: every string against Sa, as the Tanpura.
- **Loops**: every note against the tonic. Its notes are long and overlap
  freely, so this is where the pure thirds and sevenths should be easiest
  to hear.
- **Mehfil** tunes pitched parts against the tonic. **Custom mix** passes
  the switch to the layers that support it.
- **Night, Kalimba, both Handpan presets, Celestial, Majestic and Mystical** ignore the switch.

## Ebb and flow (`Dynamics.kt`)

Ebb and flow follows the practice or the Listening Room's slow wave.
It defaults to on in the app and off in `MusicOptions()`.

**Energy** ranges from 0 to 1. With Ebb and flow off the mixer leaves the
energy input at `NEUTRAL` (0.5). Presets can still vary over time. Mehfil
uses its own 32-bar rise and fall, and optional tabla has its own cycles.
Pieces saved before v1.7.0 default to Ebb and flow off.

Below `HOME` (0.1), most presets settle towards the tonic. Above `PEAK`
(0.85), some add extra material. The table below gives examples.

**What moves the energy** (`EnergyWave`, owned by the `Mixer`, one per
piece, seeded from the piece's seed):

- *On its own* (`Mixer.energy` is NaN, the default: the Listening Room, and
  music on the app's start): a slow wave, the sum of two sines with periods
  of 6–10 and 3–5 minutes, between about 0.15 and 0.85, starting low and
  rising. A rare event comes every 12–25 minutes (the first after 6–14):
  usually a *bloom* (70%), the energy rising to 1 and back over 90 s, so
  the preset's peak material is heard; otherwise a *hush*, down to 0 and
  back, so it settles on the tonic for a moment.
- *Following a practice* (`Mixer.energy` set to a number): that value plus
  a ripple of at most ±0.07 from the faster sine, so a five-minute Yin hold
  doesn't stand still. `SessionController` sets it ten times a second from
  `practiceEnergy` (`practice_session.md`, The music follows the practice).
  No blooms or hushes: the practice has its own peak and its own end.

Either way the value glides (about six seconds to get most of the way), so
a new pose never jolts the music. Most presets act on energy only when
they next decide something (the next note, chord or phrase), so a change
is heard over ten to thirty seconds. A crossfaded-out preset keeps the
energy it had.

**What energy means in each preset.** "×a…b" is the factor at energy 0 and
at 1 (always ×1 at 0.5).

| Preset | Low energy | High energy | Home (below 0.1) | Peak (above 0.85) |
|---|---|---|---|---|
| Deep drone | pads quieter (×0.25) and darker, in a lower register (below 0.3); bells 2.5 times rarer, none below 0.2; no shimmer below 0.3; the ground stops wandering below 0.25 | pads louder (×1.25), brighter (cutoffs ×1.25–1.3); bells and shimmer more often, the second bell twice as likely | the ground returns to the tonic at once | up to five shimmer voices, pads up to a fourth higher |
| Night | chord and bass quieter (×0.6), the sweep darker; only the chord's two lowest notes below 0.25; bells left out at random | chord louder (×1.2), brighter; up to two more bells a bar | the tonic chord only, no bells | the chord's fifth note (the ninth), some bells an octave up |
| Tanpura | gaps ×1.8, softer plucks (×0.75); the walk keeps to the strings up to two above Sa (below 0.3); no harp below 0.3 | gaps ×0.75, plucks ×1.1, harp sweeps more often | only Sa and the Pa below | each harp sweep is answered by one the other way |
| Singing bowls, with or without pad | strikes 1.6 times rarer and softer (×0.7), no answering bowl; the three larger bowls only (below 0.3); the pad at ×0.4 | strikes up to 1.7 times more often, an answer twice as likely; the pad louder and brighter | root, fifth and octave only; the sung bowl is the root | two bowls sung together |
| Shruti box and bells | quieter (×0.7) and darker; the upper reed closed (below 0.3); no Ma (below 0.2); bell phrases 2.2 times rarer, none below 0.15 | a little louder (×1.1) and brighter; bell phrases more often | as low energy: Sa, Pa and low Sa | a high Pa reed opens |
| Bansuri | silences ×2.2, phrases two notes shorter, the line stays within two notes above Sa (below 0.3); flute softer | silences ×0.6, phrases a note longer, the line may go nine notes above Sa | the flute rests; the pad plays on | the line is drawn up to the upper Sa |
| Bansuri with Melodies with memory | silences ×2.2, phrases a note shorter (below 0.25), the range closed around Sa; flute softer | silences ×0.6, phrases a note longer (above 0.75), the range fully open from 0.55 | the flute rests; what follows doesn't answer what came before | as high energy |
| Mehfil | sparse guitar below 0.32, one short reply per eight bars from 0.15 to below 0.28, no new drum patterns at or below 0.23 | bass pickups, bowed strings and fuller percussion | drone and fading notes | as high energy |
| Choir | sopranos fade out (×0), altos ×0.25, tenors ×0.6, basses ×0.8; chords change 1.6 times more slowly; "ooh" below 0.25 | all parts a little louder, sopranos most (×1.25); chords change faster | the tonic chord | sopranos up to a fourth higher, "aah" |
| Kalimba | pauses ×2.2, softer; single notes and the odd low one only (below 0.25); lower tines; the drone stays put (below 0.25) | pauses ×0.65, more runs, higher tines | only the tonic tines; the drone returns to the tonic | runs two notes longer |
| Both Handpan presets | notes left out by their place in the bar: pickups and ghosts below 0.45, off-beat eighths below 0.35, quarters below 0.2, the rest below 0.1; softer; more bars of ding alone | louder; ghost notes fill some gaps (above 0.75) | one ding every two bars | the ding's octave marks the middle of each bar |
| Santoor | single strikes below 0.25 | higher register and more bounces above 0.75 | Sa, its octave and the Pa below | runs end with a bounce |
| Loops | extra held notes join at 0.15 and 0.30, piano phrases at 0.20 and 0.40 | the last piano phrase joins at 0.60 | only Sa and Pa | held notes doubled an octave up |
| Mystical I and II | one glass note per phrase below 0.35 | longer phrases, with harp, bronze and lower glass notes in II | two sustained tones | an extra high glass tone |
| Celestial | two to five more widely spaced notes below 0.35 | the reflected line can join above 0.38 | only the held tonic chord | the lead doubles an octave up |
| Majestic | one to three notes per call at or below 0.32, occasional bowed lead, narrower clarinet range | two to five notes per call and wider clarinet range | only strings start new notes once the clarinet finishes its phrase | a horn doubles the accent an octave up |

Measured over 90 s of one seed, a preset at energy 0 is 2–11 dB quieter
than at neutral and at energy 1 up to 3.5 dB louder (the handpans and
Bansuri fall furthest, since they nearly stop). The loudness trims are
measured with the switch off and still apply.

Saved pieces record Ebb and flow as `MusicPiece.dynamics`. See
[Playing a piece again](#playing-a-piece-again) for how the energy
changes between the Listening Room and practice.

`EnergyTest` checks that every preset is louder at energy 1 than at 0 and
stays finite, and that without the switch the energy is ignored.
`renderDemos` writes `flow-<preset>.wav`: each preset through a practice in
miniature (three and a half minutes: 0.2, 0.4, 0.85, 1, 0.5, 0.25, 0.12, 0).

## Raga by time of day (`Alap.kt`, `DayPart`)

Hindustani ragas belong to hours of the day. With the switch on (the
default), the app turns the hour at which a piece starts into a `DayPart`
(`DayPart.of`: morning from 5:00, afternoon from 11:00, evening from 17:00,
night from 21:00) and passes it in `MusicOptions.dayPart`; `core` never
reads the clock. The table lists how each preset in `MusicPreset.ragaBased`
uses that choice. Mehfil selects a five-note major or minor scale. The
other presets choose a raga. With the switch off, the starting hour has
no effect. Changing another switch at 17:05 does not
move a piece begun at 16:55 to an evening raga. Saved pieces and history
record it (`MusicPiece.dayPart`), so a morning piece played again at
night is still the morning piece.

| | Morning | Afternoon | Evening | Night |
|---|---|---|---|---|
| Bansuri, Solo Bansuri, Custom mix | Bhairav, Ahir Bhairav, Bhairavi, Alhaiya Bilawal, Deshkar | Brindavani Sarang, Madhmad Sarang, Bhimpalasi, Dhani | Yaman, Bhupali, Hamsadhwani, Shuddh Kalyan | Durga, Khamaj, Desh, Bageshri, Malkauns |
| Mehfil | Major pentatonic | Minor pentatonic | Major pentatonic | Minor pentatonic |
| Tanpura, Santoor | Deshkar, Bibhas, Gunkali | Madhmad Sarang, Dhani | Bhupali, Hamsadhwani | Durga, Shivaranjani |
| Shruti box and bells | Deshkar | Madhmad Sarang | Bhupali, Hamsadhwani | Durga |

The Tanpura, the Santoor (which shares its lists, `pentatonicRagas`) and the bells play five-note scales, so only pentatonic ragas
with Pa are listed for them (the drone holds Pa). Deshkar and Bhupali have
the same five notes; what tells them apart (Deshkar dwells high, on Dha)
is heard only in the flute. The assignments follow common practice, which
is not uniform: Bhairavi, a morning raga, is also played to close a
concert at any hour, and Dhani has no fixed time.

## The presets

Each `Music` instance renders its notes, supplies the tonic for the chimes
and reports its scale, raga, chord or drone tones. Shuffle is the default.
It draws from the 18 fixed presets in `MusicPreset.playable`, plus Custom
mix if enabled, and tries to avoid the preset already playing. Plain
Shruti box, Solo Bansuri and the two voices-only Choir presets remain
available for replay only.

A practice begun while music plays keeps that preset and uses a fresh
seed. If a saved piece was playing, the practice restarts it with the
recorded seed and options.

### Playing a piece again

Saved and History store a `MusicPiece` with the preset, seed and replay
options. `ReplayTest` checks that identical inputs produce the same
samples under the same render conditions. With Ebb and flow on, the
Listening Room derives its energy wave from the seed. A practice supplies
its own energy curve, so the same piece can differ in timing and notes.
The current nature sound and volume settings always apply.

Night, Kalimba and both Handpans draw a named scale for each new piece.
The choice is independent of the random decisions shaping the performance.
Older pieces use the original seeded tuning or the Night and Kalimba
alternative they recorded.

**Instrument versions.** New pieces in `MusicPreset.revisedInstruments`
set `MusicPiece.revisedInstrument` to true. A missing or false value selects
the previous sound through `MusicOptions.legacyInstruments`. This applies
to Shruti box and bells, Santoor, Loops, both Handpans, Celestial and
Majestic. Mystical I and II
both save the name `MYSTICAL` and use the same flag to distinguish I
(false or absent) from II (true).

Two other fields preserve how the melody sounded.

- `melodyEcho` preserves the echo on Bansuri, Solo Bansuri, Kalimba and
  Santoor. Pieces without the field play without echo.
- `memory` records Melodies with memory for Bansuri, Solo Bansuri and the
  flute in Custom mix. In [Majestic](#celestial-and-majestic) it adds a
  clarinet only when `revisedInstrument` is also true.

The [instrument comparisons](../tools/listening/index.html#instruments)
pair matching 30-second excerpts. The Santoor pair uses seed 42 with
echo. The other pairs use the standard demo and its `previous-` version.

Run `./gradlew :core:fingerprint` before and after an audio change. Note
any change to saved playback in the changelog. For example, v2.6.0 changed
some Night bell notes while keeping the chords and rhythm, and lowered
Santoor's strikes while strengthening its drone.

### Deep drone (`DroneMusic.kt`)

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

- Each new piece chooses equally among natural minor (Aeolian), Dorian, Celtic minor, Phrygian, Lydian and Integral. The tonic is in E3–B3. At 52 bpm, four chords each last two bars.
- Aeolian has five progressions: i–VI–III–VII (the original: Am9, Fmaj7, Cmaj7, Gsus4 in
  A minor), i–iv–VI–v, i–III–VI–VII, i–VII–VI–iv, i–VI–iv–v, with m9, m7,
  maj7, add9, sus2 and sus4 colours. The seed picks the opening progression. Each subsequent cycle picks a different one.
- In Dorian, the flat-VI chords become major IV add9, and the minor iv chords become dominant sevenths or ninths on IV. Celtic minor, Phrygian, Lydian and Integral each have a four-chord progression in two orders.
- Each chord: four pad notes of three detuned saws whose filter opens from
  700 to 1500 Hz over the first 60% of the chord (1.4 s attack, 2.2 s
  release), and a triangle-and-sine bass an octave below.
- One to three bells per bar play on random eighth notes above the tonic. Aeolian, Dorian and Celtic minor share the minor-pentatonic bells. Phrygian uses degrees 1, ♭2, ♭3, 5, ♭7. Lydian uses 1, 2, 3, ♯4, 6. Integral uses 1, 2, ♭3, 5, ♭6.
- Night keeps the seeded bell pitch unless it is one semitone from a sounding pad note or another bell. It checks the actual octave, including extra bells at peak energy, the previous chord’s 2.2 s release and bells struck less than 2.8 s apart (the main tone’s 60 dB decay). The check uses strike times across bar lines, including simultaneous bells scheduled in either order. It does not predict the next chord or track reverb tails.
- On a clash, Night tries the same note in another available octave, then the nearest safe note in the scale. Integral also allows its flat sixth an octave higher so it can sound above the fifth that appears in every chord. If no note fits, the bell rests. Even a silent bell consumes the usual random draws so later chords and strike times stay the same. Saved Night pieces use these rules on replay.

### Tanpura (`TanpuraMusic.kt`)

The buzzing, ringing strings of the Indian drone instrument, without its
traditional four-note cycle. The user found the cycle distracting even with
two tanpuras drifting in and out of step, so the strings now wander.

- Sa on C3–E3 and a pentatonic scale picked per practice: Bhupali (Sa Re Ga
  Pa Dha), Durga (Sa Re Ma Pa Dha), Madhmad Sarang (Sa Re Ma Pa komal Ni)
  or Dhani (Sa komal Ga Ma Pa komal Ni); with Raga by time of day, one of
  the scales for the hour (above). One string per scale note from Pa
  below Sa to Pa above the upper Sa, spread left (low) to right (high).
- Each pluck picks the next note by a random walk: steps of up to two scale
  notes (sometimes the same note again), pulled back towards Sa when it
  strays, and 15% of the time straight to Sa or Pa.
- No cycle: gaps are 1–2.6 s about half the time, 2.6–4.2 s a quarter of
  the time, a quick 0.3–0.6 s pair 12% of the time and a 5–9 s rest 8% of
  the time. Velocity 0.6–1.0; each pluck also varies in brightness (the
  excitation's low-pass) and in how much jawari buzz it has (18–40%).
- A low Sa string is plucked every 5–14 s to ground it.
- Every 45–100 s (first after 30–60 s) a swarmandal stroke: a quick
  glissando of six to eleven harp notes up (60%) or down across the same
  scale, 45–80 ms apart, sweeping across the stereo field, mostly in the
  reverb.
- Each string is a Karplus-Strong waveguide (a delay line with a gentle
  low-pass and an allpass for exact tuning), ringing for about 11 s and
  re-plucked while still ringing, excited with soft noise shaped by a
  pluck-position comb (into a preallocated buffer). A string that has rung
  out is skipped until it is plucked again.
- The *jawari* buzz of the curved bridge is approximated by a soft
  saturator feeding a band-pass that sweeps from 900 Hz up to 3200 Hz after
  each pluck, mixed in at the pluck's buzz amount, then a 4.5 kHz low-pass.
- A faint reed drone (saws on low Sa and on Pa below Sa, fading in over
  15–20 s) keeps the sound continuous.
- In Custom mix and early Mehfil replays, the tanpura can accompany
  another instrument (`solo = false`). The strings play only Sa and Pa,
  the gaps are 40% longer and there is no harp. For a raga without Pa
  (`second = 5`) the strings and reed drone take Ma instead.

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

The plain Shruti box and Solo Bansuri identifiers are reserved for replay. Both are excluded from new selections and Shuffle. Shruti box and bells and accompanied Bansuri remain selectable.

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
  octaves above the drone's. The scale is Bhupali, Durga or Madhmad Sarang
  unless Raga by time of day selects one for the hour. The first phrase
  starts after 8–14 s. Rests between phrases are 7–15 s at neutral energy.
  Below 0.15 energy the bell finishes its current phrase and rests.
- `ShrutiPhrases.kt` chooses a landing on Sa or Pa and a starting pitch
  different from both the previous opening and landing. The melody moves
  straight to the landing or turns back, sometimes skipping a scale step.
  Phrases have two to six notes, or two to four below 0.35 energy. The
  same length never occurs three times in succession. Longer lines leave
  a pause before the last note or partway through. A pair of opening notes
  can return with the same timing and a different ending after other phrases.
- The bell part uses separate random numbers for the melody and for the
  sound of each strike. Neither affects the reeds. At each strike while
  the Ma reed sounds, Ga is played as Ma. Older Saved and History pieces
  without `revisedInstrument` set to true replay the original two-to-five-note
  walk (`SHRUTI_BELLS/OLD`).

The [listening page](../tools/listening/index.html#shruti-phrases) pairs
90-second performances of each version with Raga by time of day off.
Steady uses seed 708 with Ebb and flow off. Quiet and Fuller use seeds
153 and 3 with practice energy set to 0.22 and 0.9 respectively. Recreate
all three pairs with `DEMO_ONLY=shruti- DEMO_MINUTES=1.5 ./gradlew :core:renderDemos`.

### Bansuri and Solo Bansuri (`BansuriMusic.kt`)

- A sustained pad of gently detuned triangle and sine tones on Sa, Pa (or Ma) and the octave under a flute
  whose Sa is an octave above (C4–E4).
- Raga-like scale, one per practice: Bhupali, Durga, Malkauns, Yaman,
  Bhairavi or Khamaj, each with its resting tones (Sa and Pa or Ma, and the
  raga's characteristic note where it has one). The flute's range is Pa
  below Sa to Pa an octave and a half above.
- Phrases of three to seven notes: a random walk of small steps (up to a
  third) leaning back towards Sa when it strays, notes of 0.6–2.2 s, the
  last moved to the nearest resting tone and held 2.5–5 s. 35% of steps
  glide (meend, about 0.2 s); the others change in 25 ms with a small breath
  accent. Phrases are separated by 5–14 s of pad alone; the first starts
  after 10–16 s.
- The flute: a sine with a little second and third harmonic, breath noise
  through a band-pass at twice the pitch, a breathy chiff and a 60-cent
  scoop up into the first note of a phrase, 0.18 s attack, 1 s release.
  Vibrato at 5.2 Hz grows in over about a second, on long notes only.

**Solo Bansuri** uses the same bamboo flute on its own. It starts after
2–4 s and leaves 2.5–5 s between ordinary phrases at neutral energy
(1.3–2.2 s before an answer with Melodies with memory). With Ebb and flow
it leaves a little more space at low energy and continues to play softly
through the final rest. Both presets support pure tuning, Melodies with
memory and Raga by time of day.

With Melodies with memory, Tabla and Raga by time of day off, the flute
uses the timings above and walks through one of the six original scales.
Where ascent and descent differ, it uses the descending notes.

**Melodies with memory** (`MusicOptions.memory`, on by default in the app)
lets `Alap` choose the phrases. The flute keeps its tone and backing pad.
`WindMusic` handles timing and glides for both the flute and the
[Majestic clarinet](#celestial-and-majestic). With the switch off, the
flute returns to its random walk and the clarinet is silent.
`AlapTest` checks the phrase generator separately from the sound engine.
`./gradlew :core:alapSamples` prints sample melodies in sargam.

- **The raga.** Each of the eighteen ragas (`Ragas.all`) has the notes of
  its ascent (aroha) and of its descent (avaroha), its resting tones, a
  catch phrase (pakad) and its part of the day. Without a time of day the
  flute picks among the original six, so flipping this switch keeps the
  key and the raga; with one, among that part's ragas. A step up always
  lands on a note of the ascent and a step down on a note of the descent:
  Desh and Khamaj take shuddha Ni going up and komal Ni coming down, Yaman
  leaves out Pa on the way up, Bhimpalasi leaves out Re and Dha. A note
  that belongs to one direction only never slides a semitone to its twin
  (komal Ni to shuddha Ni); it moves past it. Bageshri and Malkauns, which
  have no Pa, are played over a tanpura on Sa and Ma.
- **A phrase** is three to eight notes, kept as a contour (how many of the
  raga's steps up or down between notes) with its rhythm and glides. A new
  one starts where the last ended and is an arch, a dip, a climb or a
  descent (climbs and arches while the range opens, descents while it
  closes); the line dwells on the note it turns on, 18% of moves skip a
  note, and it ends on a resting tone: where it stands if that is one,
  otherwise the nearest that the raga lets it arrive on, held 2.5–5 s.
  Notes are up to 20% longer while the alap is low and 15% shorter at its
  height.
- **Memory.** What follows a phrase:
  - *An answer* (55% of the time after a phrase that ends away from Sa):
    2–3.5 s later the same opening again, then stepwise to the nearest Sa.
  - *A sequence* (30% after a phrase ending on Sa, 15% otherwise): the
    same contour 2–3.5 s later from one step higher or lower.
  - Otherwise the usual 5–14 s of tanpura, then: every two to four
    phrases *a return* of the piece's theme (its first new phrase of four
    notes or more) or, 40% of the time, of the raga's catch phrase; 40% of
    returns are lengthened (two more notes before the resting tone, which
    is held 1.5 s longer). The theme comes back from its own note if that
    lies in the present range, otherwise from the nearest note that fits.
    Else, 30% of the time, *a recall*: one of the last three new phrases
    from another note. Else a new phrase.
  The catch phrase is played as written when it fits the range, and opens
  the piece if it lies low enough. Over half an hour 20–60% of phrases are
  new and the rest come back in one of these ways (`AlapTest`).
- **The shape of an alap.** Phrases live in a window of the range. Closed,
  it runs from Pa below Sa to Ga above; fully open, from Ma to the top of
  the range (Pa an octave and a half up). The first time the window
  reaches the upper Sa, the flute climbs to it stepwise and holds it
  4.5–6.5 s; until then no phrase touches it. How far the window is open:
  - with Ebb and flow, from the energy: closed at 0.1, fully open from
    0.55, so it follows the practice (Yin, which stays below 0.45,
    reaches the upper Sa but little above it);
  - without, on the alap's own course: 4–7 minutes of opening, 50–90 s
    fully open, 70–120 s closing to a fifth open, 40–80 s there, and again
    from there. The upper Sa arrives about 60% of the way up.
- The random numbers come from a generator of their own, seeded from the
  piece's seed, so the pad under the flute is the same with the switch
  on or off.
- Loudness: 0.3 LU above the plain flute over six seeds, within the spread
  between seeds, so the trim is shared.

### Mehfil (`CourtyardMusic.kt`, `CourtyardVoices.kt`)

Every new Mehfil piece uses Courtyard, including in Shuffle and during practice.
The app shows Mehfil and the arrangement name. Saved pieces from preview
builds still use `MehfilMusic.kt` for Original (missing version) and Drift
(`DRIFT`). Neither is available for new pieces. Saved Courtyard previews
play with the slower tempo and effects below.

#### Courtyard

A soft pad holds the tonic and fifth. Guitar arpeggios and brushed chords share
a pulse with the bass, which sometimes anticipates the next chord. A bowed
string sustains common tones. Tabla, cajón and shaker enter in stages. All
three pause during preparation, savasana and the
last 45 seconds. Short tails can ring out. Ordinary rests between poses
do not automatically mute percussion.

A fresh seed chooses key, tempo, swing, chord progression, guitar and tabla
patterns, and an eight-note theme. The melody uses major or minor pentatonic
notes. Raga by time of day selects major in the morning and evening, minor
in the afternoon and at night. Without that switch Twilight and Moonlight
use minor and the other arrangements can use either. Pure tuning applies
to the pitched instruments.

Darbar alternates plucked lute and flute. Riverside favours flute, Twilight
puts the flute in the middle phrases, Earth lowers the lute and strengthens
the bass, Dialogue swaps leads halfway through a phrase, and Moonlight
softens percussion and plays at 61.2–71.1 beats per minute. The other five
play at 70.2–80.1. New pieces use 90% of the original Courtyard tempo.
The beat and echo delay scale together. Courtyard recordings without
`courtyardSpeed` retain 75%. Original and Drift ignore this field.

Flute and lute feed a filtered echo with a delay of three quarters of a
beat, 26% feedback and a 16% return. The echo also feeds the shared reverb.
The extra reverb send is 32% for flute and lute and about 15% for guitar.
Bass, drone, bowed strings and drums keep their existing sends. The shared
room settings are unchanged.

Each 24-bar cycle opens with the full theme. Eight bars later the first
four notes return with a new ending. The guitar leads the next break at
bar 17. Each reply spans up to two bars. Fuller phrases use four to eight
notes, with extra lute ornaments at higher energy. At lower energy the
replies shrink to two to four notes. Below 0.28 only one reply remains
per eight bars, moving between the three available slots. Below 0.15
only the refrain remains, and at home the lead rests. Dialogue hands over
halfway through the actual line. A reply in bars seven and eight
resolves to the tonic.
The fifth and sixth eight-bar sections use a different chord progression
before the first returns. Ebb and flow follows practice or listening
energy. Without it, the arrangement swells over 32 bars.

New Courtyard pieces record `variedEnsemble`. The lead has its own random
stream for timing and touch so changes in phrase length do not move the
guitar and bass. Earlier Saved and History entries keep the shared stream,
full refrain and original replies at their recorded tempo. The
[Mehfil comparisons](../tools/listening/index.html#mehfil-phrases) use the
current tempo for Darbar (seed 50), Riverside (seed 114 at practice energy
0.22) and Dialogue (seed 26). Use the render command in the Majestic section for both presets.

`DEMO_ONLY=courtyard DEMO_MINUTES=2.1333333333333333 ./gradlew :core:renderDemos`
recreates the seven earlier 128-second samples. Darbar uses seeds 50 and 207,
Riverside 114, Twilight 7, Earth 81, Dialogue 26 and Moonlight 43.
`DEMO_ONLY=courtyard-parts` isolates the nine parts of
Darbar 50 before the shared reverb for listening checks. Open the
[local player](../tools/listening/index.html) to hear all six arrangements.

#### Courtyard listening notes

The reference for the released sound is v2.7.0. The earlier Courtyard
preview at `d2a253a` runs faster and lacks the extra reverb and echo.
When comparing versions, match musical passages rather than timestamps.

In [Courtyard Darbar 50](samples/courtyard-darbar.m4a), listen from 60
seconds. The guitar holds the rhythm on its own around 64 seconds. The
flute answers before the ensemble returns around 80 seconds. Preserve
that contrast, the bass pickups and the spaces between shaker strokes.
Compare [Darbar 207](samples/courtyard-darbar-2.m4a) to check how much
the melody changes while the arrangement stays recognisable.

Mehfil shares the tabla stroke synthesis with optional tabla. Its guitar,
percussion patterns and sustained drone belong to Courtyard.

In [Twilight](samples/courtyard-twilight.m4a), listen around 29 seconds.
The last pluck repeats quietly in the pause before the next phrase.

### Choir (`ChoirMusic.kt`, `ChoirParts.kt`, `ChoirVoices.kt`)

The Listening Room offers one Choir preset (`ENSEMBLE`). The app chooses
an arrangement once per piece and saves it in `MusicPiece`. Both original
voices-only presets remain available to replay old pieces. Their seeds,
tuning and level corrections are unchanged.

| Voices | Arrangements |
|---|---|
| Original | Soft piano, Cello and harp, Contemplative (cello and sparse piano), Celestial (harp and high strings), String ensemble, Bansuri, Cello, Harp |
| Uplifting | Organ and harp, Cathedral (organ and low bells), Uplifting (strings, harp and rising cello), Pipe organ, Low bells |

At each chord change the singers pass the chord, duration and energy to
the instrumental parts. These use separate random numbers so the same
seed gives the same singers across arrangements of that choir. The
instruments follow the current chord in the choir’s scale, including its
tuning against the bass with Pure tuning on. Short melodic shapes recur
with varied timing. Sometimes the instruments sit out a whole chord.
Ebb and flow reduces their level as the practice quietens and stops
starting phrases at the lowest energy.

The piano uses paired, slightly mistuned strings. Harp notes ring singly.
Both use decaying partials, with the upper ones fading first. Low bells
have a longer attack and slowly beating partials. Organ pipes combine
sine harmonics. Each bowed player has a table of one period of the string,
its own envelope and vibrato. Five players make a section. Solo cello
adds body resonances and bow noise. The bansuri uses the existing flute
sound with phrases supplied by the choir in place of the raga composer.

`CelloPhrases.kt` starts each solo phrase on a chord tone near the previous
landing. Shorter, softer notes can connect the long bows. The cello varies
the number of notes, direction and timing, avoiding three phrases in a row
with the same note count. It uses its own random numbers so the singers,
harp and piano keep their parts.

- *Cello* can stretch to seven notes, then answer with a shorter line.
- *Cello and harp* lets the cello sustain through the first plucks or
  enter after the harp. After two cello leads, the harp leads the next time.
- *Contemplative* favours a lower register and one to four notes. The
  cello often leaves space for the first piano notes before resuming.

Saved and History record `variedCello` for these three arrangements
(fingerprints ending in `/VARIED`). An absent or false value replays the
old two or three notes per chord. *Uplifting* keeps its rising cello part.

The [listening page](../tools/listening/index.html#choir-phrases) pairs
each earlier recording with its new cello part. Run
`DEMO_ONLY=choir- DEMO_MINUTES=1.5 ./gradlew :core:renderDemos`
to reproduce the 90-second comparisons with Ebb and flow off.
Files ending in `-varied.wav` contain the new parts. The renders use
seed 3 for the original choir and 2 for the uplifting choir.

The vocal writing is shared with the original recordings.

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
- **Choir, uplifting** (`CHOIR_UPLIFTING`, `uplifting = true`): majestic
  rather than wistful. A major key (Ionian or Lydian) on C3–F3, chords that
  move the way hymns do (I to IV, V, vi or ii; IV to I, V or ii; V home to
  I, or to vi; vi to IV, ii or V; ii to V), the soprano opened up to two
  and a half octaves above the root, the vowel "aah" 55% of the time and
  "oh" 35%, and a new chord every 12–18 s. Parts are 20% quieter, because
  the brighter vowels carry more.

### Kalimba (`KalimbaMusic.kt`)

- Each piece chooses one of eleven tunings with equal probability. Four are five-note tunings: major pentatonic, minor pentatonic, suspended (1, 2, 4, 5, 6), or flat-sixth minor (1, 2, ♭3, 5, ♭6). The other seven are Dorian, Celtic minor, natural minor, Phrygian, Lydian, Mixolydian and Integral. The tines span two octaves from a tonic on G3–C4.
- Played freely, with no beat and no pattern (the user found the earlier
  repeating two-bar patterns, with low notes always on the downbeat, too
  predictable). Each gesture of the thumbs is one of: a single note (42%),
  a quick pair 0.12–0.28 s apart (20%), a run of three to five neighbouring
  tines up or down, 0.1–0.2 s apart (14%), two notes together a third
  apart (12%), or one of the three lowest tines (12%). Then a pause: 0.7–2.5
  s 60% of the time, 2.5–4.5 s 30%, a 5–9 s rest 10%.
- The melody wanders by steps of up to two tines and drifts back to the
  middle of the range when it strays.
- Each tine: a sine with a weak octave and a fast-decaying partial at 5.93×
  (the tine's second mode), ringing 1.6–3.2 s (shorter higher up), with a
  tiny pluck click. Low tines sit in the middle and higher ones alternate
  left and right, as on the instrument.
- A faint drone keeps it grounded: a low note an octave below and a
  quieter one a fifth above it (or an octave, when the fifth is not in the
  scale). After 40–70 s, and then every 50–100 s, it moves to another note
  of the scale for 30–60 s and comes home, crossfading over 9 s; its
  low-pass breathes at 650 ± 200 Hz over 20–32 s in between.

### Handpan (`HandpanMusic.kt`)

- Both Handpan variants choose equally among natural minor (Kurd), Celtic minor, Integral, Phrygian and Lydian. Each has a central low ding on C3–E3 and eight tone fields drawn from that tuning, starting a fifth above the ding.
- At 66–76 bpm the ding marks the first beat of each bar. A two-bar
  theme uses mainly eighth notes and occasional softer sixteenths.
  The fields can land up to 10 ms either side of their step. At peak
  energy the extra octave on beat three is omitted if a field already
  plays that pitch.
- `HandpanPhrases.kt` keeps a note on the third beat of each bar so
  the answer survives even when quieter playing removes the offbeats.
  The second bar can rise, fall or turn around that central note. The
  original theme returns once after at least one intervening pass. The
  last reply descends to the lowest field and leaves room for the next
  theme. Separate random streams control the theme, answers and strikes.
- **Handpan** plays each theme for five to nine passes. The first bar
  can pause after beat three or lead back into the ding. The second
  bar can enter late or finish early. Sometimes the ding plays on its
  own for two bars, more often at low energy.
- **Handpan grooves** keeps the first bar for eight passes. Answers
  retain more of the original rhythm, including pickups and quiet ghost
  notes on a fixed field. There are no separate ding-only breaks.
- Each note: partials at 1, 2 and 3 × f (a handpan's tuned fundamental,
  octave and compound fifth), each a beating pair 0.35–1.1 Hz apart,
  ringing about 5 s (the ding 7.5 s, higher fields a little less), with a
  soft hand thump. Fields alternate left and right around the ding.
- Each pair starts within an eighth of a cycle so the two tones reinforce
  the strike. Previously the phases were independent and could nearly
  cancel. The frequencies still drift apart during the decay. The strike
  level falls from 0.22 to 0.18 to compensate. Across 128 seeds the
  opening ding’s first 100 ms span 1.2 dB between the 10th and 90th
  percentiles, down from 10.6 dB (`ReplayTest`, left channel before reverb).

New pieces record `variedHandpan` alongside `revisedInstrument`. Without
`variedHandpan`, Saved and History use the previous patterns with occasional
single-note changes (fingerprints ending in `/V2.12`). Pieces without
`revisedInstrument` also keep the earlier strike sound.

The [listening page](../tools/listening/index.html#handpan-phrases)
compares both versions at neutral energy (seed 42) and with Ebb and flow
following a quiet practice (seed 153, energy 0.22). Render the four
90-second pairs with `DEMO_ONLY=pan- DEMO_MINUTES=1.5 ./gradlew :core:renderDemos`.

### Santoor (`SantoorMusic.kt`)

- A hammered dulcimer over a quiet drone on Sa and Pa, tonic on D3–F♯3,
  in one of the Tanpura's five-note ragas (`pentatonicRagas`; by time of
  day with that switch). Strings from the Pa below Sa to two octaves
  above it.
- The two drone notes keep their original balance. Compared with v2.5.0,
  the strings are 6.1 dB quieter and both drone notes are 6.9 dB louder
  after the preset trim. Saved pieces keep their notes, timing and dynamics.
- Played freely, with no beat. Each gesture of the hammers is one of: a
  single strike (40%); a hammer left to bounce on one note, five to nine
  strikes starting 100–140 ms apart, each gap 16% shorter and each strike
  17% softer than the last on average (18%). A separate seeded sequence
  shifts each rebound by up to 7% of its next gap and varies its force
  by up to 9%, leaving the next gesture on time. Other gestures include
  a run of three to six neighbouring
  notes, 0.14–0.24 s apart, up or down (20%); a note with its octave,
  both hammers together (12%); or a low Sa or Pa (10%). Then a pause:
  0.8–2.6 s 60% of the time, 2.6–4.5 s 30%, a 5–8 s rest 10%.
- The melody wanders by steps of up to two strings and drifts back to the
  middle of the range.
- Each note is a course of two strings 2–4 cents apart, a little left and
  right of each other, which gives the shimmer. Each string is a
  Karplus-Strong loop (`StruckString`) ringing 7.5 s at the bottom to
  3.5 s at the top, excited by low-passed noise shaped by the hammer's
  place a ninth of the way along; a harder strike is brighter. A strike
  adds to what still rings. Low strings sit left, high ones right.
- One brief wooden tap accompanies each pair of strings. The hammer
  excites resonances at 820 and 2,380 Hz for up to 25 ms. The tap and
  strings feed the same echo. The drone stays outside the effect.
- Scheduled strikes wait in a fixed queue of 64, so nothing is allocated
  when a gesture is planned.
- Ebb and flow: at low energy single strikes far apart around Sa (pauses
  up to 2.2× longer, 25% softer); at high energy more runs and bounces,
  higher up, pauses down to 0.65×; at the peak the last note of a run
  bounces; at home only Sa, its octave and the Pa below.

### Loops (`LoopsMusic.kt`)

- After Brian Eno's *Music for Airports*: seven very short pieces of
  music, each on a loop of its own length, started at different moments
  and left to run. The lengths are spread over 17–43 s, one drawn from
  each seventh of that span, so none is a simple multiple of another and
  the loops fall together differently every time round.
- All notes come from one five-note chord over a tonic on C3–F3: a major
  ninth, a major chord with sixth and ninth, a minor ninth, a minor
  eleventh or a suspended chord. Any overlap is consonant.
- Four loops hold one long note each: Sa, Pa, and two of the chord's
  other notes an octave up. A held note is a sine and a triangle 4 cents
  apart with a faint octave, swelling in over about 1.6 s, held 5 s and
  fading over 5 s, mostly in the reverb.
- Three loops play a phrase of two to four piano-like notes in the octave
  and a half above, 0.7–1.8 s apart, moving by one or two chord notes.
  The piano uses Choir’s paired strings with up to eight partials and
  an 18 ms attack. Its shorter 3.6–6 s decay leaves space between loops.
  A separate hammer seed keeps the held notes’ phases unchanged.
  Earlier recordings use the original four unpaired partials.
- Nothing is decided after the start: the piece is its loops. There are
  silences of a few seconds when no loop happens to sound, more of them
  early on (about 3% of a render is near-silent).
- Ebb and flow: each loop sounds only while the energy is at least its
  own level (Sa and Pa always; the other held notes from 0.15 and 0.3;
  the phrases from 0.2, 0.4 and 0.6), so at home only Sa and Pa are left
  and at the neutral level six of the seven play. At the peak each held
  note is doubled softly an octave above.

### Mystical I and II (`MysticalMusic.kt`)

Each piece chooses Dorian, natural minor or Phrygian. A low tonic stays in place as the harmony moves between five chords, each lasting 13–19 seconds. Like the Bansuri, the high bowed-glass voice moves by scale steps and occasional leaps. Its phrases start and finish on chord tones, with two to five notes, variable spacing and soft attacks. At low energy the phrase becomes a single note. At the lowest energy only the tonic and fifth remain, and at peak energy a high sustained voice joins. Mystical I stops there. Mystical II adds bowed bass and, above 0.26 energy, a harp answered by a bronze tone 0.68 seconds later. A separate random stream leaves the original melody intact.

⚠️ Above 0.32 energy, Mystical II also plays a quieter copy of each
glass note an octave lower on the opposite side. The lower notes all
start together 1.1 seconds after the chord change. The lead begins
1.5–4 seconds after the change, so the lower notes precede it.
See [the open question about the lower glass notes](../BACKLOG.md#unverified--needs-a-decision).

Both have independent choices in the picker and Shuffle. In settings, `MYSTICAL` selects I and `MYSTICAL_II` selects II. Saved music and history keep the original `MYSTICAL` key. The `revisedInstrument` flag selects II when true and I when false or absent.

### Celestial and Majestic

**Celestial** (`CelestialMusic.kt`) holds each Lydian chord for eight
pulses. A crystal melody rises, falls or turns between chord tones. It
plays two to seven notes, or two to five with wider gaps below 0.35
energy. Phrases of four or more notes include a longer pause. An opening
interval can return over the next chord with a different phrase length.
Consecutive phrases of equal length start on different chord tones, and
the same length never occurs three times in a row.

Above 0.38 energy a softer voice often answers from the other side,
playing the first two to four notes in reverse with its own timing.
At peak energy the lead also sounds an octave higher. At rest only the
tonic chord plays.

Saved and History use `variedCelestial` for new pieces (fingerprint
`CELESTIAL`). When it is absent or false, `revisedInstrument` selects
the v2.10–2.11 five-note descent with gaps (`CELESTIAL/V2.11`) or,
when false or absent, the evenly spaced preview (`CELESTIAL/OLD`).
Both older versions play just the first, middle and last notes at low
energy. To render the quiet comparison and three fuller examples on
the listening page, run `DEMO_ONLY=celestial DEMO_MINUTES=1.5 ./gradlew :core:renderDemos`.

**Majestic** (`MajesticMusic.kt`) uses a Dorian refrain in 6/8. Eight
bars alternate with a changing response. A filter opens through each
horn attack above staggered bowed strings. Each call spans two bars.
Entrances can fall between the main beats. A call can climb through the
chord, turn around the top note or leave a gap before the reply. At
steady energy the opening returns after 16 bars. Each eight-bar section
ends on the tonic. At quiet energy a solo bowed string takes one of the
two middle calls. The held strings continue underneath. The generator
advances the earlier horn and frame drum draws separately so the chord
progression and sustained strings keep their original seeds.

With **Melodies with memory** on (the app default), a synthesised
clarinet usually joins the horns and strings after 10–16 seconds. It shares
the Bansuri's `WindMusic` player and `Alap` generator. The existing
Bhimpalasi raga uses the same set of notes as Dorian. The clarinet
takes Majestic's tonic, so time of day and Pure tuning leave the key
and scale alone. It has its own random stream, no flute pad, echo or
tabla, and uses the same pauses and glides as the flute. With Ebb and
flow on, its range follows the practice. At rest it finishes its phrase
and waits. With Ebb and flow off, Alap follows its own arc.

`MajesticClarinet` emphasises odd harmonics and softens them as the
breath falls away. Filtered air gives the reed its onset. Vibrato depth
is 35% of the flute's. The player synthesises the sound as it goes.

Saved and History identify the Majestic instruments by two fields.
The last column gives the matching line in `./gradlew :core:fingerprint`
for the previous calls. New drum-free performances also record
`variedEnsemble` and add `/VARIED` to the corresponding fingerprint name.

| Majestic instruments | `revisedInstrument` | `memory` | Fingerprint |
|---|---|---|---|
| Horns, strings and original frame drum | false or absent | ignored | `MAJESTIC/OLD` |
| Horns and strings | true | false or absent | `MAJESTIC` |
| Horns, strings and live clarinet | true | true | `MAJESTIC/ALAP` |

Run `DEMO_ONLY=duet- DEMO_MINUTES=1.5 ./gradlew :core:renderDemos` for
the six pairs of [Majestic and Mehfil recordings](../tools/listening/index.html#ensemble-phrases).
Majestic uses seed 42 for steady horns, 153 at practice energy 0.22 and
708 for steady horns with clarinet. Both quiet pairs use Ebb and flow
with its small practice ripple.

The [earlier Majestic recordings](../tools/listening/index.html#majestic) compare
all three mixes for seeds 42, 153 and 708. The clarinet enters at about
16, 15 and 13 seconds respectively.

With Ebb and flow on, [Free practice](practice_session.md) supplies a
timed rise and fall to every preset.


## Ambience (`Ambience.kt`)

A nature sound that plays under any preset (`Ambience`: Off, Rain, Stream,
Forest, Wind, Ocean, Crickets, Fire, Shuffle; setting `nature`). The `Mixer` keeps it as a layer of its
own, beside the preset: `startMusic(preset, fadeSec, ambience)` sets both,
leaving the nature sound undisturbed if it is unchanged, and
`setAmbience(a)` crossfades just the nature sound over about 4 s, so
switching it never restarts the music in a new key. It shares the music's
on/off toggle, ducking and fade-out. Its own volume controls both dry sound and reverb send. Shuffle picks a concrete sound before playback.

- **Rain**: a broad hiss (noise between about 400 Hz and 4.5 kHz, separate
  noise left and right), a soft low body, both swelling ±25% over 45–75 s;
  drops ticking at about 35 per second (1.8–5.5 kHz sines decaying in
  4–12 ms) and about one plip a second into a puddle (0.9–1.6 kHz, rising).
- **Stream**: a creek, in two layers. The rush: wide noise between about
  200 Hz and 2 kHz (separate left and right) whose loudness flickers
  between 55% and 100% every 20–60 ms, which is what water has and wind
  lacks, on a slow swell of the flow (35–60 s). The babble: six fixed spots
  in the stream, each with its own pitch (spread from 250 to 1300 Hz,
  drifting slowly within −15% / +18%), its own place in the stereo field
  and loudness, letting out rounded bubbles (within ±0.2 octave of the
  spot's pitch, decaying in 30–70 ms, rising only 4–12%) in runs of up to
  five, 40–120 ms apart, then a 0.2–1 s pause. Earlier versions sounded
  like wind (a jumping band-pass wash alone) and then like water boiling in
  a pan (about 170 short, high bubbles a second, scattered at random).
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
- **Ocean**: waves on a beach. Two trains of breakers, each wave 9–16 s
  long with up to 3.5 s before the next, so they overlap irregularly. A
  wave gathers as a low roar (noise through a low-pass that opens from
  260 Hz to about 2.2 kHz as it grows), breaks 36–46% of the way through
  and falls away; the foam (noise between about 1.8 and 6.5 kHz) rises as
  it breaks and decays over about a tenth of the wave duration. Each
  wave has its own strength and place. Under them, a steady low rumble
  (below 330 Hz) of surf further out.
- **Crickets**: a warm night. Four field crickets, each with its own
  pitch (4.2–5.4 kHz), place and distance (each further one 38% quieter
  and more in the reverb), chirp about twice a second; a chirp is two to
  four pulses at 26–36 a second, the first one softer. Each sings 10–60
  chirps and then rests 2–12 s, so the chorus keeps changing. Behind
  them a tree cricket's steady trill (2.9–3.4 kHz, 40–55 pulses a
  second) swells and fades over 22–40 s, with a little night air (the
  wind voice). Quieter than the other nature sounds on purpose: nearly
  all of it is above 3 kHz, where the ear is most sensitive.
- **Fire**: a wood fire. A low roar (noise below about 400 Hz, separate
  left and right) whose loudness flutters between 50% and 100% every
  50–180 ms, a faint hiss, and crackles: bursts of noise 1.5–15 ms long
  with the lows removed, most of them small and about one in six a loud
  snap with a dull pop (90–170 Hz) under it. How busy the fire is
  wanders every 2–6 s, from 3 to 27 crackles a second, so they come in
  flurries and lulls.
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
| Gong | a deep gong two octaves below the bowl (70–118 Hz), struck once with a soft mallet (`GongVoice`): twelve partials at 1, 2, 2.71, 3, 3.56, 4.24, 5, 5.43, 6.3, 7.38, 8.6 and 10.2 × f, each a slowly beating pair. The tonic and its octave sound at once and ring 16 s and 14 s; the others swell in over 0.05–1 s (the gong's bloom) and fade in 12–2.8 s, the highest first. Ends Savasana in place of Finish when the setting is on (`practice_session.md`) |

## Levels

### Even loudness

Most presets aim for similar loudness in Shuffle. Santoor plays more
quietly to keep the hammer strikes soft. Each `MusicPreset` has a base
`trimDb`. The mixer applies the level from `trimFor` to both the dry
signal and the reverb send.

| Preset | Trim |
|---|---|
| Deep drone | −1.5 dB |
| Tanpura | −1.5 dB |
| Singing bowls | +0.5 dB |
| Shruti box and bells | −0.5 dB |
| Bansuri and Solo Bansuri | −1 dB |
| Mehfil | +0.5 dB |
| Choir, uplifting (original recordings) | +0.5 dB |
| Kalimba | +2 dB |
| Handpan | +1.5 dB |
| Handpan grooves | +0.5 dB |
| Santoor | +1.5 dB |
| Loops | −0.5 dB |
| Mystical I | −1.5 dB |
| Mystical II | −3.5 dB |
| Celestial | 0 dB |
| Majestic with clarinet | −3 dB |
| Majestic without clarinet, including frame drum previews | −2.5 dB |
| All remaining fixed presets | 0 |

Choir applies a separate correction for each arrangement, listed in
`ChoirArrangement.trimDb`. The loudness report measures all 13 individually
and counts the family once when computing the overall median. With the
new cello phrases, the six-seed 90-second averages were −24.5 LUFS for
Cello, −25.1 for Cello and harp and −24.9 for Contemplative. All were
within 0.3 LU of the median, so their corrections stayed the same.

Loudness is measured after ITU-R BS.1770 (LUFS, the broadcast standard):
a filter that weights the bands roughly as the ear hears them, then the
mean over 400 ms blocks, leaving out near-silent ones, so the bowls' quiet
gaps don't count against them. `./gradlew :core:measureLoudness` renders
three minutes of each preset with six seeds through the mixer (with the
trims applied) and prints the mean, the range across seeds, a "phone"
reading with everything below 150 Hz removed first, and the trim that
would bring each preset to the median. The original trims followed those suggestions,
rounded to 0.5 dB; the median, −24.8 LUFS, was kept, so the overall volume
is as before. Untrimmed, the presets' means spanned 3.4 LU (loudness units,
1 LU = 1 dB; Kalimba quietest, Tanpura loudest); trimmed, 0.4 LU.

The trims were set again when the reverb changed (after v1.5.0): the new
reverb moved the presets by up to 0.8 LU each way (Choir quieter, Deep
drone and Bansuri louder), a spread of 1.2 LU, back to 0.4 LU with the
trims above. Anything that changes the reverb needs this again.

Santoor and Loops (v1.9.0) were measured the same way and given their
trims; the others were left as they were (each within 0.2 LU of its
suggestion), and the spread across the measured presets was 0.5 LU. Across the same six seeds, Aeolian and Dorian Night averaged −25.1 and −25.0 LUFS. Kalimba’s original pool and its fourth tuning averaged −24.9 and −25.0 LUFS. With the expanded scale pools, six-seed means are −25.1 LUFS for Night, −25.0 for Kalimba, −24.7 for Handpan and −24.9 for Handpan grooves. All four retain their trims. Before adding strings and harp, the revised Mystical phrases averaged −24.7 LUFS over six seeds with the existing −1.5 dB trim, within 0.1 LU of the measured median.

With the softer strings and stronger drone, Santoor averages −31.3 LUFS
over six seeds, down from −24.9 LUFS in v2.5.0. Keep the +1.5 dB trim.
Matching the median would raise the hammer strikes by 6.5 dB and undo
the reduction in strike volume chosen for practice. The spread across presets is 7.0 LU.

Across six 90-second measurements the revised Majestic averaged −24.8 LUFS
without clarinet and −24.9 LUFS with it. Mehfil averaged −25.7 LUFS.
These means moved by at most 0.2 LU from the previous phrases, so all
three mixes keep their existing trims.

The revised Handpan and Handpan grooves averaged −24.6 and −24.7 LUFS
respectively across six 90-second measurements, unchanged to the nearest
0.1 LU. Both keep their existing trims.

With varied phrases, Celestial averaged −24.8 LUFS across six seeds
(−25.4 to −24.5 LUFS, 90 seconds each). That matches the preset median
at the existing 0 dB trim.

Using the same six-seed test, Shruti box and bells averaged −24.9 LUFS
with both the original and revised phrases. It keeps its −0.5 dB trim.

With the revised presets, the six-seed test using 90-second measurements gave a median of −24.8 LUFS. Both Mystical versions averaged −24.6 LUFS and Celestial −24.9 LUFS. With horns and strings alone, Majestic averaged −25.3 LUFS at −3 dB trim. Raising the trim to −2.5 dB brings it to the preset median.

Adding the clarinet at that level brought Majestic to −24.2 LUFS.
With the extra 0.5 dB attenuation, six 90-second measurements averaged
−24.7 LUFS with clarinet and −24.8 without. The three clarinet mixes
on the listening page peak between −13.2 and −11.2 dBFS. Recreate
the comparison with `DEMO_ONLY=majestic DEMO_MINUTES=1.5 ./gradlew :core:renderDemos`.

The six-seed check for the standing and free practice update gave −24.8 LUFS for Celestial and −25.5 for Mehfil at 90%. Mystical measured −22.6 before reducing it by 2 dB and Majestic −22.2 before reducing it by 2.5 dB. The nine 90-second samples of the three new arrangements measure −25.5 to −24.4 LUFS with those changes. Render the comparisons with `DEMO_MINUTES=1.5` and `DEMO_ONLY=take-` or `DEMO_ONLY=tempo-`.

At 75%, Mehfil averages −25.9 LUFS across six seeds, 1.1 loudness units below
the median. The +0.5 dB trim keeps the balance of the approved Courtyard
renders during quiet practice.

What the trims can't even out:

- **Seeds.** Santoor ranged from −31.9 to −30.7 LUFS across the six
  pieces. The key, mode and number of strikes all affect the reading.
- **Phone speakers.** Removing bass below 150 Hz brings Santoor down to
  −32.5 LUFS. Night loses about 3 LU. The spread across presets reaches
  8.1 LU in this test. The trims target full-range playback.

Add a new preset with trim 0, run `measureLoudness` and set the suggested
trim, rounded to 0.5 dB.

### Measurements

After the instrument revisions and automatic echo, six-seed mean loudness
was −24.6 LUFS for Bansuri, −24.8 for Solo Bansuri, −25.0 for Kalimba,
−24.6 for Handpan, −24.7 for Handpan grooves and −24.8 for Loops.
The median was −24.8 LUFS. Santoor retains its deliberately quieter
balance at −31.2 LUFS. The existing preset trims still fit. The full
render covered 125 files with no invalid samples.

The first No Mat preview used the following three-minute renders, before the Celestial and Majestic revisions.
The full check with 90-second base tracks produced 148 renders with no invalid samples.

| Render | Peak | RMS | Loudness | Energy split |
|---|---|---|---|---|
| Celestial | −11.1 dBFS | −26.5 dBFS | −24.6 LUFS | 24 / 68 / 6 / 2% |
| Majestic | −12.1 dBFS | −26.6 dBFS | −24.6 LUFS | 21 / 64 / 11 / 4% |
| Mystical | −9.8 dBFS | −25.5 dBFS | −23.5 LUFS | 16 / 77 / 5 / 1% |
| Mehfil at 90% | −8.6 dBFS | −27.4 dBFS | −25.2 LUFS | 16 / 68 / 12 / 4% |

These v2.6.0 measurements come from `./gradlew :core:renderDemos` at
44.1 kHz. The fixed presets use one seeded three-minute render each,
with trims applied and the Music lab switches off. The mixer uses its
default music volume of 0.7. The app defaults to 0.6, which is 1.3 dB
lower. The 90-second ambience renders use the reverb without the mixer.
The energy split is measured in the combined left and right signal
below 150 Hz, from 150 to 1,000 Hz, from 1 to 3 kHz and above 3 kHz.

| Render | Peak | RMS | Loudness | Energy split |
|---|---|---|---|---|
| Deep drone | −12.9 dBFS | −27.0 dBFS | −24.9 LUFS | 16 / 70 / 11 / 3% |
| Night | −14.2 dBFS | −27.2 dBFS | −25.2 LUFS | 28 / 59 / 11 / 3% |
| Tanpura | −8.7 dBFS | −29.2 dBFS | −24.6 LUFS | 3 / 34 / 38 / 25% |
| Singing bowls | −7.9 dBFS | −29.3 dBFS | −24.6 LUFS | 11 / 79 / 8 / 2% |
| Singing bowls and pad | −7.4 dBFS | −27.8 dBFS | −25.7 LUFS | 12 / 77 / 9 / 2% |
| Shruti box | −14.8 dBFS | −27.2 dBFS | −25.0 LUFS | 15 / 67 / 13 / 4% |
| Shruti box and bells | −13.8 dBFS | −27.5 dBFS | −25.2 LUFS | 15 / 67 / 14 / 5% |
| Bansuri | −13.6 dBFS | −28.0 dBFS | −25.8 LUFS | 9 / 83 / 7 / 2% |
| Mehfil | −9.1 dBFS | −27.9 dBFS | −25.7 LUFS | 15 / 69 / 13 / 4% |
| Solo Bansuri | −15.1 dBFS | −28.0 dBFS | −24.5 LUFS | 5 / 85 / 8 / 2% |
| Choir (one seeded arrangement) | −11.2 dBFS | −27.8 dBFS | −25.4 LUFS | 4 / 69 / 22 / 6% |
| Kalimba | −8.7 dBFS | −28.1 dBFS | −24.0 LUFS | 4 / 72 / 19 / 5% |
| Handpan | −9.3 dBFS | −27.3 dBFS | −24.6 LUFS | 11 / 79 / 8 / 2% |
| Handpan grooves | −11.3 dBFS | −27.1 dBFS | −24.8 LUFS | 8 / 79 / 11 / 2% |
| Santoor | −11.4 dBFS | −33.4 dBFS | −30.7 LUFS | 23 / 46 / 19 / 12% |
| Loops | −9.9 dBFS | −28.7 dBFS | −25.6 LUFS | 6 / 78 / 12 / 3% |
| Mystical | −10.2 dBFS | −24.8 dBFS | −22.8 LUFS | 15 / 81 / 3 / 1% |
| Rain (ambience) | −20.6 dBFS | −36.6 dBFS | −31.7 LUFS | 2 / 18 / 29 / 51% |
| Stream (ambience) | −20.0 dBFS | −36.5 dBFS | −33.0 LUFS | 3 / 42 / 33 / 22% |
| Forest (ambience) | −21.8 dBFS | −40.2 dBFS | −34.6 LUFS | 0 / 6 / 25 / 69% |
| Wind (ambience) | −20.2 dBFS | −38.0 dBFS | −36.1 LUFS | 19 / 60 / 16 / 5% |
| Ocean (ambience) | −17.4 dBFS | −36.6 dBFS | −34.1 LUFS | 25 / 52 / 12 / 11% |
| Crickets (ambience) | −31.0 dBFS | −48.7 dBFS | −42.6 LUFS | 0 / 2 / 15 / 84% |
| Fire (ambience) | −18.1 dBFS | −40.4 dBFS | −38.5 LUFS | 27 / 54 / 7 / 11% |
| Chimes (sequence, music off) | −11.9 dBFS | −30.9 dBFS | −25.1 LUFS | 4 / 79 / 13 / 4% |
| Gong (music off) | −12.5 dBFS | −32.7 dBFS | −25.6 LUFS | 44 / 54 / 1 / 0% |

The full render also covers each of the 13 Choir arrangements, the
original voices-only Choir presets with pure tuning, the three tabla
accompaniments, Custom mixes, Ebb and flow and time-of-day raga variants.
All 98 outputs contained zero NaN samples. The largest adjacent-sample
jump among the fixed preset renders was 0.13 (Tanpura). Fire reached 0.21
during a crackle. The gong puts 44% of its measured energy below 150 Hz,
which helps explain why it can sound thinner on a small speaker.

These are signal measurements. Use the phone and headphones to judge
the sound and balance.

## Adding a preset

For percussion, see [Percussion for future presets](#percussion-for-future-presets).

1. Write a class implementing `Music` in `core/.../audio/`: schedule notes by
   sample time inside `render`, keep voices in lists and drop finished ones
   with `renderAll`, keep allocation out of per-sample loops.
2. Add it to `MusicPreset` (label and one-line description, shown in
   the Listening Room), to `MusicPreset.playable` and to `createUntrimmed` in `Music.kt`.
   If it sits on a drone or holds chords, take its frequencies from a
   `Tuning` and add it to `MusicPreset.pureTunable`; keep `MusicOptions`
   away from its random generator.
3. Render it (`RenderDemos` picks it up through `playable`), check the
   levels, jumps and energy split against the table above, set its trim
   with `measureLoudness` (Even loudness, above), and convert a sample for
   the user (`AGENTS.md`).
4. Describe the new preset here and update the [settings table](ui.md#settings).
   Check the fixed preset count against `MusicPreset.playable` here, in
   the [README](../README.md#music) and in the [project layout](../AGENTS.md#layout).

## Custom mix

`MusicPreset.CUSTOM` combines a `Ground` (None, Deep drone, Shruti box,
Tanpura) and `MixVoice` (None, Bansuri flute, Kalimba, Soft bells, Singing
bowls). `MusicOptions.ground` and `.voice` default to Tanpura and Bansuri.
`MixHarmony` chooses one tonic and raga from the seed and optional day part
before constructing the instruments. Both layers use that raga's notes;
accompaniment uses Sa and Pa, or Ma for ragas without Pa. Pure tuning uses
one tonic reference in both layers. The flute retains its ascent/descent
rules when memory is on.

The deep drone contributes only its low ground, held on the tonic; the
shruti keeps its second reed on Pa or Ma rather than switching. Tanpura
uses its accompaniment mode, without harp sweeps. Voice layers remove the
flute's built-in pad and the kalimba's drone. Soft bells keeps the original
Shruti bell melody generator without reeds or air. It follows the shared
raga, which can omit Pa. Bowls use notes of the shared scale.
Each layer receives the same energy. When both play, the ground is reduced
to 55% before adding the voice; the shared reverb room is 0.8. These initial
balances need a listening verdict on the phone. None/None is silent music,
with nature and practice chimes still available.

Custom mix stays outside `MusicPreset.playable`, the fixed-preset Shuffle
pool. The app may
add CUSTOM to that pool with `shuffleMixes`; when chosen through Shuffle,
it generates a non-empty ground/voice pair. Lab changes keep that pair,
and practice handover carries its options. The single editable mix slot
is separate from shuffled and replayed pieces. Saved pieces store layer
names as text; an unknown layer makes only that piece unplayable.

`renderDemos` also writes `mix-<ground>-<voice>.wav` for all 19 non-silent
choices; `DEMO_ONLY=mix-` selects them.

Initial three-minute renders (44.1 kHz, seed 42, memory on) measured peaks
from −18.7 to −8.6 dBFS and loudness from −33.6 to −24.3 LUFS across the
19 audible choices, with no NaNs. Soft bells alone was −33.6 LUFS; its
pairs were −32.8 to −29.3 LUFS, deliberately still soft pending listening.
Other paired voices were −27.1 to −24.3 LUFS, near the fixed presets.
Tanpura alone had the largest adjacent-sample jump, 0.16; paired tanpura
was 0.09. Rendering ran at least 135 times real time on this Mac; that is
not a phone performance measurement.
