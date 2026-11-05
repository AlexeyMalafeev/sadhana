# Voice

Spoken cues use the phone's own text-to-speech engine through
`app/.../voice/Speaker.kt`. What is said and when is decided by the practice
clock (`practice_session.md`); this file covers how it is spoken. Described
as implemented in v0.1.0.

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
  speaking, the speaker requests transient audio focus with ducking, so music
  from another app (when the user plays their own) dips under the voice
  instead of stopping, and it tells the `Mixer` to duck the app's own music
  to 45% (`audio.md`).
- The voice's loudness is the phone's media volume; the app has no separate
  speech volume yet.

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
