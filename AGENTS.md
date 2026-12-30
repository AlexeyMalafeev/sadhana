# Sadhana — a personal yoga practice app

An ad-free Android app for short daily yoga practices, built for one
person. It generates structured Hatha and Yin practices (see
`METHODOLOGY.md`) and guides them with a countdown, spoken cues and
singing-bowl chimes. Free practice runs a timer without suggested poses
or spoken cues. The phone synthesises music live during practice and in
the Listening Room.
Kotlin, Jetpack Compose, no network access, no analytics. The repository is
public. The APK is delivered through GitHub Releases.

## Building

- JDK 17 is required. The macOS `/usr/bin/java` is a stub that fails, so
  export it first: `export JAVA_HOME=/opt/homebrew/opt/openjdk@17`.
  `gradle.properties` also pins `org.gradle.java.home` to that path, and
  `local.properties` (gitignored) points at the SDK in
  `~/Library/Android/sdk`. Both are machine-specific (BACKLOG, Engineering 1).
- `./gradlew :app:assembleDebug` builds `app/build/outputs/apk/debug/app-debug.apk`
  (application id `io.github.alexeymalafeev.sadhana.debug`, so it installs
  next to the release build, labelled "Sadhana Debug"). Never hand it to the
  user as an update: it is a separate app with its own, empty history.
- `./gradlew :app:assembleRelease` builds the minified, signed release APK
  (id `io.github.alexeymalafeev.sadhana`). The signing key is **not** in the
  repository: `app/build.gradle.kts` reads
  `~/.android/sadhana-signing.properties`, which points at
  `~/.android/sadhana-release.jks`. Without them the release build is
  unsigned. Never regenerate the key: an APK signed with a different key
  can't update the installed app, and the user would lose their history.
- Toolchain: AGP 8.7.3, Kotlin 2.0.21, Gradle 8.11.1, compileSdk and
  targetSdk 34, minSdk 26. The AndroidX library versions were chosen to
  compile against SDK 34; newer ones may require compileSdk 35, which isn't
  installed.

## Testing

### Core and audio

- Run `./gradlew :core:test` after every change to `core/`. It covers the
  generator, practice clock and audio. The tests generate thousands of
  practices across styles, focuses and lengths, using 40 seeds per
  combination and varying difficulty and pose opt-ins. They check the
  requested hold count (one per side, capped at eligible standing holds for No Mat),
  block order, counterposes, exclusions, difficulty limits and duplicates.
  They also check swaps, the variety penalty, how focus affects the mix,
  the position of Sun Salutations after the warm-up, total duration and
  the countdown at each step. Library checks cover unique ids and valid
  counterposes. `ReplayTest` checks that the same preset, seed and options
  produce the same samples under identical conditions. `MajesticTest`
  checks that the clarinet follows the flute's Alap timing, has a distinct
  tone and leaves the horn and string parts intact as practice energy changes.
- Run `./gradlew :core:fingerprint` before and after any change in
  `core/.../audio/`. It prints a checksum for each preset and selected
  variants using a fixed seed. With every Music lab switch off, each
  preset must play exactly as before. Investigate every changed checksum
  and document intentional changes to saved playback in the changelog.
  Compare runs on the same machine. For Majestic, check all three lines.
  `MAJESTIC` is horns and strings, `MAJESTIC/OLD` adds the original frame
  drum and `MAJESTIC/ALAP` adds the clarinet to the drum-free mix.
- `./gradlew :core:alapSamples` prints Alap phrases in sargam (Indian
  solfège) for Yaman, Bhairav, Desh and Malkauns. Read them after any
  change to `Alap.kt` to judge how the phrases sound together. The tests
  check the raga rules and the return of earlier phrases. For Majestic's
  Bhimpalasi clarinet, use the Majestic renders below.
- `./gradlew :core:samples` prints a handful of generated practices. Read
  them after any change to the library or the templates: the tests catch
  broken rules, not awkward practices.
- `./gradlew :core:renderDemos` renders the fixed music presets, Music lab
  variants, Choir arrangements, Custom mixes, nature sounds and chimes to
  WAV in `core/build/demos/`. The base preset renders are three minutes and
  the nature sounds are 90 s by default. Use `DEMO_MINUTES=2` for shorter
  base renders and `DEMO_ONLY=santoor` to select files by name. The report
  includes peak and RMS levels, adjacent-sample jumps, energy per frequency
  band, near-silent stretches, render speed and counts of invalid samples
  (NaN). Run it after any change in `core/.../audio/` and compare the levels
  with `docs/audio.md`. To reproduce the three Majestic comparisons on the
  listening page, run `DEMO_ONLY=majestic DEMO_MINUTES=1.5 ./gradlew :core:renderDemos`.
  The base render has Melodies with memory off. The `-clarinet` takes
  and `flow-majestic.wav` include the clarinet.
- If a change alters a preset's loudness, run `./gradlew :core:measureLoudness`.
  By default it skips the first 10 seconds of each render and measures
  the next three minutes for each of six seeds. Use `DEMO_MINUTES=1.5`
  for the 90-second measurements in [Even loudness](docs/audio.md#even-loudness).
  Update the preset's `trimDb` or the relevant mix correction. Majestic's
  clarinet mix has a separate level in `MusicPreset.trimFor` so older
  pieces keep their volume.

### Listening checks

Compare renders by ear when possible, including isolated parts and the
full mix. Distinguish listening impressions from measurements.
Convert samples with `afconvert -f m4af -d aac -b 128000 in.wav out.m4a`
and save them in `docs/samples/`. Keep the track list in
`tools/listening/index.html` in sync with the samples. Open that page
directly in a browser to listen and share its local path with the user.
No server or publishing step is needed.

### Android app

`./gradlew :app:testDebugUnitTest` checks the backup format, merge, music
replay metadata and practice dates. Run it after changing `app/.../data/`.

For anything in `app/` (screens, the session service, audio output, the
voice), check it on the emulator:

- Start it headless:
  `~/Library/Android/sdk/emulator/emulator -avd headfu36 -no-window -no-audio -no-snapshot-save -no-boot-anim -gpu swiftshader_indirect`
  Run it in the background. The virtual devices are shared across projects.
  Add `-read-only` for a disposable session whose changes disappear on exit.
  Use `adb devices` and `adb -s <serial> emu avd name` to identify your
  emulator. Set `export ANDROID_SERIAL=<serial>` for the commands below
  and wait for `adb shell getprop sys.boot_completed` to print `1`.
- `adb install -r <apk>`, `adb shell am start -n io.github.alexeymalafeev.sadhana.debug/sadhana.app.MainActivity`,
  screenshots with `adb exec-out screencap -p > shot.png`, taps with
  `adb shell input tap X Y` (screen is 1080×2400). To find a button's
  coordinates, `adb shell uiautomator dump` and read the `bounds`.
- For a short practice, use the [temporary debug settings](docs/ui.md#temporary-debug-settings)
  and restore the original preferences afterwards. The example gives you
  a roughly three-minute guided practice or a one-minute Free practice
  to check music handover, Saved and History.
- Check `adb logcat` for `FATAL`/`AndroidRuntime` after each run. Stop the
  emulator with `adb emu kill` when done.
- The emulator can't tell you how the music or the voice sounds, or how the
  app behaves with the screen off on a real phone. Say so when reporting.

## Layout

```
core/                         plain Kotlin (JVM), no Android: all logic and synthesis, unit-tested
  model/Model.kt              Style, Position, Target, Role, Focus, Asana
  library/HathaLibrary.kt     the 91 Hatha poses
  library/YinLibrary.kt       the 37 Yin poses
  library/Library.kt          lookup by id and style
  library/SunSalutation.kt    the 12-position Surya Namaskara with breath cues
  plan/Plan.kt                SessionParams, Preferences, PlanItem, SessionPlan, Timing (holds, durations)
  plan/Templates.kt           block order, skeletons, weights, caps per style and focus
  plan/Generator.kt           builds practices, swaps poses and adds poses to a preview
  run/SessionRunner.kt        the practice clock: phases, skip, swap, pause, chime and speech cues
  run/PracticeEnergy.kt       how full the music should be at each moment of a practice
  audio/Dsp.kt, Reverb.kt     oscillators, filter, envelopes, LFOs, RNG, the reverb
  audio/Voices.kt             pad, bell, gong, wind noise and the stereo bus
  audio/Tuning.kt             equal or pure tuning; MusicOptions (the Music lab's switches)
  audio/Dynamics.kt           Energy (the presets' 0–1 input) and the slow wave that moves it
  audio/Alap.kt               ragas and returning phrases for the flute, Majestic clarinet and older Mehfil replays
  audio/BansuriMusic.kt       WindMusic shares timing and glides between the Bansuri flute and Majestic clarinet
  audio/MajesticMusic.kt      horns, bowed strings, optional live clarinet and frame drum for older replays
  audio/CelestialMusic.kt     two crystal melodies over held chords
  audio/DroneMusic.kt, NightMusic.kt, TanpuraMusic.kt, BowlsMusic.kt,
        ShrutiMusic.kt, ChoirMusic.kt, KalimbaMusic.kt,
        HandpanMusic.kt, SantoorMusic.kt, LoopsMusic.kt,
        MysticalMusic.kt, CourtyardMusic.kt   the other fixed presets, including both Mystical versions and Mehfil
  audio/MelodyEcho.kt         the filtered echo shared by Mehfil, Bansuri, Kalimba and Santoor
  audio/CourtyardVoices.kt, MehfilVoices.kt   instruments for Mehfil
  audio/MehfilMusic.kt, MehfilDrift.kt   preview replay and arrangement definitions
  audio/ChoirParts.kt, ChoirVoices.kt, CustomMusic.kt, PitchSet.kt
                             choir arrangements, mix layers and saved scales
  audio/Tabla.kt, TablaPhrases.kt   optional tabla synthesis and rhythms
  audio/Ambience.kt           the nature sounds (rain, stream, forest, wind, ocean, crickets, fire) that play under any preset
  audio/Music.kt              Music interface, preset selection, level corrections, bowl and bell recipes
                             MusicPreset.playable lists the 18 fixed presets. Shuffle, Custom mix and replay-only choices are separate.
  audio/Mixer.kt              music + chimes + reverb + limiter, thread-safe controls
  src/test/                   generator, clock and audio tests; practice and audio render tools
app/                          the Android app
  SadhanaApp.kt               application: owns Store, SessionController and ListeningPlayer
  MainActivity.kt             edge-to-edge Compose host and navigation graph
  data/                       Settings, MusicPiece and SessionRecord models, Store (including saved music) and Backup
  src/test/                   BackupTest (plain JVM, no Android)
  session/SessionController.kt  runs a practice: clock, audio, voice, history
  session/SessionService.kt   foreground service: notification, wake lock
  listen/                     standalone player, timer and foreground service
  audio/AudioOutput.kt        AudioTrack thread rendering the Mixer
  voice/Speaker.kt            text-to-speech with the Indian English voice preference
  ui/                         Compose screens, theme, shared components, MainViewModel
  src/main/assets/images/     pose photos, <pose id>.jpg (plus sun_1…sun_7, savasana)
  src/main/assets/credits.json  author, licence and source page of every photo
tools/fetch_images.py         downloads the chosen photos from Wikimedia Commons
tools/image_selection.json    which Commons file illustrates which pose
tools/listening/index.html    local player for the recordings in docs/samples/
docs/                         one file per part of the app (below); docs/samples/ has music samples
METHODOLOGY.md                the sequencing rules and their sources, for the user
```

## Documentation

`docs/` describes each part *as implemented*, with ⚠️ marking behaviour that
looks unintended (each ⚠️ is also a `BACKLOG.md` item):

- `architecture.md` — modules, threads, data flow, what is stored where.
  **Read this first.**
- `pose_library.md` — the pose model, every field's meaning, conventions
  for holds, order and counterposes, how to add a pose.
- `generator.md` — how a practice is built step by step, focus, variety,
  swapping, timing.
- `practice_session.md` — the practice clock, what is spoken and chimed
  when, skip / swap / pause, the foreground service and notification,
  history.
- `audio.md` — the synthesiser, the music presets, the ambience layers, chimes, mixing,
  levels, how to add a preset.
- `voice.md` — text-to-speech: voice choice, cues, ducking, tuning.
- `ui.md` — screens, navigation, every setting with its range and default,
  storage format.
- `images.md` — where the photos come from, licences, how to add or replace
  one, Wikimedia's rate limits.

`METHODOLOGY.md` explains the rules and sources to the user;
`docs/generator.md` explains the code. Keep both in step.

`BACKLOG.md` holds bugs, open questions, engineering work and ideas;
`CHANGELOG.md` holds what shipped. Raw bug reports and ideas go to
`BACKLOG.md`, not into loose note files.

## Conventions

- **`core` stays free of Android.** Everything that can be tested on the JVM
  lives there: the library, the generator, the clock and the synthesiser.
  This is what makes the unit tests fast and lets the music render to WAV on
  a Mac. `app/` only adds Android glue and UI.
- **Audio thread rules** (`core/.../audio/`, `app/.../audio/`): no
  allocation inside per-sample loops, arrays rather than lists there,
  indexed loops, parameters such as filter cutoffs updated once per block
  (256 samples). `Mixer` methods called from other threads only post
  commands to a queue that the audio thread drains; keep it that way.
- **Randomness**: the generator takes a `kotlin.random.Random` (tests pass a
  seeded one); the synthesiser uses its own seeded `Rng`. Don't call
  `Math.random()` in `core`.
- **Pose ids are permanent.** History, stars, blocks and photo file names
  refer to them. Never rename or reuse an id; Yin ids start with `y_`.
- **Saved data.** Settings are JSON decoded with `ignoreUnknownKeys`, so
  adding a field with a default is safe. Renaming a field loses its saved
  value without a migration. An unknown enum value can prevent the
  containing settings or history from loading. The legacy Choir upgrade
  keeps the old enum values and maps the old settings choices at load time.
  Saved music and music in history use text identifiers for their preset
  and choices such as scale and arrangement. A missing preset makes its
  pieces unplayable. Note changes that affect saved pieces in the changelog
  (see [Playing a piece again](docs/audio.md#playing-a-piece-again)).
- **Writing.** British spelling (centre, practise as a verb, synthesise).
  Pose descriptions are one or two sentences on getting into the pose;
  cues are short imperatives; cautions name who should skip or modify. The
  user already knows many poses: be brief and precise, never preachy. No
  medical claims.
- **Code style.** Match the surrounding code: Kotlin official style, compact
  one-line data where it reads well, short comments only where the why isn't
  obvious.
- **Docs rule.** A behaviour change isn't done until the matching section in
  `docs/` (and `METHODOLOGY.md`, for sequencing rules) is updated in the
  same commit. When `MusicPreset.playable` changes, check the preset lists
  and counts in this guide, the README, `docs/audio.md` and `docs/ui.md`.
- **Commits:** conventional commits (`feat:`, `fix:`, `docs:`, `refactor:`,
  `chore:`, `test:`; `RELEASE:` for releases), ending with the
  `Co-Authored-By` line. Commit and push to `main` once the work is verified
  (tests pass, the emulator checked for visible changes); ask before
  releases and tags.

## Versioning and releases

Semantic versioning (`vMAJOR.MINOR.PATCH`):

- **Patch**: bug fixes, text fixes, small tuning.
- **Minor**: new features, poses, presets or screens that keep settings and
  history working.
- **Major**: reserved for a reshaping release or anything that breaks saved
  data.

The version lives in `app/build.gradle.kts` (`versionName`, and
`versionCode`, which must increase with every release), the changelog
heading and the git tag.

Release steps (ask first):

1. Rename `## [Unreleased]` in `CHANGELOG.md` to `## [vX.Y.Z] — YYYY-MM-DD`
   and add a fresh empty `## [Unreleased]` above it. Re-read the section and
   prune entries that describe mid-cycle states that never shipped.
2. Bump `versionName` and `versionCode` in `app/build.gradle.kts`.
3. Run `./gradlew :core:test`, build the release APK and run through a
   practice on the emulator with it (minification can break things the
   debug build hides).
4. Commit `RELEASE: vX.Y.Z`, tag `vX.Y.Z` (annotated), push with tags.
5. Copy `app/build/outputs/apk/release/app-release.apk` to
   `sadhana-X.Y.Z.apk`. Publish with
   `gh release create vX.Y.Z sadhana-X.Y.Z.apk --verify-tag --latest --title 'Sadhana vX.Y.Z — "Codename"' --notes-file <notes>`.
   Replace `X.Y.Z`, `Codename` and `<notes>` with the release version,
   codename and path to the notes file. The notes are the released changelog
   section plus the two-line install instructions from `README.md`.

## Licences

The bundled images include Wikimedia Commons photos and generated
illustrations. `assets/credits.json` records their provenance, including
the author, licence and source page for Commons photos. Keep the credits
complete when adding images. See [Pose photos](docs/images.md). The music,
chimes, pose texts and code are original.
