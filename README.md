# Sadhana

A personal, ad-free Android yoga app for short daily Hatha and Yin practices.

- **Hatha or Yin**, chosen per session, with a **focus** you pick each time (hips, spine, hamstrings, shoulders, legs, balance and core, gentle, full body, or surprise me).
- **Length controls**: number of poses, one hold-time scale for all poses, rest between poses, savasana length, optional Sun Salutations.
- **Randomly generated but structured** practices that follow established sequencing (see [METHODOLOGY.md](METHODOLOGY.md)), and avoid the poses of your last three practices.
- **Swap** any pose for a random similar one, **skip** poses, pause, end early; star or block poses in the library.
- **Voice cues** through the phone's text-to-speech, preferring an Indian English voice. Optional spoken pose instructions read the main setup or add detailed cues when time allows. Change the level in Settings or during a practice.
- **Singing-bowl chimes** and **live generative music** (sixteen presets, from a deep drone and a tanpura to singing bowls, a bansuri flute, a choir with 13 instrumental arrangements, a handpan, a santoor and slow overlapping loops, with optional rain, stream, forest, wind, ocean, crickets or fire underneath), synthesised on the phone; music can be turned off to play your own.
- **Sadhana Listening Room**: the one place to choose the music, which plays when the app opens and during practices (and can be changed mid-practice); any preset, with nature sounds and a timer that fades out and stops.
- Keeps running with the screen off (foreground service with pause / skip in the notification).
- History with streaks.

## Install on the phone

1. On the phone, open the repository's **Releases** page on GitHub (logged in), download the latest `sadhana-x.y.z.apk`.
2. Open it. The first time, Android asks to allow installs from your browser: allow it.
3. Updates install over the old version and keep your history, as long as they are signed with the same key (see below).

For an Indian English voice: phone **Settings → System → Languages → Text-to-speech output → Speech Services by Google → Install voice data → English (India)**. The app falls back to any English voice.

## Build

Requirements: JDK 17 and the Android SDK (platform 34). Paths are set in `gradle.properties` (`org.gradle.java.home`) and `local.properties` (`sdk.dir`).

```bash
./gradlew :core:test            # generator, timer and library checks
./gradlew :core:samples         # print example practices
./gradlew :core:renderDemos     # render the music presets to WAV in core/build/demos
./gradlew :app:assembleDebug    # debug APK
./gradlew :app:assembleRelease  # signed release APK
```

The release signing key is **not** in the repository. `app/build.gradle.kts` reads `~/.android/sadhana-signing.properties`, which points at `~/.android/sadhana-release.jks`. Back both files up: an APK signed with a different key cannot update the installed app, so you'd have to uninstall it and lose your history.

## Developer docs

`AGENTS.md` (how to build, test and release; conventions), `docs/` (one file per part of the app), `BACKLOG.md` (open work) and `CHANGELOG.md` (what shipped).

## Layout

- `core/` — plain Kotlin, unit-tested: the pose library (`library/`), the practice generator (`plan/`), the practice clock (`run/`) and the audio synthesiser (`audio/`).
- `app/` — the Android app: Jetpack Compose screens (`ui/`), the session service and controller (`session/`), audio output (`audio/`), text-to-speech (`voice/`), storage (`data/`).
- `app/src/main/assets/images/` — pose photos from Wikimedia Commons; `credits.json` lists author and licence for each, shown in the app.
- `tools/fetch_images.py` — how the photos were chosen and downloaded.
