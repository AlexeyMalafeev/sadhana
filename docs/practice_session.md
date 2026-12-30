# The practice session

What happens between "Begin" and the summary: the practice clock, what is
chimed and spoken when, skip, swap and pause, the foreground service, and
what goes into history.

## Free practice and No Mat

Free practice begins immediately in `FREE`. The clock only counts unpaused time. No pose, speech, Skip or Swap is available. The notification offers Pause or Resume and End. The closing bowls sound at zero. With Ebb and flow on, energy starts at 0.18, rises along a half sine wave to 1 and falls again. The last tenth of the timer, up to 45 seconds, asks the music to settle. Ending early records the elapsed whole seconds once at least one second has passed.

No Mat uses the normal closing phase for seated meditation. Preparation, final rest, notification and speech all name the seated close. The gong preference applies as usual. With meditation off, the last standing pose ends the session.

## The pieces

- `SessionRunner` (`core/.../run/SessionRunner.kt`): the clock, a pure state
  machine. It knows nothing about time passing; `advance(ms)` moves it on.
  It reports what should be heard as `Cue`s: `Sound(chime)` or `Say(text)`.
  Fully unit-tested (`RunnerTest`).
- `SessionController` (`app/.../session/SessionController.kt`): owns one
  runner, an `AudioOutput` with its `Mixer`, and the `Speaker`. Ticks the
  runner, routes cues, publishes state, records history.
- `SessionService` (`app/.../session/SessionService.kt`): the foreground
  service that keeps the process alive with the screen off, shows the
  notification and holds a wake lock.
- `PracticeScreen` (`app/.../ui/PracticeScreen.kt`): renders the state.

## Phases

| Phase | Lasts | What it is |
|---|---|---|
| `PREPARE` | get-ready time (Settings › Timing, 10 s by default) | before the first item; skipped entirely if set to 0 |
| `HOLD` | the pose's hold | a pose, on its right side, its left side, or once |
| `SWITCH` | side-change time (5 s by default), or until Resume with manual Yin side changes | between sides. Manual mode starts the wait immediately and leaves it out of the planned time |
| `SUN` | the pace (4 s by default) | one Sun Salutation movement; 24 per round |
| `REST` | rest time | after each item; called "Rebound" in Yin |
| `SAVASANA` | savasana time | after the last rest; skipped if 0 |
| `DONE` | — | the practice is over |

Each hold gets a number on the practice screen. For example, Triangle can
be pose 2 on the right and pose 3 on the left. Get-ready, rest and side
changes show the upcoming hold's number. Skipping ahead keeps the planned
numbering. Sun Salutations and the closing time have no pose number.

Rests follow every item, including the last one when there is a savasana.
Skipping the preparation for Bow or Wheel also skips its linked peak and recovery.
With rest set to 0 the next item starts straight away.

## What you hear, and when

Chimes are described in `audio.md`, the voice in `voice.md`. Spoken text
uses the pose's English name, its Sanskrit name or both (Settings › Voice;
parenthesised notes and dashes are stripped from Sanskrit names), with ",
right side" for bilateral poses (", right side first" when announcing).

| Moment | Chime | Voice |
|---|---|---|
| Practice starts immediately with a pose | start | pose name and starting side if applicable |
| Practice starts (with get-ready) | — | "Get ready. *first item*" |
| A pose starts | start (one bowl) | the pose name, only if it wasn't just announced (no get-ready, or a rest shorter than 4 s) |
| Right side ends | switch (small bright bell) | "Switch sides", or “Resume when ready for the left side” for a manual Yin side change |
| Left side starts (after a switch phase) | start | — |
| A pose ends | end (a softer, lower bowl) | — |
| A rest starts | — | "Rest. Next: *name*" or, in Yin, "Rebound. Next: …"; before savasana, the same rest or rebound cue ends with "Then, savasana" |
| Sun Salutation starts | start | first movement, e.g. "Round 1. Exhale. Prayer pose" (the round number only with 2+ rounds) |
| Each Sun Salutation movement | tick, only when the voice is off | "Inhale. Raised arms", "Eight-point salute. Pause if comfortable" |
| Sun Salutation ends | end | — |
| Savasana starts | start | "Savasana. Lie down, close your eyes, and let the whole body relax" |
| Practice ends | after savasana, with Settings › Chimes › Gong after savasana on (the default): one deep gong. Otherwise (the setting off, or no savasana) finish: three bowls, 2.8 s apart | After savasana, "Slowly deepen the breath, move your fingers and toes, and gently come back. Namaste". With savasana off, “This practice is over. Namaste.” |

The finish chime and the gong play even with chimes turned off, so the end of savasana is
always audible. `SessionRunner` takes the choice as `gong` and sends
`Chime.GONG` in place of `Chime.FINISH` only when the practice ends from
savasana. The pose name language and speaking speed are set at the start.
With spoken pose instructions enabled, the voice adds the main “How to”
description once per pose and, at Full, the bullet points that fit before
the next side or pose. Instructions can start in get-ready or rest and
continue into the first hold. See `voice.md` for timing and Sun Salutations.

## The music follows the practice

With **Ebb and flow** on (Listening Room › Music lab; on by default), the
practice tells the music how full to be. Ten times a second
`SessionController` passes `practiceEnergy(state)` (`core/run/PracticeEnergy.kt`),
a number from 0 to 1, to the mixer; what each preset does with it is in
`audio.md`, Ebb and flow. With the switch off, the mixer leaves energy at 0.5.
Mehfil then follows its own 32-bar cycle. Optional tabla also has its own
rise and fall. With either setting, optional tabla and Mehfil's percussion
pause during preparation, savasana and the final
45 seconds. Strokes already sounding fade naturally. A rest between poses
can still have percussion.

| Moment | Energy |
|---|---|
| Get ready | 0.2 |
| A Hatha pose, by its block | Warm-up 0.4; Standing, Balance, Core 0.8; Backbend 0.7; Seated 0.5; Twist 0.45; Inversion 0.4; Cool-down 0.25 |
| adjusted for Hatha poses only | standing position +0.05, supine −0.08, moved with the breath +0.05, +0.03 per level above 1; kept within 0.15–0.92 |
| The peak | the last of the practice's most energetic items, if it is at least 0.75, gets 1.0: the one stretch where the music plays its fullest. Hatha only, and not with the Gentle focus |
| Sun Salutations | 0.75 |
| A Yin pose, by its block | Opening 0.25; Hips & legs, Upper body 0.4; Backbend 0.45; Forward fold 0.35; Twist 0.3; Closing 0.2 |
| Gentle focus | everything ×0.75 |
| A rest | 0.85 of the coming item's energy; 0.15 before savasana |
| Savasana | 0.12 |
| The last 45 s of the practice | 0: the music comes home to its tonic before the closing gong or bowls |

Yin poses stay below 0.5. Gentle reduces the usual pose energy by a
quarter and skips the full-energy peak. A standing pose can still exceed
0.5. The mixer smooths changes and adds a small ripple. Pausing holds the
practice clock in place. Skip moves the energy target with the clock.

## Controls

- **Pause** stops the clock. Music and any speech in progress carry on.
  Paused time isn't counted in the practice's duration.
- **Skip** during get-ready or a rest starts the next item immediately.
  During a hold, side change or Sun Salutation it sounds the end chime
  and starts the next rest. Skipping during the right side counts neither
  side. Skipping during the switch or the left side counts the right side
  alone. Only complete Sun Salutation rounds count. Skipping Savasana ends
  the practice.
- **Swap** asks the generator for a replacement with the same number of
  holds (`generator.md`). During get-ready or a rest it replaces the
  *upcoming* pose and announces the new name while the timer carries on.
  During a hold or switch it restarts the *current* pose with the new
  name and a start chime. A two-sided replacement starts on the right,
  discarding any right side already finished for the replaced pose.
  Swap is unavailable during Sun Salutations and Savasana. If nothing
  fits, the practice continues unchanged.
- **Music** (the note icon) turns this practice's music off or on without
  changing the setting. It fades over about a second.
- **What plays** (the dim line beside the note icon, "Choir · Cello · Dorian · rain", or
  "Music off") opens the Listening Room. Choices made there apply to the
  running practice at once (a new preset crossfades over 5 s and turns the
  music on; a nature sound crossfades over about 4 s; the volume changes
  straight away) and are saved for next time. Opening the room pauses
  the practice clock. Back returns to the paused practice.
- **Practice voice** (top right) changes spoken cues and the instruction level during a running or paused practice and saves both for next time.
- **How to** pauses the practice clock and opens a dialogue with the pose
  instructions. Close the dialogue and press Play to continue.
- **End** (the ✕, or Back) asks for confirmation, then stops and records the
  practice as ended early. As with Skip, each finished hold counts.

The notification offers Pause/Resume, Skip and End; they call the same
methods.

## Timing accuracy

The controller ticks every 100 ms with the measured elapsed time
(`SystemClock.elapsedRealtime`), so a slow tick doesn't stretch the
practice: the runner consumes the real interval, crossing as many phase
boundaries as it covers. `RunnerState.totalRemainingMs` is computed from the
plan; the tests check that it falls by exactly the elapsed time at every tick
and that an uninterrupted practice lasts exactly `Timing.total`. Time spent paused, including waiting for the second Yin side, is outside this total.

## Running with the screen off

`SessionService` starts in the foreground as a media-playback service as
soon as the practice begins, and holds a partial wake lock (released when
the service stops, or after 3 hours at the latest). Its notification channel
"Practice" is low importance and silent. The notification shows what
`describe()` gives (title: the pose, "Rest", "Switch sides"; text: the side
or what's next) and counts down with the system chronometer, so it only
needs rebuilding when the text, the pause state or the 5-second bucket of
the remaining time changes. Android 13+ needs the notification permission,
asked on "Begin"; refusing it hides the notification but doesn't stop the
practice.

The display setting keeps the screen on during practice and for up to one
minute on the summary screen. When the app is hidden outside the Listening
Room, music and nature sounds pause and resume on return. Going to Android
Home or switching apps also pauses the clock until Play is pressed.
Turning the display off alone leaves the clock, speech and chimes running.
Configuration changes leave playback and the clock alone.

⚠️ BACKLOG, Needs a decision 5: the practice lives only in memory. If Android
kills the process anyway, it is lost and nothing is recorded.

## The end

After a natural end (`DONE`) the controller records the practice, the UI
moves to the summary, and the audio keeps running: 4 s for the bowls to ring,
then an 8-second music fade, then the audio, the service and the wake lock
stop (about 13 s in all; about 19 s after the gong, which rings longer). The Listening Room controls its own player as soon as the practice ends. The closing fade affects only the finished practice. Ending early stops its audio at once.

## History

`SessionController.record` writes one `SessionRecord` per practice, once:

| Field | Value |
|---|---|
| `startedAt` | wall-clock time of "Begin" or the chosen date with the time of day the manual entry was saved |
| `manualDate` | calendar day chosen for a manual entry (ISO date), or null for a guided practice |
| `style`, `focus` | the focus actually used (Surprise me resolved) |
| `durationSec` | time the clock ran, pauses excluded |
| `poseIds` | one ID for each item with a finished hold, in practice order, excluding Sun Salutations |
| `poseHolds` | number of finished holds for each ID, one or two. The summary and History add these up and label two-sided poses “both sides” or “right side only”. Older records and backups lack this field, so they keep the original count of one per ID and omit side labels. |
| `finished` | false if ended early |
| `savasanaOnly` | true for a closing-only plan, including seated meditation under No Mat |
| `freePractice` | independent timer, with no pose IDs. The stored style is the last guided selection and is hidden in History. Defaults to false. |
| `sunRounds` | Sun Salutation rounds actually finished; a round cut short by Skip or Stop doesn't count |
| `music` | the `MusicPiece` selected when the practice ended, if its music toggle was on. It stores the preset name, seed and applicable replay options such as lab switches, a named scale, a Choir or Mehfil arrangement, Mehfil percussion or Custom mix layers. Records predating v1.5.0 have no piece. A standalone replay with Ebb and flow follows the Listening Room's energy wave (`audio.md`, Ebb and flow) |

A guided practice is saved after a completed pose, a full Sun Salutation round or one minute on the
clock. **Add practice** logs a practice by calendar date, style and
duration. Manual entries also count towards the streak and weekly totals. The History screen draws a thin divider labelled "N days off"
between two practices with at least one day without practice between them;
practices on consecutive days (or the same day) have none. Each row names
the practice's music; opened, it shows a line that plays that piece again
(in the Listening Room's player, or in the running practice) and a star
that keeps it in the Listening Room's Saved list (`ui.md`). The summary
after a practice shows the same line with only the star. The generator's
variety penalty uses the last three guided practices of the selected style.
A guided practice belongs to the local practice day on which it started. Each day runs from 03:00 until just before 03:00 the next morning. History derives this date from the saved start time, including for older entries and restored backups. Manually chosen dates take precedence. The streak counts consecutive practice days ending on the current or previous practice day.

A new Choir practice keeps a fixed arrangement. With Shuffle arrangements
it draws a different one, including when a choir was already playing in
the Listening Room. Replaying a saved piece keeps its arrangement and seed.
History records the arrangement actually playing when the practice ends.

For [Majestic](audio.md#celestial-and-majestic), the summary and History
identify the mix heard at the end of practice. Replaying a piece keeps
its original instruments. With Ebb and flow on, the clarinet responds
to the new practice and rests after finishing its phrase at low energy.

Custom mix follows the same handover and history rules as presets. A new
practice carries the Listening Room's current layer options (including a
pair chosen by Shuffle), with a fresh seed unless replaying saved music.
Its history `MusicPiece` stores `ground` and `voice` as text alongside the
seed, so changing the editable mix later does not change the recorded pair.
