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
   now, and ten entries show a variation (the notes in
   `credits.json`, listed in `docs/images.md`). Two generated images,
   Twisted Roots and Eye of the Needle, are close recreations of reference
   photos of unknown origin; regenerate them from the description alone if
   the app is ever shared beyond personal use.
3. **Consider a Hatha Digestion focus.** Yin Digestion shipped in v2.2.0.
   A Hatha version could draw on Satyananda's Pawanmuktasana part 2
   (the digestive or abdominal group) and the Shankhaprakshalana series.
   Consider an abdomen target, missing poses and a template that favours
   twists, folds and gentle prone backbends. Present the sequence as
   traditional practice and avoid medical claims.
4. **Music controls.** Music and nature already have separate volumes.
   Open controls include a fixed key, a sparse/dense setting and a default
   preset per style.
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
14. **Add more poses** to the Hatha and Yin libraries.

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
5. **Keep what you loved.** Saved and History show the scale, raga, chord
   or drone tones for each playable piece. Open ideas include a music
   choice per style, custom names for saved pieces and using a saved
   piece by default. ⚠️ Saved pieces can sound different after a
   synthesiser update. The changelog records affected presets. Keeping
   older composing code for each preset version is still an open decision
   (`docs/audio.md`, The presets).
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
7. **Custom mixes: listening verdict and named mixes.** Mix-and-match layers
   is implemented: Ground and Voice in Custom mix, and optional combinations
   in Shuffle. Technical rendering checks cannot settle the balance by ear;
   compare the pairs on the phone. Saved stars preserve a pair and seed;
   user-named mix recipes remain an open idea.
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
9. **Even loudness.** Preset trims target similar full-range loudness.
   Santoor is deliberately quieter as of v2.6.0. Check the balance by
   ear and decide whether to adjust for playback on small speakers.
   Night loses about 3 loudness units in the bass-filtered measurement.
   See [Even loudness](docs/audio.md#even-loudness).
10. **Raga by time of day: awaiting the user's verdict.** Built for
    Bansuri, Solo Bansuri, Tanpura, Shruti box and bells, Santoor and Custom
    mix (`docs/audio.md`, Raga by time of day). Open: the hours (5,
    11, 17, 21) are fixed, not tied to sunrise; a practice that crosses a
    boundary keeps its raga; the bells have one scale for most parts of
    the day, so they vary less than before. The app shows the chosen raga
    during playback and on playable saved pieces.
11. **Try a calmer Courtyard for practice.** Compare the
    [tempo trial](docs/audio.md#courtyard-listening-notes) with the current
    version during holds and transitions, including Moonlight. Keep the
    preferred arrangement and existing saved playback intact. Once the
    tempo is settled, audition more reverb and a quiet, filtered echo on
    the lead separately. Check that bass and drum attacks stay distinct
    and spoken cues and bowls remain clear.
12. **Revisit selected older presets by ear.** Choose targets with the
    listener first. Isolate the parts, identify the specific problem and
    compare the same seed at matched loudness before changing shared
    voices. Keep unaffected presets and their replay checks intact.

## Bugs / known issues

### Confirmed bugs

None open.

### Unverified / needs a decision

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
3. **Few tests for `app/`**: the unit tests cover backup, replay metadata
   and practice dates. The controller, service, on-device storage and
   screens are checked by hand on the emulator. A Robolectric test for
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
