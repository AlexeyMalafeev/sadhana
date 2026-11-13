# Sadhana Backlog

Open work, ordered roughly by priority within each section (higher first).
Fixed or shipped entries move to `CHANGELOG.md` and are pruned from here.
The ⚠️ marks in `docs/*.md` point at the same items.

## Features (requested)

1. **Intro splash screen, with an on/off toggle in Settings.** A short intro
   when the app opens, before the home screen. Open questions: what it shows
   (the lotus and the name fading in, a line of text, a soft bowl chime or
   silence), how long (about 2 s, tap to skip), and whether it is on by
   default. Android 12+ already shows the system splash (the launcher icon on
   the dark background) while the app starts; this would follow it, so it
   should feel like a continuation rather than a second logo. The toggle goes
   in Settings › Display and is stored in `Settings` (a new field with a
   default is safe, see `docs/ui.md`).
2. **Replace the images that show a variation.** Every pose has an image
   now, but nine show a variation rather than the exact pose (the notes in
   `credits.json`, listed in `docs/images.md`). Two generated images,
   Twisted Roots and Eye of the Needle, are close recreations of reference
   photos of unknown origin; regenerate them from the description alone if
   the app is ever shared beyond personal use.
3. **A "bowel health" focus.** Traditional sources do have a digestive
   group: Satyananda's *Asana Pranayama Mudra Bandha* describes the
   Pawanmuktasana part 2 series ("digestive/abdominal group": leg lock,
   rocking and rolling, the sleeping abdominal twist, boat) and the five
   Shankhaprakshalana asanas (Tadasana with the arms up, Swaying Palm Tree,
   Waist Rotating, Twisting Cobra, Abdominal Massage squat), and recommends
   Vajrasana after meals. Design: a new `Target` (abdomen) tagged on the
   relevant existing poses (twists, Knees to Chest, Garland, prone
   backbends, forward folds; for Yin, twists, Child's Pose, Caterpillar,
   Squat, Happy Baby), the missing poses added to the library, a skeleton
   and weights in `Templates.kt` that favour twists, compression and
   gentle prone backbends, and a caution that the practice is for an empty
   stomach. Describe it as traditional; make no medical claims. Decide the
   label ("Bowel health", "Digestion") and whether it exists for Yin too.
4. **Music controls.** The six new presets and the ambience layers are
   built (`docs/audio.md`) but untested by ear: tune them from the user's
   feedback on `docs/samples/`. Possible controls still open: a fixed key
   instead of a random one, a sparse/dense setting, a default preset per
   style and a separate volume for the nature sounds (now tied to the music
   volume).
5. **A softer voice.** The current voice is the highest-quality installed
   Indian English voice at pitch 0.95 and the chosen speed (`docs/voice.md`),
   and the user finds it harsh. Options, cheapest first: let the user pick
   from the installed English voices in Settings with a preview (Google's
   engine ships several Indian English voices, female and male); lower the
   pitch a little; lower the speech volume relative to the chimes
   (`TextToSpeech.Engine.KEY_PARAM_VOLUME`); or synthesise each cue to a
   file ahead of time and play it through the `Mixer` with a gentle low-pass
   and some reverb, which can soften the timbre itself but delays cues
   that aren't known in advance (swaps). Try the first three before the
   last.

6. **Spoken instructions (optional).** Read a pose's "How to" text (the
   description, then the cues) aloud during the practice, as a setting under
   Voice, off by default. Open questions: when to speak it (during
   get-ready or the rest before the pose, or at the start of the hold), what
   to do when the text is longer than the rest (shorten to the description,
   or carry on into the hold), whether to skip it for poses done in the last
   few practices, and how it fits with the chime and the name already
   spoken. Ducking already lowers the music while the voice speaks
   (`docs/voice.md`).
7. **Audio manners.** The music never requests audio focus, doesn't react
   to headphones being unplugged (`ACTION_AUDIO_BECOMING_NOISY`) and has no
   media session (found by code search on 2026-11-10, not confirmed on a
   phone). Expected effect: it keeps playing during a phone call, moves to
   the loud speaker when earphones come out, and ignores earbud buttons.
   Request focus for the music (pause or duck on loss), pause on unplug,
   and add a `MediaSession` so earbud buttons pause and skip.
8. **Choose the length in minutes.** Length is set by pose count, hold
   scale and rest, and the home screen answers "About N min". Offer "I have
   20 minutes" as the input and let the generator fit the pose count.
9. **Repeat a practice.** History stores the pose ids, so "Do this one
   again" from a history entry is cheap; saved favourite practices follow
   from it.
10. **A smarter "Surprise me".** It picks a focus uniformly at random. Lean
    towards the foci neglected in recent history, and show the balance of
    foci over the past weeks on the History screen.
11. **A sitting mode.** A meditation and breathing timer built on the
    Listening Room: interval bowls, a paced breath cue (for example nadi
    shodhana or a slow even breath), the same music.
12. **Automatic backup.** Backups are manual. Write the backup file to a
    folder chosen once (a persisted Storage Access Framework permission)
    after each practice. `android:allowBackup` is already true, so Google's
    device backup may cover the data when enabled on the phone; unverified.
13. **Health Connect (optional).** Write each practice as a yoga exercise
    session; needs no network.

## Music (audit of 2026-11-10)

Ranked by expected effect on what is heard. None is judged by ear yet.

**Approach: toggles, not replacements.** Each change below that alters an
existing sound ships beside the current behaviour with a switch in a
"Music lab" section of the Listening Room, off by default, so it can be
compared over weeks and reversed. Flipping a switch restarts the same
preset with the same seed, so only that feature differs. New `Settings`
booleans with defaults are safe (`docs/ui.md`). A switch that has clearly
won or lost after a few weeks is retired and the losing code deleted, so
the number of combinations to render and maintain stays small. New presets,
layers and nature sounds are additions and need no switch.

**Order of work** (the numbers are the items below, which stay ranked by
effect). One at a time, since they all touch the same synthesiser and
Listening Room files; a new session each, except the two pairs.

1. Item 9, even loudness: measured and trimmed (`docs/audio.md`, Even
   loudness); the by-ear check and the phone question are open.
2. Item 5, keep what you loved: built (history, Saved list, Shuffle
   skips); the per-style choice is left.
3. Item 6, the reverb: everything passes through it, so settle it before
   judging new sounds.
4. Items 1 and 4 together, following the practice and slow change: both
   need the same "energy" input on each preset, driven by the practice
   clock in a practice and by a slow wave in the Listening Room.
5. Items 2 and 10 together, melodies with memory (Bansuri first) and raga
   by time of day: built, awaiting the verdict (see each item).
6. Item 8, new presets and nature sounds: built (v1.9.0), awaiting the
   verdict.
7. Item 7, layers: last, because it restructures every ground and voice;
   cheaper once the voices have settled and some switches are retired.

1. **Music that follows the practice: awaiting the user's verdict.** Built
   (`docs/audio.md`, Ebb and flow; `docs/practice_session.md`, The music
   follows the practice): every preset has an energy input, the practice
   clock sets it, and a Music lab switch (on by default) turns it off.
   Unheard by anyone so far. To judge by ear: whether each preset's low
   end is too bare or too quiet (the handpans and Bansuri nearly stop in
   savasana); whether the peak additions (the shruti box's high reed, two
   sung bowls, the answering harp, the handpan's mid-bar octave) belong;
   whether Yin and Gentle, which never reach the neutral level, feel too
   thin; whether changes between poses are heard as jolts. The curve's
   numbers are in `PracticeEnergy.kt`, each preset's in its own file.
2. **Melodies with memory: Bansuri awaiting the user's verdict.** Built
   for the flute (`docs/audio.md`, Bansuri; a Music lab switch, on by
   default), unheard by anyone so far. To judge by ear: whether returns
   are heard as returns or as too much repetition (the shares are in
   `Alap.compose`); whether answers 2–3.5 s after a phrase crowd the
   silences; whether the opening is too slow without Ebb and flow (4–7
   minutes to the top) or too abrupt with it (the range jumps with each
   pose); whether the catch phrases sound like their ragas (written from
   memory of the usual textbook forms, not checked by a musician); whether
   the morning ragas with komal Re and Dha (Bhairav, Ahir Bhairav) suit a
   practice. Left: the kalimba, shruti bells and tanpura still pick each
   note by a random walk; rare ornaments (grace notes, andolan on
   Bhairav's Re and Dha) are not attempted.
3. **Pure tuning: awaiting the user's verdict.** Built as the first Music
   lab switch (`docs/audio.md`, Tuning), off by default, unheard by anyone
   so far. Once the user has lived with it: make it the default and delete
   the equal-tempered path for those presets, or delete the switch. Open
   choices to revisit with their feedback: the minor seventh (9/5 now;
   16/9 is the alternative), the bowls' sixth (27/16), and whether Choir
   and the bowls gain anything.
4. **Slow change inside a preset: awaiting the user's verdict.** Built with
   item 1 (`docs/audio.md`, Ebb and flow): in the Listening Room the energy
   follows a wave of 6–10 and 3–5 minutes, with a bloom or a hush every
   12–25 minutes; registers shift with it. Left: rare events with material
   of their own (now a bloom only pushes a preset to its peak layer), and
   anything like form (sections, a return).
5. **Keep what you loved.** Built: each practice's music (preset, seed,
   Music lab switches) is in history and can be played again, a star keeps
   a piece in the Listening Room's Saved list, and Shuffle passes over
   presets marked to be left out (`docs/ui.md`, Listening Room). Left:
   a music choice per style (Hatha, Yin), which undoes v1.2.0's "one
   choice everywhere" and needs a design; names or the key ("Bansuri in
   D") to tell saved pieces of one preset apart, now only the time saved
   does; making a saved piece the standing choice for the app's start and
   practices. ⚠️ Saved pieces break silently when a preset's code changes
   (`docs/audio.md`, Playing a piece again): items 2 and 10 below
   will each do that to the presets they touch. Item 1 avoided it by
   leaving every preset untouched at neutral energy (checked with
   `./gradlew :core:fingerprint`); items 2 and 10 still need the decision:
   accept it, or keep the old composing code per preset version.
6. **A better reverb: awaiting the user's verdict.** Built (`docs/audio.md`,
   The reverb): a 20 ms pre-delay, a stereo input, slowly drifting comb
   lengths and a smaller room for Kalimba and the two Handpans; loudness
   trims re-measured. Unheard by anyone so far. To judge by ear: whether
   the plucked presets still ring; whether the drift is audible as chorus
   or a slow wavering on held notes (Deep drone, Shruti box, the flute),
   in which case lower `MOD_DEPTH_MS`; whether the smaller rooms are too
   dry or the others should shrink too (Tanpura, Singing bowls); the
   chimes, now 1 LU louder. The Listening Room page has the old Kalimba
   and Handpan renders beside the new ones; delete
   `docs/samples/old-reverb-*.m4a` and that section once settled.
7. **Mix-and-match layers.** Bansuri already runs a tanpura inside it.
   Design agreed with the user (2026-11-10): one new entry in the Music
   list, "Custom mix", beside Shuffle and the fixed presets, which all stay
   as they are. Choosing it shows two pickers: **Ground** (None, Deep
   drone, Shruti box, Tanpura) and **Voice** (None, Bansuri flute, Kalimba,
   Soft bells, Singing bowls), played together in one shared key and scale;
   nature sounds stay a separate third choice. About a dozen pairs, some
   nine of them new. Night, Choir and Handpan are whole pieces and stay
   presets only. Shuffle keeps to the fixed presets unless a switch,
   "Shuffle also tries new combinations", is on (off by default). The
   work: every ground and voice must accept a key and scale handed to it
   (only `TanpuraMusic` does, through `fixedRoot`), and the pairs will
   need level balancing by ear. Open: saved, named mixes instead of a
   single Custom mix slot.
8. **New presets and nature sounds: awaiting the user's verdict.** Built
   in v1.9.0 (`docs/audio.md`: Santoor, Loops, Ambience, Chimes), unheard
   by anyone so far. To judge by ear: whether the Santoor sounds like
   hammered steel strings or like a harp or guitar (the hammer is
   low-passed noise; a real one adds a knock), and whether its bounces
   are too mechanical; whether Loops is too sparse (it has silences of a
   few seconds by design) and whether its held notes and piano notes
   belong together; whether the gong is deep enough on headphones and
   still audible on the phone speaker, and whether one gong is a better
   ending than three bowls (Settings › Chimes switches back); whether
   the ocean's waves break or merely swell, the crickets are piercing at
   high volume, and the fire's crackles sound like wood or like vinyl.
   Not built: any further presets or sounds.
9. **Even loudness.** Done by measurement: each preset has a trim that
   brings its BS.1770 loudness to the median (spread 3.4 LU before, 0.4
   after; `docs/audio.md`, Even loudness). Open: check by ear, and decide
   whether to match for a phone speaker instead, where Night still sounds
   about 3.5 LU quieter than the rest because its bass is lost.
10. **Raga by time of day: awaiting the user's verdict.** Built for
    Bansuri, Tanpura and Shruti box and bells (`docs/audio.md`, Raga by
    time of day; a Music lab switch, on by default). Open: the hours (5,
    11, 17, 21) are fixed, not tied to sunrise; a practice that crosses a
    boundary keeps its raga; the bells have one scale for most parts of
    the day, so they vary less than before; showing the raga's name
    ("Bansuri · Yaman") would need the name in `MusicPiece` or the label
    computed from the seed.

## Bugs / known issues

### Confirmed bugs

None open.

### Unverified / needs a decision

1. **Removing a pose in the preview ignores counterposes**
   (`docs/generator.md`). Removing Child's Pose after Camel leaves Camel
   without its counterpose; removing Camel leaves a Child's Pose that is no
   longer needed (and may be the second one in the practice). Either remove
   the pair together, or offer only Swap for poses in a pair.
2. **Swapping a pose that had a counterpose keeps the counterpose**: swap
   Camel for Cobra and the Child's Pose after it stays. Harmless, but the
   practice then has a pose it doesn't need.
3. **Swap can put a strong pose first.** The rule that a Hatha practice
   opens with a quiet warm-up pose applies only when generating; swapping
   the first pose can bring in Downward Dog or a lunge.
4. **Slots handed over when a block runs short ignore the block caps**
   (`docs/generator.md`): in a long practice with many blocked poses, a
   block can exceed its usual maximum (for example a fourth twist). Rare;
   decide whether to respect the caps and accept a shorter practice.
5. **A practice in progress is lost if Android kills the app**
   (`docs/practice_session.md`): the clock lives only in memory, and
   nothing is recorded in history. The foreground service makes this
   unlikely but not impossible (aggressive battery savers on some phones).
6. **Similar poses can follow each other**: a Yin practice opened with
   Reclining Butterfly followed by Butterfly (same shape, lying then
   sitting). A notion of pose "families" that shouldn't sit next to each
   other would prevent it.

## Engineering

1. **Machine-specific paths**: `gradle.properties` pins
   `org.gradle.java.home` to `/opt/homebrew/opt/openjdk@17`, and the
   `gradlew` script itself still needs `JAVA_HOME` exported. Move the JDK
   path to `local.properties` or the environment so another machine (or
   CI) can build.
2. **No CI.** A GitHub Actions workflow running `./gradlew :core:test`
   (and `:app:assembleDebug`) on every push would catch broken rules
   without the emulator.
3. **Few tests for `app/`**: only the backup format has unit tests; the
   controller, service, storage and screens are only checked by hand on
   the emulator. A Robolectric test for
   `Store` and `SessionController.record` would cover the riskiest parts
   (history and settings persistence).
4. **Show the version** (`versionName`) on the About screen, so bug reports
   can say which build they came from.
5. **Saved-data migrations** (`docs/ui.md`): settings and history have no
   version field. Add one before the first change that renames or
   restructures a field. (A history file that fails to decode is now moved
   aside instead of overwritten, and the backup file has a version.)
   v1.2.0 already reset the music choice by renaming fields.
6. **The signing key has one copy.** `~/.android/sadhana-release.jks` and
   `sadhana-signing.properties` exist only on the development Mac. If they
   are lost, no update can install over the app. Keep a copy somewhere
   safe (the user's call where).

## Ideas

Unprioritised; each needs a design decision before work starts.

None yet beyond the requested features above.
