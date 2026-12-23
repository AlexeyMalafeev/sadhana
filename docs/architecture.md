# Architecture

How the app is put together: the two modules, the threads, how a practice
flows from the home screen to the history, and what is stored where.

## Two modules

| Module | What | Depends on |
|---|---|---|
| `core` | Plain Kotlin on the JVM. The pose library, the practice generator, the practice clock (`SessionRunner`) and the whole synthesiser (`Mixer` and the music presets). No Android classes. | kotlinx-serialization |
| `app` | The Android app: Compose screens, the session controller and foreground service, `AudioTrack` output, text-to-speech, storage. | `core`, AndroidX, Compose, Material 3 |

The split exists so that everything with rules or numbers in it can be
tested with ordinary JVM unit tests, and so that the music can be rendered to
WAV files on a Mac (`./gradlew :core:renderDemos`). The app module owns
Android-specific behaviour such as navigation, storage and the session and
listening lifecycles.

The core JAR also contains Majestic’s cor anglais excerpts. The mixer reads the recording once on the calling thread before starting Majestic or an unresolved Shuffle. Each player has an independent playback position and shares the immutable sample data.

## Objects that live for the whole process

`SadhanaApp` (the `Application`) creates three objects at start-up and keeps
them for the life of the process:

- `Store` (`app/data/Store.kt`): settings, pose preferences (stars and
  blocks), saved music and history, each exposed as a `StateFlow` and
  written to disk on every change.
- `SessionController` (`app/session/SessionController.kt`): runs at most
  one practice at a time. It owns the `Speaker` (text-to-speech), which is
  created at start-up because the TTS engine takes a moment to initialise.
- `ListeningPlayer` (`app/listen/ListeningPlayer.kt`): plays the chosen
  music outside a practice: when the app opens (`MainActivity` calls
  `autoStart()` on a fresh start, unless a practice runs or the setting is
  off) and in the Listening Room. It opens its own `AudioOutput` when
  playback starts and releases it after the fade-out when it stops;
  `ListeningService` (a second foreground media-playback service with its
  own notification and wake lock) keeps it running with the screen off
  when the app was left from the Listening Room. On other routes,
  `MainActivity.onStop` suspends standalone playback, preserving the
  mixer and remaining timer, and silences the practice music bed.
  Home and app switches pause the practice clock until Play is pressed.
  `onResume` restores the applicable music. Beginning a practice hands the music
  over. The practice starts a fresh piece of the preset that was playing,
  or restarts the same piece if it was a replay, while the player fades
  out over 4 s. During a practice the Listening Room changes the
  practice's music through `SessionController.setMusic`, `setNature` and
  `setMusicVolume`; `MainViewModel.chooseMusic`, `setNature` and
  `setMusicVolume` save the choice and route it to whichever is playing.
  `resolveMusic` (same file) turns Shuffle into a preset, passing over
  those left out of Shuffle. Choir and Mehfil each have one entry. After resolving the preset,
  both players use `Store.newMusicOptions` to resolve the fixed or shuffled
  arrangement for a new Choir or Mehfil piece. New Mehfil pieces use Courtyard.
  Only saved pieces and history retain a version for replay. Replay uses the recorded seed and
  options directly. Both players keep the current seed in their state.
  That lets the star save the piece and the controller record it in
  `SessionRecord`;
  `play(MusicPiece)` and `SessionController.setMusic(MusicPiece)` start a
  recorded piece again (`MainViewModel.playAgain` routes to whichever is
  playing).

`MainViewModel` (`app/ui/MainViewModel.kt`) holds the chosen focus and
draft practice. The focus starts at Full body or takes the requested
focus of a restored draft. Android saved state lets draft edits survive
process recreation. Settings chime previews use their own `AudioOutput`
and play over any Listening Room music.

## A practice from start to finish

1. **Home** (`HomeScreen`): style and length go into `Store.settings`.
   Focus is held by `MainViewModel`. "Create practice" calls
   `MainViewModel.createPlan()`.
2. **Generate**: a new `Generator` uses the current pose transfers and
   custom holds, individual pose opt-ins, stars and blocks, the pose IDs of the
   last three guided practices of that style and a fresh random seed.
   It produces a `SessionPlan` from the
   `SessionParams` (see `generator.md`).
3. **Preview** (`PreviewScreen`): random and chosen replacements call
   `Generator.replace`. Add pose calls `Generator.addPose`. Removals edit the plan’s item list. "Shuffle all"
   generates again. "Begin" asks
   for the notification permission on Android 13+ and then calls
   `SessionController.start(plan, generator)`.
4. **Run**: the controller creates an `AudioOutput` (its own `Mixer`),
   starts the music, creates a `SessionRunner` for the plan and starts the
   foreground `SessionService`. A coroutine ticks the runner every 100 ms
   with the real elapsed time and publishes `RunnerState` on a `StateFlow`.
   The runner's cues go to the mixer (chimes) and the speaker (speech). See
   `practice_session.md`.
5. **Practice screen** (`PracticeScreen`) renders the state; its buttons call
   `togglePause()`, `skip()`, `replace()`, `setMusicOn()` and `stop()` on the
   controller. The notification's buttons reach the same methods through the
   service.
6. **End**: the controller creates a summary record and adds it to history
   for Free practice after one active second, or for a guided practice
   if at least one pose or Sun Salutation round was completed or the clock ran for at least one
   minute. Both ways of ending open the summary. After a natural end,
   the bowls or gong ring out and the music fades. The audio and service
   stop about 13 s after the final bowls start, or 19 s after the gong.

**Free practice** goes straight from Home to the same controller with an empty plan and a duration. It has its own clock phase. History and backup preserve `freePractice`, so the last three guided sessions still determine pose variety. No Mat uses the guided path with a standing filter and its own closing duration.

## Threads

| Thread | Runs | Talks to others through |
|---|---|---|
| Main | Compose UI, the view model, interactive settings changes and practice controls | `StateFlow`s |
| Ticker (a coroutine on `Dispatchers.Default`) | `SessionRunner.advance` every 100 ms, state publication and history recording on natural completion | `synchronized(lock)` around the runner; UI calls take the same lock |
| `sadhana-audio` | `Mixer.render` in 1024-frame chunks into a blocking `AudioTrack.write` | `Mixer` setters are `@Volatile` fields or commands posted to a lock-free queue that the audio thread drains at the start of each chunk |
| TTS engine callbacks | utterance start and end | set `Mixer.ducked` (volatile) and request or abandon audio focus |
| Service | the notification, rebuilt when the visible text changes | collects the controller's state flow |
| Listening Room | `ListeningPlayer` on the main thread (its timer is a coroutine there); its own `sadhana-audio` thread while playing; `ListeningService` | the player's state flow; `Mixer` commands as above |

The runner itself is not thread-safe; every access goes through the
controller's lock.

## What is stored where

| Data | Where | Format |
|---|---|---|
| Settings | SharedPreferences `sadhana`, key `settings` | JSON of `Settings` (`app/data/Models.kt`), decoded with `ignoreUnknownKeys` |
| Pose placements | In the settings JSON, field `posePlacements` | map from original pose ID to `COPY` or `MOVE` |
| Custom transfer holds | In the settings JSON, field `transferHoldSec` | map from original pose ID to base seconds for the destination entry |
| Starred and blocked poses | SharedPreferences `sadhana`, keys `favorites` and `excluded` | string sets of pose ids |
| Last Mehfil arrangement | SharedPreferences `sadhana`, key `lastMehfil` | arrangement name, used to avoid an immediate repeat during Mehfil shuffle |
| Last choir arrangement | SharedPreferences `sadhana`, key `lastChoir` | arrangement name, used to avoid an immediate repeat during Choir shuffle |
| Saved music | SharedPreferences `sadhana`, key `savedMusic` | JSON list of `SavedMusic` (`app/data/Models.kt`), newest first |
| History | the file named by the `historyFile` preference (defaults to `history.json`) | JSON list of `SessionRecord`, newest first |
| Backup | a file the person picks | settings, stars, blocks, saved music and history in one JSON file (`ui.md`, Backup) |
| Photos and credits | `assets/images/<id>.jpg`, `assets/credits.json` | bundled in the APK |

Android saved state keeps the draft preview. A practice in progress lives
only in memory (⚠️ BACKLOG, Needs a decision 5). The app has no internet
permission. The system file picker can hand a backup to a provider the
person chooses.

## Build variants

The debug build has the application id suffix `.debug`, so it installs next
to the release build and has its own settings and history. It is labelled
"Sadhana Debug" (`app/src/debug/res/values/strings.xml`) so the two can't be
confused on a phone: they don't share data, and the release can't update it. The release build
is minified with R8 (`app/proguard-rules.pro` keeps the serializers) and
signed with the key described in `AGENTS.md`.

Custom mixes use the same player, mixer command queue and persistence path
as fixed presets. Layer choices travel in `MusicOptions`; practice handover
carries the currently playing options, so a shuffled custom pair survives
handover. `MusicPiece` stores the layer names alongside the seed and lab
options, independently of the editable Custom mix settings.
