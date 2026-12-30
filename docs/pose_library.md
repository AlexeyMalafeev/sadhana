# The pose library

Every pose the app knows, as Kotlin data in
`core/src/main/kotlin/sadhana/core/library/HathaLibrary.kt` (91 poses) and
`YinLibrary.kt` (37 poses). `Library` looks them up by id or style. The Sun
Salutation sequence is separate (`SunSalutation.kt`, below).

Search for `Garudasana` to find Standing Eagle in Hatha and Seated Eagle
Arms in Yin. Standing Eagle balances on one leg with the other leg wrapped
around it. Seated Eagle Arms uses the arm position only.

## The `Asana` fields

| Field | Meaning |
|---|---|
| `id` | Permanent identifier, snake_case; Yin ids start with `y_`. History, stars, blocks and photo file names use it: never rename or reuse one. |
| `english`, `sanskrit` | Display names. `sanskrit` is null for Yin poses with no traditional equivalent (Deer, Toe Squat, Banana...). For Yin poses it is the nearest yang pose's name. |
| `style` | `HATHA` or `YIN`. A practice uses entries assigned to its style, including transfers. Poses supplied in both styles, such as Child's Pose, have separate built-in entries. |
| `roles` | The blocks of a practice the pose can fill (below). A pose can have several (Knees to Chest is both warm-up and cool-down). An empty set means the pose is never picked on its own and only appears as a counterpose (Crocodile). |
| `position` | `STANDING`, `ALL_FOURS`, `KNEELING`, `PRONE`, `SEATED`, `SUPINE` or `INVERTED`. Used to order Yin blocks, to make Swap prefer poses you don't have to get up for, and to reduce the chance of standing poses in Gentle practices. |
| `targets` | Body areas the pose works, **most important first**. Search and replacement suggestions use these labels. [Practice focuses](generator.md) also consider the movement and what the pose asks you to do. |
| `level` | 1 beginner, 2 intermediate, 3 advanced. Poses above the person's difficulty setting are never used. Hatha: 59 / 22 / 10. Yin: 31 / 6. |
| `sides` | True for poses held once per side, right first. The two holds count as two poses towards the requested length and stay together as one plan item. 43 Hatha and 17 Yin poses. |
| `hold` | Hold time **per side** in seconds at hold scale ×1.0. |
| `holdStyle` | Style used for hold rounding and the minimum. A transfer keeps its original hold style until it has a custom base hold. |
| `order` | Position inside its block: lower comes first. Values only matter relative to other poses of the same block. |
| `description` | One or two sentences on getting into the pose. |
| `cues` | Two or three short alignment cues, shown under "How to". |
| `caution` | Who should skip or modify it; shown in red. Optional. |
| `counter` | If not empty, the pose must be followed directly by one of these ids (its counterpose). |
| `dynamic` | Moved with the breath rather than held (Cat-Cow). Changes the label on the practice screen to "Move with the breath". |
| `props` | Optional props ("a strap helps", "a wall"). |
| `spoken` | What the voice says when the English name reads badly aloud ("Warrior two", "Downward facing dog"). |

## Targets

`HIPS` (outer hips), `GROIN` (inner thighs), `HIP_FLEXORS`, `HAMSTRINGS`,
`QUADS`, `GLUTES`, `CALVES` (calves and ankles), `FEET`, `LOWER_BACK`,
`UPPER_BACK`, `SPINE`, `SIDE_BODY`, `CHEST`, `SHOULDERS`, `ARMS` (arms and
wrists), `CORE`, `LEGS` (leg strength), `BALANCE`, `NECK`. The library
screen's search matches their labels, so "hamstrings" finds every pose that
works them.

## Roles (blocks)

A practice runs through its style's roles in this order (`Role` declaration
order). Counts cover the built-in entries that can fill each role before
transfers and practice filters such as difficulty.

| Hatha role | Poses | | Yin role | Poses |
|---|---|---|---|---|
| Warm-up | 13 | | Opening | 8 |
| Standing | 20 | | Hips & legs | 13 |
| Balance | 7 | | Backbend | 7 |
| Core | 10 | | Forward fold | 7 |
| Backbend | 13 | | Upper body | 4 |
| Seated | 14 | | Twists & side bends | 5 |
| Twist | 5 | | Closing | 6 |
| Inversion | 6 | | | |
| Cool-down | 8 | | | |

## Hold time conventions

- **Hatha**, at ×1.0: 20–30 s per side for standing, balancing and active
  poses, with shorter 10–15 s holds for Low Plank and demanding variations; 40–60 s for forward bends, hip openers and resting poses; 60 s for
  Shoulderstand and Headstand; 90 s for Legs Up the Wall. Classical Hatha
  holds (Iyengar, Sivananda) run from a few breaths to several minutes; these
  sit at the short end to fit 10–20 minute practices.
- **Yin**, at ×1.0: 3 minutes is the norm (Clark: 3–5 minutes, less for
  beginners); 2–2.5 minutes per side for bilateral and intense poses (Dragon,
  Frog, Seal, Saddle); 1 minute for the feet (Toe Squat, Ankle Stretch) and
  Seated Eagle Arms; 90 s for holds such as Squat, Crocodile Rest and Dragon
  Flying Low.
- The hold scale multiplies these; the result is rounded to 5 s for Hatha
  (minimum 10 s) and 15 s for Yin (minimum 30 s) (`Timing.holdFor`).

## Order conventions

`order` keeps transitions natural inside a block. Hatha relies on it alone;
Yin blocks are first sorted by position (standing, seated, kneeling and all
fours, prone, inverted, supine) and then by `order`, so the practice sinks
gradually to the floor. Examples:

- Hatha warm-up: 0 seated (Easy Pose, Seated Side Bend), 1 supine (Knees to
  Chest, Reclining Hand-to-Big-Toe), 2 all fours and Child's Pose, 3 kneeling
  (Puppy, Low Lunge, Half Split), 4 Downward Dog. The first warm-up pose uses order ≤ 2 (`Templates.STARTER_ORDER`) when an eligible starter is available.
- Hatha standing: Mountain and side bends, Chair, the Warriors, Reverse
  Warrior, Side Angle, Triangle, Pyramid, the revolved poses, wide-legged
  folds, Goddess, Garland, and Standing Forward Bend last (13).
- Hatha backbends: prone (Sphinx 0 through One-Legged King Pigeon 5), kneeling (Half Camel, Camel and Kneeling Pigeon 6), supine
  (Bridge 7, Fish 8, Wheel 9, One-Legged Wheel 10). Linked groups sort by their first pose.

The poses in `Library.optInPoses` need individual opt-in from the pose detail
screen. Copies share the choice. The [sequencing rules](../METHODOLOGY.md#hatha)
list these poses and their preparations. The new Lion and Low Plank entries
follow the normal difficulty setting. The photo for Yin Saddle shows the
full reclining position, with a bolster still suggested for support.

## Counterposes

A pose with a `counter` list is always followed directly by one of those
poses; the generator never places it where its counterpose doesn't fit. The
counterpose may itself need one (Shoulderstand → Plough → Fish). Counterposes
count towards the number of poses and may repeat a pose used earlier
(Child's Pose in the warm-up and again after Camel).

| Pose | Followed by |
|---|---|
| Upward-Facing Dog | Child's Pose or Downward Dog |
| Bow | Child's Pose or Crocodile |
| Camel, Half Camel | Child's Pose |
| Wheel, One-Legged Wheel | Knees to Chest |
| Kneeling Pigeon, One-Legged King Pigeon | Child's Pose |
| Hand-Supported Inversion | Fish |
| Headstand | Child's Pose |
| Shoulderstand | Fish, or Plough (then Fish) |
| Plough | Fish |
| Toe Squat (Yin) | Ankle Stretch |
| Seal, Saddle (Yin) | Child's Pose |
| Snail (Yin) | Supported Bridge, Supported Fish, Reclining Twist or Reclining Butterfly |

## Sun Salutation

`SunSalutation.round` is Satyananda's 12 positions twice: the right leg
steps back in the first half and the left in the second. The opposite foot comes forward in step 9 of each half. Each step has an
English name, a Sanskrit name, its breath (inhale, exhale, or "pause if comfortable" for Ashtanga Namaskara), a short cue and an image id (`sun_1` …
`sun_7`; positions that repeat share an image). `SunSalutation.spoken(step)`
gives the voice text, for example "Inhale. Raised arms". Sun Salutations are
a single plan item, not poses: they don't count towards the number of poses.

## Moving and copying poses

The pose library menu changes which tab offers a pose and which style can
generate it. A copy appears in both styles, and a move appears only in the
destination style. A transferred pose gets roles in the destination style
and keeps its original instructions and level. It uses the original base
hold, minimum and rounding by default. A custom hold applies to the
destination entry and uses that style's hold scale, minimum and rounding.
The custom hold carries over when changing between a copy and a move.
The Transfers tab shows each copy or move once. **Revert transfer** restores
the default placement and clears the custom hold.
Both entries share stars, blocks and photos through the original pose ID,
so a star given to the destination entry stays with the original when
reverted. The destination entry uses a stable ID derived from the original,
so history can still display it after a reversion.

A pose that requires a counterpose can only be generated when at least
one of its compatible counterposes is available in the same style. Copy
or move the counterpose too. Moving a counterpose out of a style can make
poses that depend on it unavailable there.

## Adding a pose

1. Add an entry to the right library file. Pick a new id, the roles it can
   fill, its position, its targets in order of importance, its level, sides,
   hold and an `order` that places it sensibly among the poses of each of
   its blocks. Check `plan/FocusRules.kt` for movement and strength rules
   that need the new pose's ID.
2. If it needs a counterpose, list it in `counter`, and check the
   counterpose is allowed at every difficulty level the pose is.
3. Run `./gradlew :core:test` (the library test checks ids and counterposes;
   the generator tests check every plan still follows the rules) and
   `./gradlew :core:samples` to see it in context.
4. Add a photo if there is a good free one (`images.md`).
5. Update the counts in this file and, if it changes a rule, in
   `METHODOLOGY.md`.
