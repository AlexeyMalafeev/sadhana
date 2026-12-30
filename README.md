# Sadhana

A personal, ad-free Android yoga app for guided Hatha and Yin sessions or timed Free practice.

- **Hatha or Yin**, chosen per session, with a **focus** such as hips, spine, hamstrings or shoulders. Hatha also offers **Legs & strength** and **Balance & core**. Yin offers **Digestion**. Hatha’s **No Mat** focus uses standing poses and an optional seated meditation.
- **Free practice** gives you 1–120 minutes with music and closing bowls. Choose your own poses without spoken cues. Your time counts towards your streak.
- **Length controls** include the pose count, hold time scale, rest between poses, Savasana and optional Sun Salutations. Each side counts as one pose, so Mountain followed by both sides of Triangle counts as three.
- **Randomly generated but structured** practices based on the app's [sequencing rules](METHODOLOGY.md). Poses from your last three guided practices of the same style are less likely to appear again.
- **Add pose** extends a preview without reshuffling. Set the pose count to zero for Savasana alone or, in Hatha, Sun Salutations with optional Savasana.
- **Swap** a pose for a similar one or pick a replacement in the preview. Choose from similar poses in the same part of the practice or select **Show all eligible poses**. During practice you can skip, pause or end early. In the library you can star or block poses, and copy or move them between styles.
- The **pose library** includes 91 Hatha poses and 37 Yin poses. Open any pose marked “Opt in to include” and turn on **Include in practices** when you know it. Your difficulty limit and blocks still apply.
- **Voice cues** through the phone's text-to-speech, preferring an Indian English voice. Optional spoken pose instructions read the main setup or add detailed cues when time allows. Change the level in Settings or during a practice.
- The phone synthesises **singing-bowl chimes** and [live music](#music) offline. Turn off the music to play your own.
- The practice clock, voice and chimes keep running with the screen off. Going to Android Home or switching apps pauses the clock and practice music. Tap Play to resume the clock. The practice notification offers Pause, Skip and End.
- History tracks streaks and includes manually logged practices. Back up settings, pose preferences, saved music and history from Settings.

## Music

Tap the music name during practice to open the **Listening Room**. Adjust
music, nature sounds and voice separately. Free practice has no voice
cues. Outside practice, you can set a timer that fades the music out.

Choose from 18 presets, let **Shuffle** pick one or pair instruments in
**Custom mix**. Add rain, stream, forest, wind, ocean, crickets or fire
underneath.

- **Bansuri** and **Night** can add tabla. Bansuri, Kalimba and Santoor
  share Mehfil’s soft echo.
- **Mehfil** has six arrangements with optional tabla, cajón and shaker.
  **Choir** pairs wordless voices with 13 instrumental arrangements.
- **Mystical I** features quiet bowed glass. **Mystical II** adds low
  strings, harp and bronze. **Celestial** lets crystal notes drift over
  held chords.

**Majestic** plays horns over bowed strings. The live clarinet,
[added after v2.10.0](CHANGELOG.md), is on by default. Turn off
**Listening Room › Music lab › Melodies with memory** for horns and
strings alone.

Star a piece to keep it in **Saved**. Replaying Majestic from Saved or
History keeps the instruments you heard, including the frame drum in
early previews.

To compare the three Majestic mixes, open the [local listening
page](tools/listening/index.html#majestic) in a browser from a checkout of
this repository. It plays recordings from `docs/samples/`. The clarinet
enters about 16 seconds into the first recording.

## Install on the phone

1. On the phone, open [Releases](https://github.com/AlexeyMalafeev/sadhana/releases/latest) and download the latest `sadhana-x.y.z.apk`.
2. Open it. The first time, Android asks to allow installs from your browser: allow it.
3. Updates install over the old version and keep your history, as long as they are signed with the same key (see below).

For an Indian English voice, use **Phone voice settings** under Settings › Voice to open your phone's text-to-speech settings and install English (India) voice data. The app falls back to English if the engine has no Indian English voice.

## Build

Requirements: JDK 17 and the Android SDK (platform 34). Paths are set in `gradle.properties` (`org.gradle.java.home`) and `local.properties` (`sdk.dir`).

```bash
./gradlew :core:test            # generator, timer, library and audio checks
./gradlew :app:testDebugUnitTest # backup and history checks
./gradlew :core:samples         # print example practices
./gradlew :core:renderDemos     # render the music presets to WAV in core/build/demos
./gradlew :app:assembleDebug    # debug APK
./gradlew :app:assembleRelease  # signed release APK
```

The release signing key is **not** in the repository. `app/build.gradle.kts` reads `~/.android/sadhana-signing.properties`, which points at `~/.android/sadhana-release.jks`. Back both files up: an APK signed with a different key cannot update the installed app, so you'd have to uninstall it and lose your history.

## Developer docs

Start with [Architecture](docs/architecture.md). See [AGENTS.md](AGENTS.md) for build, test and release instructions, [BACKLOG.md](BACKLOG.md) for open work and [CHANGELOG.md](CHANGELOG.md) for shipped changes.

## Layout

- `core/` — plain Kotlin, unit-tested: the pose library (`library/`), the practice generator (`plan/`), the practice clock (`run/`) and the audio synthesiser (`audio/`).
- `app/` — the Android app: Jetpack Compose screens (`ui/`), the session service and controller (`session/`), audio output (`audio/`), text-to-speech (`voice/`), storage (`data/`).
- `app/src/main/assets/images/` holds Wikimedia Commons photos and generated pose images. `credits.json` supplies the credits shown in the app.
- `tools/fetch_images.py` — how the photos were chosen and downloaded.

## Licence

Sadhana’s original source code is licensed under the [Apache License, Version 2.0](LICENSE).

The [pose images](app/src/main/assets/images/) are excluded from this licence. Each Wikimedia Commons photograph retains its existing licence or public-domain status. See [the image credits](app/src/main/assets/credits.json) for each photograph’s author, licence and source, and [Pose photos](docs/images.md) for details about the generated illustrations.
