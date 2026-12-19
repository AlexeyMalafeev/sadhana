# Voice

Spoken cues use the phone's own text-to-speech engine through
`app/.../voice/Speaker.kt`. What is said and when is decided by the practice
clock (`practice_session.md`).

## Choosing the voice

The `Speaker` is created when the app starts, because engines take a moment
to initialise. When the engine is ready it picks, in order:

1. the highest-quality **installed** Indian English voice (`en-IN`, not
   needing a network connection, not marked "not installed");
2. otherwise, the engine's `en-IN` language, if it reports it as available;
3. otherwise, the highest-quality installed English voice of any country,
   or British English as a last resort.

On the test emulator (Google's engine) step 1 chose `en-in-x-enc-local`.
Settings › Voice shows which voice is in use; with the fallback it also
explains how to install the Indian English voice (phone Settings › System ›
Languages › Text-to-speech output). The "Phone voice settings" button opens
that screen.

Speech pitch is fixed at 0.95 (slightly lower than the engine's default).
The speed comes from Settings › Voice (×0.6–×1.2, ×0.9 by default) and is
applied when a practice starts and when "Test voice" is pressed.

## Speaking

- Every cue replaces whatever is still being said (`QUEUE_FLUSH`), so a
  quick skip never leaves a queue of stale announcements.
- Cues requested before the engine is ready are held, and only the latest
  one is spoken once it is.
- Audio attributes: usage "navigation guidance", content type "speech". While
  speaking, the speaker requests transient audio focus that allows other
  apps to lower their volume. The practice `Mixer` lowers its own music
  and nature sounds to 45% of their current volume (`audio.md`).
- The Listening Room’s Voice slider scales the phone’s speech output from
  0 to 100% (default 100%). Speaker reads the saved level for every cue
  and Settings preview and passes it to Android as `KEY_PARAM_VOLUME`.
  Zero stops speech and skips new utterances without lowering the music.
  The separate voice switch still controls whether practice cues are enabled.

## Spoken pose instructions

The level defaults to **Off**. **Limited** reads the pose description from
“How to”. **Full** follows it with the bullet points in order. The voice
button at the top right of the practice screen and Settings › Voice change
the same saved choice. The Spoken cues switch controls all practice speech.

The runner waits for the engine to finish the pose announcement before it
offers the description. The countdown continues while the engine speaks.
Instructions can start near the end of get-ready or the rest,
starting earlier if Full needs more time than the first hold provides.
With no transition it starts after the pose name. Each bullet must fit in
the time left before the next pose or side change. The estimate allows
420 ms per word at normal speed, scaled by the chosen speaking speed,
plus 600 ms per line. The engine reports completion before another line
can start. A timed cue can interrupt speech if the engine runs long.

Changing levels during a pose applies to the remaining instructions.
Off cuts an instruction short. Limited lets the main description finish
and stops any bullet in progress. New lines wait while the clock is paused.
The left side uses the usual side-change cue. Sun Salutations have a single
movement instruction, spoken at either enabled level if it fits after the
breath and movement name. Savasana has its own guided entry and closing cues. No Mat announces seated meditation and allows a chair. Free practice suppresses all speech, including the closing words.

## Names

`SessionRunner.nameWithSide` builds the spoken name from Settings › Voice ›
Pose names:

- **English**: the pose's `spoken` text if it has one ("Warrior two",
  "Downward facing dog", "Easy pose. Sit tall and watch the breath"),
  otherwise its English name;
- **Sanskrit**: the Sanskrit name with parenthesised notes removed and the
  dash in "Marjaryasana–Bitilasana" read as a space; the English name for
  poses without one;
- **Both**: "Sanskrit, English".

An Indian English voice reads Sanskrit names much more naturally than a
British or American one.

## Tuning notes

The user finds the current voice somewhat harsh (BACKLOG, Features 5). The
levers available without changing engines: which installed voice is used
(Google's engine has several Indian English voices, female and male), pitch,
speed, and a per-utterance volume (`KEY_PARAM_VOLUME` in the `speak`
parameters). Changing the timbre itself would need synthesising cues to
files and playing them through the `Mixer` with filtering; see the backlog
item for the trade-offs.
