# Screens, settings and storage

The Compose UI in `app/src/main/java/sadhana/app/ui/`, every setting with
its range and default, and the on-device storage format.

## Look

A dark theme only (`Theme.kt`): near-black violet background `#14121A`,
surfaces `#1E1B26` / `#2A2634`, gold accent `#D9A55B`, lavender `#8E7CC3`
for secondary labels, soft red `#E08A7A` for cautions. Titles use the system
serif font. Edge-to-edge with light status-bar icons. Portrait only. The
launcher icon is a vector lotus on the background colour (adaptive, with a
monochrome layer).

Shared pieces (`Common.kt`, `Components.kt`): `Screen` (top bar with back
button, optional bottom bar and snackbar), `Section` (gold caption over a
rounded card), `StepSlider` (label, value, integer-stepped slider without tick
dots), `SwitchRow`, `PoseImage` (loads `assets/images/<id>.jpg` off the main
thread with a 24-image cache; a meditation icon when there is no photo), and
the formatting helpers.

## Navigation

One activity, one `NavHost` (`MainActivity.kt`):

| Route | Screen | Reached from |
|---|---|---|
| `home` | style, focus, length, "Create practice" | start |
| `preview` | the generated practice: random swap, choose replacement, remove, shuffle all, Begin | Create practice |
| `practice` | the running practice | Begin; also opened automatically when the app is reopened during a practice |
| `summary` | "Namaste": duration, poses done | the end of a practice |
| `library` | poses by style, with search, star, block, move and copy | home's book icon |
| `pose/{id}` | one pose: photo and credit, names, level, targets, how-to, counterposes | preview, library, history |
| `history` | past practices with weekdays, dates and music (tap one to see its poses and play its music again or star it), streak, last 7 days, days off between them | home's clock icon |
| `settings` | everything below | home's gear icon |
| `about` | how practices are built, sources, music, photo credits | settings |
| `listen` | the Listening Room: choose and play the music | home's headphones icon, home's now-playing line, Settings › Music, the practice screen's music line, its notification |

Beginning a practice and finishing it both reset the back stack to `home`.
Back on the practice screen asks whether to end the practice.

## Home

- The line under the title: "Welcome…" on first use, then "N days in a row
  · last practice today/yesterday/N days ago" (the streak only from 2 days).
- A card "A practice is in progress — tap to return" while one runs.
- A quiet gold line under that one, "Choir · Cello · Dorian · rain" with an equaliser
  icon, while music plays outside a practice; tapping it opens the
  Listening Room.
- **Practice** offers Hatha, Yin and Free. Free remembers 1–120 minutes (`freeMinutes`, initially 20). Begin opens the timer directly. Music and pause controls remain available. History shows Free practice and the elapsed time.
- **No Mat** is Hatha only. The pose slider stops at the number of eligible standing holds, up to 24. Seated meditation (`meditationSec`, initially off, 0–15 minutes) replaces Savasana. The usual Sun Salutations and Savasana settings are retained for other foci.
- **Focus** starts at Full body, or the focus requested in a draft Android
  restored. Choose any focus available for the current style. Switching
  style returns to Full body if the chosen focus is unavailable. Yin's
  Digestion focus favours reclining twists, gentle backbends and folds.
- **Length** uses the sliders in the table below. Each side counts separately. Saved pose settings keep their numbers, so a practice with two-sided poses will generally be shorter than before.
- "About N min": `Timing.estimate` (`generator.md`).

## Practice preview

Create practice requires a pose, seated meditation, Savasana or a Hatha Sun Salutation round.
Add pose inserts one suitable pose before Begin, up to the style’s limit.
Both sides share one row marked × 2. Adding or removing that row changes
the total by two. The preview explains when the available poses cannot fill
the requested count. Begin stays disabled if blocking
poses has emptied the draft and no Savasana remains.

Android saves the draft with the task, including additions, swaps, removals and the
resolved Surprise focus. The preview checks current blocks and pose
opt-ins again before beginning. A newly unavailable pose gets a similar
replacement where possible. If none fits, its linked group is removed.
The preview reports changes made while it is open.

Each pose has a shuffle button for a random similar pose with the same number
of holds and a list button to choose a replacement. The list opens with
poses from the same block that share one of their first two targets with
one of the original pose's first two targets. If there are no matches,
the picker accepts any shared target within that block.

**Show all eligible poses** appears whenever there are more choices,
including when the block has no similar poses. It keeps the practice's
style, difficulty, exclusions, opt-ins, length limit and required
preparations and recoveries. Search checks English and Sanskrit names and
body areas within the selected list. Switching lists keeps the search text.

The picker marks choices that add or subtract one pose and labels choices
from other blocks. Picking a pose updates the count and total time immediately.
The pose stays in its original slot. If an independent pose belongs to a
different block, the preview shows its usual block below its name.

## Pose library

“Opt in to include” marks a pose that needs an individual choice in addition
to the difficulty setting. Open its details and turn on **Include in practices**
to enable it across both styles. The settings and backup key remains
`learnedInversions` to retain earlier choices. Pose details list any required
preparation and recovery poses and indicate if the style lacks one.

Open the three-dot menu beside a pose to copy or move it to the other
style. Copy keeps the pose in both tabs. Move keeps it in the destination
tab. The Transfers tab lists all copies and moves, with the original and
destination styles. Search works there too. Choose **Revert transfer** in
the pose's three-dot menu to restore it to its original style only. Both
entries share stars, blocks and photos, so the original keeps a star given
in either style. Changes affect future practices and keep past entries
readable. See [the pose library](pose_library.md#moving-and-copying-poses)
for how transferred poses fit into a practice.

Choose **Hold time in Hatha** or **Hold time in Yin** from a transfer's
three-dot menu to set its base hold in the destination style. The value is
in seconds at ×1.0 and applies to each side of a two-sided pose. The dialogue
shows the planned hold at your current scale for that style. Custom base
holds are 10–600 s in steps of 5 s for Hatha and 30–600 s in steps of 15 s
for Yin. **Use original timing** clears the custom hold and keeps the
transfer. Reverting the transfer also clears its custom hold.

## Listening Room

Titled "Sadhana Listening Room". The one place to choose the music: the
choice plays when the app opens, here, and in practices. Starting a fresh
piece draws a new seed. It can pick the same key again.

- **Music on opening.** A fresh start of the app (not returning to it while
  it still runs in the background) plays the chosen music, unless a
  practice is running, something already plays, or "When the app opens" is
  off. On Android 13+ it requests notification permission if needed, since the
  notification's Stop button is how to stop the music with the screen off.
  Standalone music keeps playing in the background when you leave the app
  from the Listening Room. From other screens, music and nature sounds
  pause when the app is hidden and resume on return. The listening timer
  pauses with them.
- A now-playing card shows the preset, its current scale and the nature sound (a lavender
  "SHUFFLE" above it when Shuffle chose it, "PLAYING AGAIN" for a piece
  replayed from Saved or History), "Playing · m:ss" (and "· stops in m:ss"
  with a timer), a star and a large Play / Stop button. The **star** keeps
  the piece that is playing (preset, seed and Music lab switches, a
  `MusicPiece`) in the Saved list, or lets it go. For raga-based music the card names the raga. Loops names the chord, and the bowls and plain Shruti box name their tones. The home and practice music lines show the same selection. The practice summary, History and Saved list also show the pitch description. They recover it from the piece’s saved seed and replay options, including for older recordings.
- **Nature sounds**: Off, Rain, Stream, Forest, Wind, Ocean, Crickets,
  Fire and Shuffle. Shuffle picks a sound for each piece and skips the one currently playing. Changing it while
  playing crossfades only the nature sound (about 4 s); the music carries on.
- **Volume** has independent music, nature and voice sliders, each
  0–100%. Free practice hides the voice slider. Voice changes apply to
  the next cue or voice test. Zero stops speech immediately.
- **Saved** (shown once something is kept): the list opens collapsed on a new
  visit. Tap the Saved heading to hide or show the pieces. The list shows
  the newest first, each with the time it was saved and its star. Tapping
  one replays the piece from its beginning with its recorded seed and
  Music lab options. The current nature choice and volume settings apply.
  With Ebb and flow on, standalone playback uses the room's energy wave.
  Changing a lab switch after starting playback can change the sound.
  Replay leaves the default music choice in place, so
  the next start of the app plays the chosen music again. A practice begun
  while a replayed piece plays starts that same piece from its beginning;
  begun during any other music it starts a new piece of that preset. A
  release that changes the synthesiser can change how saved pieces sound.
  See [playing a piece again](audio.md#playing-a-piece-again).
- **Music** lists Shuffle, Custom mix and the 18 fixed presets in that
  order. Gold marks the saved choice and an equaliser marks the preset
  playing now. Choosing another preset saves it and starts it with a
  five-second crossfade if music is playing. Tap Shuffle again to change
  pieces. Each fixed preset has a shuffle icon on the right. Tap it to
  exclude the preset or bring it back. Excluded presets remain available
  by hand. [Custom mix](#custom-mix-controls) has its own Shuffle switch.
  If no choices remain, Shuffle falls back to all 18 fixed presets.
- **Mehfil** has one row in Shuffle. Tap it to start a piece and reveal
  the arrangement picker and Percussion switch. Tap Mehfil again for a new piece.
  New Mehfil pieces play at 90% of the original Courtyard tempo. Earlier Courtyard pieces replay at 75%.
  Shuffle arrangements avoids the last arrangement, including across app
  restarts. Percussion restarts the current Mehfil piece with the same seed
  and sets the default for new pieces. It works independently of Music lab’s
  Tabla switch. Saved music and history record the resolved arrangement in
  `arrangement` and the percussion choice in `tabla`. The `mehfilVersion`
  field stores `COURTYARD`. In saved Mehfil previews, `DRIFT` replays Drift
  and a missing version replays Original.
- Plain Shruti box and Solo Bansuri remain available for replay only. Loading settings or a backup moves those selections to Shruti box and bells and Bansuri respectively. Custom mix retains its Shruti ground.
- **Choir** has one row and one exclusion mark in the main Shuffle. Tap
  Choir to play it and reveal the arrangement menu. Tap Choir again or
  choose an arrangement to start a fresh piece. A fixed choice also applies
  when the main Shuffle picks Choir. **Shuffle arrangements** draws from
  all 13 except the last one heard. The device remembers that last choice
  across stops, other presets and restarts. Changing a Music lab switch
  keeps the current arrangement. The player, notification, Saved list,
  practice and history name the actual arrangement. New pieces in Cello,
  Cello and harp and Contemplative record `variedCello` so Saved and
  History replay the same phrasing. Older pieces keep their original cello.
- **Mystical I** keeps the original glass and drone. **Mystical II** adds low strings, harp, bronze and octave echoes. Each has its own Shuffle exclusion. Older Mystical settings select I. For saved music, `revisedInstrument` selects II when true and I otherwise.
- **Majestic** adds a live clarinet when **Melodies with memory** is on.
  Turning it off leaves the horns and strings. The Listening Room, Saved
  and History identify the mix by its instruments. On replay, the switches
  for Melodies with memory and Ebb and flow reflect the piece. Changing
  either switch preserves the other and sets the default for new pieces.
  On [early frame drum previews](audio.md#celestial-and-majestic), the
  melody switch affects future pieces only. The clarinet stays silent.
- New Bansuri, Kalimba and Santoor performances include
  Mehfil’s echo automatically. There is no echo setting. Saved pieces and
  history record `melodyEcho` for those presets and `revisedInstrument`
  for Shruti box and bells, Celestial, Majestic, Santoor, Loops and both Handpan presets.
  New [Celestial pieces](audio.md#celestial-and-majestic) also record
  `variedCelestial`. New Handpan and Handpan grooves pieces record
  `variedHandpan`. New Majestic and Mehfil pieces record `variedEnsemble`.
  Older pieces keep their original phrasing, including when changing a
  Music lab switch during replay.
  Changing Music lab settings preserves these choices.
- **Music lab** saves each switch. Changing a setting can restart the
  current piece with the same seed and a short crossfade, here or during
  practice. Switching Raga by time of day can change the raga.
  **Tabla** (off by default) adds soft Indian hand drums to Bansuri
  and Night. Shruti box and bells stays drum-free. Other presets
  continue uninterrupted. For a
  supported piece the switch shows its actual accompaniment, including
  on replay. Changing it also sets the default for new pieces. The drums
  build up, thin out and repeat, even with Ebb and flow off. Each piece
  keeps one rhythm, with occasional short endings and extra taps under
  held flute notes. New Bansuri pieces with tabla save `meteredFlute`
  so the flute joins the beat after one minute. Earlier recordings keep
  their original timing. The drums rest during preparation, savasana and
  the closing 45 seconds.
  **Ebb and flow** (on by default): the
  music thins and fills, following the practice or, in this room, a slow
  wave. **Melodies with memory** is on by default. It adds the clarinet
  in Majestic. In Bansuri and the flute layer of Custom mix it makes the
  flute follow each raga's ascent and descent and bring back earlier
  phrases as its range opens up (`audio.md`, Bansuri). **Raga by time of day** (on by
  default) chooses a raga for Bansuri, Tanpura, Shruti box
  and bells, Santoor and Custom mix. Mehfil uses a major pentatonic scale
  in the morning and evening and minor in the afternoon and at night.
  Turning the switch off removes the time constraint. See
  [Raga by time of day](audio.md#raga-by-time-of-day-alapkt-daypart).
  **Pure tuning** (off by default). A piece's label names the
  switches it was heard with, each only for a preset it changes
  ("Bansuri · evening raga · with memory · pure tuning · ebb and flow").
- **Stop after**: Off, 15, 30, 45 min, 1 h. Setting it while playing
  restarts the count; the music fades out over the last 30 s, then stops.
- **When to play**: "When the app opens" and "During practice" switches.
- **During a practice**, opened from the practice screen: the card shows
  the practice's music, "Playing in your practice" or "Muted in your
  practice", and Play / Stop mutes or unmutes it; the timer is hidden; every
  other control changes the practice's music at once and saves the choice.
  The screen stays on if Settings › Display says so. Opening the Listening
  Room from the practice screen pauses the practice clock. Back returns to
  the paused practice, where Play resumes it.
- Stopping fades out over 3 s, then releases the audio.
- Its notification: the preset's name, "Listening Room · Dorian, with rain, stops at
  21:30" as applicable, and Stop; tapping it opens the screen.

## Practice screen

The top row shows End (✕), "Pose k of n" (or "Sun Salutation", "Savasana"),
time left and the Practice voice button. The number advances for the left
side as soon as the right hold finishes. Practice voice opens spoken cues and
the instruction level without pausing the clock. Changes also apply to future
practices. A thin progress bar sits below the row. Then the photo (letterboxed, never cropped; a moon
drawing during savasana) with a gold "NEXT" tag during get-ready and rests;
the phase line in lavender ("RIGHT SIDE", "REST · NEXT", "INHALE · ROUND
2"…); the English and Sanskrit names (during Sun Salutations, the step's
Sanskrit name and cue); a countdown ring (gold while holding, lavender while
resting); Swap, a large Pause/Play, Skip; then the music toggle and "How
to", which opens a dialogue with the pose description, cues, props and
caution. The dim line naming what plays opens the Listening Room. Both
actions pause the practice clock until Play is pressed. Going to Android Home or switching apps does the same. The display
setting keeps the screen on during practice and for up to a minute on
the summary screen.

## History

The summary and history name Savasana-only practices and show completed Sun
Salutation rounds even with no other poses. Both screens count finished
holds and mark a two-sided pose “both sides” or “right side only”. Earlier
records keep one count per saved pose because they lack side information.

Guided practices starting before 03:00 local time appear on the previous date. Home, History and the default date in Add practice all use the same practice day, including when displaying old history.

**Add practice** opens a form to log a practice done outside the app.
Choose today or a past date, Hatha or Yin, and a duration in minutes.
The entry appears on the chosen day and counts towards streaks,
days-off gaps and the last seven days' totals. Backups include the entry
and its calendar date.

## Settings

Stored in `Settings` (`app/.../data/Models.kt`). Length settings are kept
separately for Hatha (`hatha`) and Yin (`yin`).

| Setting | Field | Range | Default |
|---|---|---|---|
| Style | `style` | Hatha, Yin | Hatha |
| Poses (each side counts) | `poseCount` | Hatha 0–24, Yin 0–10 | Hatha 12, Yin 5 |
| Hold time | `holdScale` | ×0.5–×2.0, steps of 0.1 | Hatha ×1.0, Yin ×0.8 |
| Rest between poses | `restSec` | 0–60 s, steps of 5 | Hatha 15 s, Yin 30 s |
| Savasana | `savasanaSec` | 0–15 min | 5 min |
| Sun Salutations (Hatha) | `sunRounds` | 0 (off)–6 rounds | off |
| Spoken cues | `voiceOn` | on/off | on |
| Spoken pose instructions | `spokenInstructions` | Off, Limited (main instructions), Full (adds the bullets that fit) | Off |
| Pose names | `spokenNames` | English, Sanskrit, Both | English |
| Speaking speed | `speechRate` | ×0.6–×1.2 | ×0.9 |
| Singing-bowl chimes | `chimesOn` | on/off | on |
| Chime volume | `chimeVolume` | 10–100% | 80% |
| Gong after savasana | `savasanaGong` | on/off | on |
| Music (Listening Room) | `music` | Shuffle, Custom mix, Deep drone, Night, Tanpura, Singing bowls, Singing bowls and pad, Shruti box and bells, Bansuri, Mehfil, Choir, Kalimba, Handpan, Handpan grooves, Santoor, Loops, Mystical I, Mystical II, Celestial, Majestic | Shuffle |
| Custom mix ground | `mixGround` | None, Deep drone, Shruti box, Tanpura | Tanpura |
| Custom mix voice | `mixVoice` | None, Bansuri flute, Kalimba, Soft bells, Singing bowls | Bansuri flute |
| Shuffle also tries new combinations | `shuffleMixes` | on/off | off |
| Mehfil arrangement | `mehfilArrangement` | Darbar, Riverside, Twilight, Earth, Dialogue, Moonlight or null to shuffle | Shuffle arrangements |
| Mehfil percussion | `mehfilPercussion` | Tabla, cajón and shaker | On |
| Choir arrangement | `choirArrangement` | One of the 13 arrangements in `audio.md`, or null to shuffle | Shuffle arrangements |
| Nature sounds (Listening Room) | `nature` | Off, Rain, Stream, Forest, Wind, Ocean, Crickets, Fire, Shuffle | Off |
| Voice volume (Listening Room) | `voiceVolume` | 0–100% | 100% |
| Music volume (Listening Room) | `musicVolume` | 0–100% | 60% |
| Nature volume (Listening Room) | `natureVolume` | 0–100% | Existing music volume, otherwise 60% |
| Music when the app opens (Listening Room) | `musicOnOpen` | on/off | on |
| Music during practice (Listening Room) | `musicOn` | on/off | on |
| Listening Room timer | `listenTimerMin` | 0 (off), 15, 30, 45, 60 min | off |
| Tabla (Listening Room › Music lab) | `tabla` | on/off | off |
| Ebb and flow (Listening Room › Music lab) | `dynamics` | on/off | on |
| Melodies with memory (Listening Room › Music lab) | `melodies` | on/off | on |
| Raga by time of day (Listening Room › Music lab) | `ragaByTime` | on/off | on |
| Pure tuning (Listening Room › Music lab) | `pureTuning` | on/off | off |
| Left out of Shuffle (Listening Room, the mark beside a preset) | `shuffleSkip` | a set of preset names | none |
| Get ready | `prepSec` | 0–30 s, steps of 5 | 10 s |
| Start the second Yin side when ready | `manualYinSides` | on/off | off |
| Individual pose opt-ins (pose detail) | `learnedInversions` | individual source pose IDs | none |
| Changing sides | `switchSec` | 0–15 s | 5 s |
| Sun Salutation pace | `sunStepSec` | 2–8 s per movement | 4 s |
| Hardest poses to include | `maxLevel` | Beginner, Intermediate, Advanced | Intermediate |
| Keep screen on during practice and on the summary for up to one minute | `keepScreenOn` | on/off | on |

Settings › Music is a single "Listening Room" row showing the current
choice ("Shuffle · 60%", "· off during practice" when that switch is off);
it opens the Listening Room, and Back returns to Settings. Up to v1.1.0 the
music was chosen in Settings and the Listening Room had its own preset,
nature sound and volume (`musicPreset`, `ambience`, `listenPreset`,
`listenAmbience`, `listenVolume`); v1.2.0 replaced them with `music` and
`nature`, so everyone starts again from Shuffle without nature sounds.

Settings also has "Test voice", "Phone voice settings" and four chime
preview buttons (Start, Switch, End, Gong), which wrap onto another row as needed. Chime previews never play during a practice, play over any
Listening Room music, and release their audio 12 s after the last bowl or
bell, or 20 s after the Gong preview.

### Backup

Restore writes the merged history to a second file and then commits its filename,
settings, stars, blocks and saved music together. A storage failure leaves the
previous data active and displays an error.

"Back up" and "Restore" at the bottom of Settings use Android's file picker
(no permissions; the person chooses Downloads, Google Drive or any other
provider). The file, `sadhana-backup-YYYY-MM-DD.json`, is built by
`app/.../data/Backup.kt`:

- `format` (`"sadhana-backup"`), `version` (now 1), `exportedAt`,
  `appVersion`;
- `settings` (including pose placements and their custom holds), `favorites` and `excluded` (pose ids);
- `savedMusic`: the Listening Room's Saved list (absent in backups made
  before v1.5.0);
- `history`: each `SessionRecord`'s fields plus `date` (local time,
  `yyyy-MM-dd HH:mm` for guided practices, `yyyy-MM-dd` for manually logged
  practices) and `poseNames` (English names). Those two are for reading the
  file. The optional `poseHolds` list preserves the number of finished holds
  per pose ID. Restoring uses `manualDate` for the calendar day of a manual entry.

Restore opens any file type, because cloud providers often don't label
`.json` files as JSON, and checks the content instead: a file without the
`format` marker, with a `version` above the app's, or that fails to decode
(for example an enum value this version doesn't know) is refused with a
message and changes nothing. Otherwise a dialog shows the backup's date and
counts, and on confirming, settings, stars and blocks are **replaced** by the
backup's, and its practices and saved music are **added**; a practice whose
record timestamp is already on the phone, or a piece already saved, is skipped,
so restoring twice is harmless. Unknown fields are ignored, so a later version can add fields
without bumping `version`; bump it only for a change older apps would
misread.

## Storage

- **Settings**: SharedPreferences file `sadhana`, key `settings`, a JSON
  string. Unknown keys are ignored and missing keys take their defaults, so
  adding a field with a default is safe, and renaming a field resets just
  that setting. Renaming an enum value (`Style`, `Focus`, `MusicPreset`, `Ambience`,
  `SpokenNames`) is worse: the whole object fails to decode and every
  setting returns to its default.
- **Stars and blocks**: the same file, string sets `favorites` and
  `excluded`. Starring a pose unblocks it and vice versa.
- **Choir upgrades**. Loading settings or restoring a backup maps either
  original choir choice to the new Choir. If both originals were excluded
  from Shuffle, Choir stays excluded. Existing recordings keep their old
  identifiers and appear as “voices only”. New recordings store the actual
  `arrangement` name alongside the seed. The local `lastChoir` preference
  only prevents repeats and is outside the backup.
- **Saved music**: the same file, key `savedMusic`, a JSON list of
  `SavedMusic` (a `MusicPiece` and the time it was saved), newest first. A
  `MusicPiece` names its preset as text, not as the enum, so a preset
  removed later only makes its pieces unplayable (they are hidden) instead
  of making the list or the history unreadable. For Shruti box and bells
  only, the star, playback indicator and backup merge ignore the retired
  tabla flag. Loading Saved keeps the newest of any entries differing only
  in this flag. The original and revised bell melodies remain distinct.
- **History**: the active history file in the app's files directory (initially `history.json`), a JSON list of
  `SessionRecord` (`practice_session.md`), newest first, rewritten on every
  new record, through a temporary file renamed over it, so a crash
  mid-write can't truncate it. If the file fails to decode (for example
  after renaming a `Style` or `Focus` value), it is renamed to
  `history-unreadable-<time>.json` and the history starts empty, so the
  next practice can't overwrite it. The app doesn't read that file again;
  recovering it needs a debuggable build signed with the release key and
  `run-as`.
- Settings and history have no schema version field (BACKLOG, Engineering
  5). The backup file has one.

### Temporary debug settings

Use the [debug build on the emulator](../AGENTS.md#android-app). The
settings file also holds saved music, stars, blocks and the active history
filename. These commands set it aside and give the test its own history.
If `files/practice-test` already exists, restore the previous test first.

```bash
P=io.github.alexeymalafeev.sadhana.debug
adb shell am force-stop "$P" &&
adb shell -T run-as "$P" sh -e <<'DEVICE'
mkdir -p files shared_prefs
mkdir files/practice-test
mv shared_prefs files/practice-test/original
mkdir shared_prefs
printf '%s\n' '<map>
  <string name="settings">{"style":"HATHA","hatha":{"poseCount":4,"holdScale":0.5,"restSec":5,"savasanaSec":20},"prepSec":0,"switchSec":2,"freeMinutes":1,"music":"MAJESTIC"}</string>
  <string name="historyFile">practice-test/history.json</string>
</map>' > shared_prefs/sadhana.xml
DEVICE
```

Launch Sadhana Debug. Choose Hatha for roughly three minutes of guided
practice or Free for a one-minute timer. To check replay, open the
Listening Room, star the Majestic piece, expand **Saved** and tap the
piece. Return to Home and start Free practice. At the end, check that
the summary and the expanded History entry both show “Majestic · Dorian ·
clarinet · ebb and flow” and a filled star.

After testing, restore the original preferences and discard the temporary
practice and saved pieces before stopping the emulator.

```bash
P=io.github.alexeymalafeev.sadhana.debug
adb shell am force-stop "$P" &&
adb shell -T run-as "$P" sh -e <<'DEVICE'
test -d files/practice-test/original
mv shared_prefs files/practice-test/test-prefs
mv files/practice-test/original shared_prefs
rm -r files/practice-test
DEVICE
```

## Custom mix controls

Custom mix appears next to Shuffle in the Music list. Choosing it reveals
Ground and Voice dropdowns above the list. A change is saved and starts a
new custom piece, crossfading in the room or the current practice. Nature
sounds remain independent. Both None means nature only. The default pair
is Tanpura and Bansuri flute.

“Shuffle also tries new combinations” is off by default. When on, Shuffle
may choose Custom mix with a random non-empty ground and voice; it does
not overwrite the editable mix slot. The playing and Saved labels name
both layers. Stars, backups and practice history retain the pair and seed.
Changing a Music lab switch preserves the playing pair, including replays.
Settings add `mixGround`, `mixVoice` and `shuffleMixes`; MusicPiece adds
nullable text fields `ground` and `voice`, used only by CUSTOM. Old settings
and music records retain their previous behaviour.

The outlined information icons beside style, settings and presets are vertically centred on their labels, including when a preset has a subtitle. They open the corresponding explanation. Close or Back returns to the same control.
