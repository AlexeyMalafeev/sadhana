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
2. **Photos for the 21 poses that have none.** Hatha: Seated Side Bend, Knees
   to Chest, Thread the Needle, Half Split, Standing Crescent Moon, High
   Lunge, Raised Legs, Easy Pose Forward Fold, Marichi's Twist, Dolphin, Eye
   of the Needle. Yin: Toe Squat, Deer, Frog, Reclining Swan, Half Saddle,
   Thread the Needle, Eagle Arms, Banana, Cat Pulling Its Tail, Twisted
   Roots. The Commons searches for most of these were refused while
   Wikimedia was rate-limiting (`docs/images.md`), so they were never
   properly searched: re-run them slowly first. Other options: Openverse
   (searches CC-licensed images across sites), photos the user takes of
   themselves (most consistent, no licence questions), or drawn
   illustrations. Several photos in use show a variation rather than the
   exact pose (noted in `credits.json`); those are candidates for
   replacement too.
3. **A "bowel health" focus.** Traditional sources do have a digestive
   group: Satyananda's *Asana Pranayama Mudra Bandha* describes the
   Pawanmuktasana part 2 series ("digestive/abdominal group": leg lock,
   rocking and rolling, the sleeping abdominal twist, boat) and the five
   Shankhaprakshalana asanas (Tadasana with the arms up, Swaying Palm Tree,
   Waist Rotating, Twisting Cobra, Abdominal Massage squat), and recommends
   Vajrasana after meals. Design: a new `Target` (abdomen) tagged on the
   relevant existing poses (twists, Knees to Chest, Garland, prone
   backbends, forward folds; for Yin, twists, Child's Pose, Caterpillar,
   Squat, Happy Baby), the missing poses added to the library, a skeleton
   and weights in `Templates.kt` that favour twists, compression and
   gentle prone backbends, and a caution that the practice is for an empty
   stomach. Describe it as traditional; make no medical claims. Decide the
   label ("Bowel health", "Digestion") and whether it exists for Yin too.
4. **More music options.** Candidates, each a new `Music` class
   (`docs/audio.md`): a singing-bowl soundscape (bowls struck and left to
   ring, at long intervals); a shruti box or harmonium drone; a breathy
   bansuri-like flute playing slow phrases in a raga-like scale over a
   drone; a choir pad on "aah/ooh" vowels; a rain, stream or forest
   ambience layer that can play under any preset; slow kalimba or handpan
   patterns. Possible controls: a fixed key instead of a random one, a
   sparse/dense setting, a default preset per style. Needs the user's pick
   of which to build first.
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

## Bugs / known issues

### Confirmed bugs

1. **Swap ignores the beginner limit of the Gentle focus**
   (`docs/generator.md`). `Generator.generate` caps difficulty at 1 for
   Gentle, but the plan keeps the user's own `maxLevel`, and
   `Generator.replace` reads that one. So in a Gentle practice, Swap can
   bring in an intermediate pose. Fix: store the effective parameters in
   the plan, or apply the cap in `replace` too.
2. **The variety penalty counts the last three practices of either style**
   (`docs/generator.md`). `Store.recentPoseSets` returns the last three
   sessions regardless of style, and Hatha and Yin pose ids never overlap.
   After three Yin days, the next Hatha practice gets no penalty at all,
   and alternating styles halves the effect. Fix: take the last three
   sessions of the style being generated.
3. **History overstates Sun Salutations** (`docs/practice_session.md`):
   `SessionRecord.sunRounds` is the number of rounds planned, so a skipped
   Sun Salutation still shows as "and 3 Sun Salutation rounds" on the
   summary. Record the rounds actually completed.

### Unverified / needs a decision

1. **Removing a pose in the preview ignores counterposes**
   (`docs/generator.md`). Removing Child's Pose after Camel leaves Camel
   without its counterpose; removing Camel leaves a Child's Pose that is no
   longer needed (and may be the second one in the practice). Either remove
   the pair together, or offer only Swap for poses in a pair.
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
3. **No tests for `app/`**: the controller, service, storage and screens
   are only checked by hand on the emulator. A Robolectric test for
   `Store` and `SessionController.record` would cover the riskiest parts
   (history and settings persistence).
4. **Show the version** (`versionName`) on the About screen, so bug reports
   can say which build they came from.
5. **Saved-data migrations** (`docs/ui.md`): settings and history have no
   version field. Add one before the first change that renames or
   restructures a field. Worse, a history file that fails to decode loads
   as empty and is overwritten by the next practice; keep a backup copy, or
   refuse to write, when decoding fails.

## Ideas

Unprioritised; each needs a design decision before work starts.

None yet beyond the requested features above.
