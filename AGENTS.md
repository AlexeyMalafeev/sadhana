# Sadhana — a personal yoga practice app

An ad-free Android app for short daily Hatha and Yin practices, built for one
person. It generates a new, structured practice every time (see
`METHODOLOGY.md`), guides it with a countdown, spoken cues and singing-bowl
chimes, and plays generative ambient music synthesised live on the phone.
Kotlin, Jetpack Compose, no network access, no analytics. The repository is
private; the APK is delivered through GitHub Releases.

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

Run after every change to `core/`:

- `./gradlew :core:test` — the generator and the practice clock. The tests
  generate thousands of practices (every style, focus and length, 40 seeds
  each, cycling through the difficulty levels) and check the rules: exact
  pose count, blocks in order, every counterpose in place, no blocked or
  over-level poses, no duplicates. They also check swaps, exclusions, the variety penalty, that a
  focus really shifts the mix, that Sun Salutations follow the warm-up, and
  that a whole practice runs exactly as long as planned with the countdown
  correct at every step. Library consistency (unique ids, valid
  counterposes) is checked too. `ReplayTest` checks that a preset and a
  seed always render the same samples, which saved music relies on.
- `./gradlew :core:fingerprint` prints a checksum of what each preset plays
  for a fixed seed. Run it before and after any change in `core/.../audio/`:
  with every Music lab switch off a preset must play exactly as before (saved pieces
  rely on it), so a changed line is either a bug or a changelog entry.
- `./gradlew :core:alapSamples` prints the flute's melodies with memory in
  a few ragas, in sargam. Read them after any change to `Alap.kt`: the
  tests check the raga's rules and that phrases return, not whether the
  line makes sense.
- `./gradlew :core:samples` prints a handful of generated practices. Read
  them after any change to the library or the templates: the tests catch
  broken rules, not awkward practices.
- `./gradlew :core:renderDemos` renders three minutes of each music preset
  , 90 s of each ambience and a chime sequence to WAV in `core/build/demos/`
  (`DEMO_MINUTES=2` for shorter, `DEMO_ONLY=santoor` for only the files whose name contains it), printing peak and RMS levels, the largest
  sample-to-sample jump (clicks), the energy per frequency band, the share
  of near-silent stretches, render speed and NaN count. Run it
  after any change in `core/.../audio/` and compare the levels with
  `docs/audio.md`. If a change alters a preset's loudness, run
  `./gradlew :core:measureLoudness` (six seeds per preset; about 90 s) and
  update its `trimDb` (`docs/audio.md`, Even loudness). Nobody on the dev side can listen: the user judges the
  sound. To send them samples, convert with
  `afconvert -f m4af -d aac -b 128000 in.wav out.m4a` and update
  `docs/samples/`. The user listens on a private Artifact page,
  `tools/listening/index.html`, published with each `docs/samples/*.m4a`
  mapped to `samples/<name>.mp4` (Artifacts don't serve `.m4a`); republish
  it to the same URL, https://claude.ai/artifact/5i15zNa4VNcZ39vNw9y4Kn,
  when samples change.

`./gradlew :app:testDebugUnitTest` checks the backup format and merge;
run it after changing `app/.../data/`.

For anything in `app/` (screens, the session service, audio output, the
voice), check it on the emulator:

- Start it headless:
  `~/Library/Android/sdk/emulator/emulator -avd headfu36 -no-window -no-audio -no-snapshot-save -no-boot-anim -gpu swiftshader_indirect`
  (run in the background; the AVDs are shared with other projects). Wait for
  `adb shell getprop sys.boot_completed` to print `1`.
- `adb install -r <apk>`, `adb shell am start -n io.github.alexeymalafeev.sadhana.debug/sadhana.app.MainActivity`,
  screenshots with `adb exec-out screencap -p > shot.png`, taps with
  `adb shell input tap X Y` (screen is 1080×2400). To find a button's
  coordinates, `adb shell uiautomator dump` and read the `bounds`.
- For a short end-to-end practice, seed the debug build's settings: write
  `shared_prefs/sadhana.xml` with `adb shell run-as <debug id>` (see
  `docs/ui.md` for the JSON). Four poses at hold ×0.5, rest 5 s, savasana
  20 s and no get-ready time takes about three minutes.
- Check `adb logcat` for `FATAL`/`AndroidRuntime` after each run. Stop the
  emulator with `adb emu kill` when done.
- The emulator can't tell you how the music or the voice sounds, or how the
  app behaves with the screen off on a real phone. Say so when reporting.

## Layout

```
core/                         plain Kotlin (JVM), no Android: all logic and synthesis, unit-tested
  model/Model.kt              Style, Position, Target, Role, Focus, Asana
  library/HathaLibrary.kt     the 80 Hatha poses
  library/YinLibrary.kt       the 37 Yin poses
  library/Library.kt          lookup by id and style
  library/SunSalutation.kt    the 12-position Surya Namaskara with breath cues
  plan/Plan.kt                SessionParams, Preferences, PlanItem, SessionPlan, Timing (holds, durations)
  plan/Templates.kt           block order, skeletons, weights, caps per style and focus
  plan/Generator.kt           builds practices; swaps poses
  run/SessionRunner.kt        the practice clock: phases, skip, swap, pause, chime and speech cues
  run/PracticeEnergy.kt       how full the music should be at each moment of a practice
  audio/Dsp.kt, Reverb.kt     oscillators, filter, envelopes, LFOs, RNG, the reverb
  audio/Voices.kt             pad, bell, gong and wind voices; the stereo bus
  audio/Tuning.kt             equal or pure tuning; MusicOptions (the Music lab's switches)
  audio/Dynamics.kt           Energy (the presets' 0–1 input) and the slow wave that moves it
  audio/Alap.kt               the ragas (ascent, descent, catch phrase, time of day) and the flute's melodies with memory
  audio/DroneMusic.kt, NightMusic.kt, TanpuraMusic.kt, BowlsMusic.kt,
        ShrutiMusic.kt, BansuriMusic.kt, ChoirMusic.kt, KalimbaMusic.kt,
        HandpanMusic.kt, SantoorMusic.kt, LoopsMusic.kt   the music presets (sixteen, four of them variants)
  audio/Ambience.kt           the nature sounds (rain, stream, forest, wind, ocean, crickets, fire) that play under any preset
  audio/Music.kt              the Music interface, presets, modes, bowl and bell recipes
  audio/Mixer.kt              music + chimes + reverb + limiter, thread-safe controls
  src/test/                   GeneratorTest, RunnerTest, EnergyTest, TuningTest, AlapTest, Samples, AlapSamples, RenderDemos, Fingerprint, ExportPoses
app/                          the Android app
  SadhanaApp.kt               application: owns Store and SessionController
  MainActivity.kt             edge-to-edge Compose host and navigation graph
  data/                       Settings and SessionRecord models; Store (settings, preferences, history); Backup (the backup file)
  src/test/                   BackupTest (plain JVM, no Android)
  session/SessionController.kt  runs a practice: clock, audio, voice, history
  session/SessionService.kt   foreground service: notification, wake lock
  audio/AudioOutput.kt        AudioTrack thread rendering the Mixer
  voice/Speaker.kt            text-to-speech with the Indian English voice preference
  ui/                         Compose screens, theme, shared components, MainViewModel
  src/main/assets/images/     pose photos, <pose id>.jpg (plus sun_1…sun_7, savasana)
  src/main/assets/credits.json  author, licence and source page of every photo
tools/fetch_images.py         downloads the chosen photos from Wikimedia Commons
tools/image_selection.json    which Commons file illustrates which pose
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
  adding a field with a default is safe. Renaming a field, or renaming an
  enum value (`Style`, `Focus`, `MusicPreset`, `Ambience`, `SpokenNames`), breaks saved
  settings and history: there is no migration step. Saved music and the
  music in history name their preset as text (`MusicPiece`), so they
  survive a removed preset; but changing how a preset composes changes
  what its saved seeds play (`docs/audio.md`, The presets): note it in
  the changelog. `DayPart` values are saved as text in `MusicPiece` too.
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
  same commit.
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
   `sadhana-X.Y.Z.apk`. Use `Sadhana vX.Y.Z — "Codename"` for every GitHub
   release title, for example `Sadhana v1.0.0 — "Singing Bowls"`. Choose a
   new codename whenever the major version increases. Publish with
   `gh release create vX.Y.Z sadhana-X.Y.Z.apk --verify-tag --latest --title 'Sadhana vX.Y.Z — "Codename"' --notes-file <notes>`.
   Replace `X.Y.Z`, `Codename` and `<notes>` with the release version,
   codename and path to the notes file. The notes are the released changelog
   section plus the two-line install instructions from `README.md`.

## Licences

The photos are from Wikimedia Commons under CC BY, CC BY-SA, CC0 or public
domain; `assets/credits.json` records author, licence and source page for
each, and the About screen shows them, which is what CC BY and BY-SA
require. Keep it that way when adding photos. The music, chimes, pose texts
and code are original. Keep the repository private unless the user decides
otherwise.
