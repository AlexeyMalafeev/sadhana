# The practice generator

How `Generator` (`core/src/main/kotlin/sadhana/core/plan/Generator.kt`) turns
the home screen's settings into a practice, and how Swap works. The block
shapes and numbers live in `Templates.kt`; the rules and sources are
explained in [METHODOLOGY.md](../METHODOLOGY.md). The ⚠️ marks refer to
open items in `BACKLOG.md`.

## Inputs and output

`SessionParams` (`Plan.kt`): style, focus, number of poses, hold scale, rest,
savasana, Sun Salutation rounds and pace, side-switch time, get-ready time,
maximum difficulty and the option to start the second Yin side manually.
The generator itself is built with:

- `Preferences`: starred (`favorites`) and blocked (`excluded`) pose ids;
- `recent`: the pose ids of the last three guided practices of the same style,
  newest first (`Store.recentPoseSets`);
- a `Random` (seeded in tests, fresh for every practice in the app);
- the pose library with the current transfers and their custom holds applied;
- learned pose IDs from the pose library opt-ins.

The output is a `SessionPlan`: the params, the **resolved** focus (Surprise
me replaced by a concrete one) and a list of `PlanItem`s, each either a
`Pose` (asana, the role it fills, hold seconds per side) or a `Sun` block
(rounds, seconds per movement).

## Steps

### 1. Resolve the focus

Surprise me picks uniformly among the style's other foci (Full body
included, No Mat excluded). **Gentle** also caps difficulty at beginner for this practice;
Swap applies the same cap.

Hatha **No Mat** filters every candidate, including additions, swaps, preparations and counterposes, by `Position.STANDING`. The first four slots favour standing, standing, balance and standing, in that priority order. The style limit replaces the normal block caps. The first standing pick has order zero when possible. Home caps the displayed count at the available pool. No Sun Salutations are inserted, even if requested directly. The optional closing time is seated meditation.

Free practice bypasses selection. A plan with positive `freeSec` has no items and lasts exactly that long.

For Yin **Digestion**, the first slots go to twist, backbend, opening, forward fold, closing and hips, still performed in the usual Yin block order. Within each block the eight poses in `Templates.digestionPoses` have six times their usual selection weight. This lets Reclining Twist or Sphinx come up more often while leaving room for other choices and respecting exclusions, difficulty and recency.

### 2. Allocate slots to blocks (`allocate`)

Each block (role) gets a cap: `Templates.cap(role)` (for example 8 standing
poses, 3 twists, 2 Yin twists), lowered to the number of poses actually
eligible for that role after applying pose exclusions, difficulty and
pose opt-ins.

1. **Skeleton**: `Templates.skeleton(style, focus)` is an ordered list of
   blocks, most important first; a block may appear twice. The first N
   entries get one slot each, so a 4-pose Hatha practice with the Full body
   focus is standing, seated, warm-up, backbend. The skeletons for each focus
   put that focus's blocks first (Spine starts backbend, twist; Hips starts
   seated, standing).
2. **The rest** are handed out one at a time at random, each block's chance
   proportional to `weight / (1 + slots so far)^1.3`. The diminishing return
   keeps any one block from swelling; the randomness is a large part of the
   day-to-day variety.

Base weights: Hatha warm-up 1.2, standing 2.4, balance 1.0, core 0.5,
backbend 1.3, seated 1.8, twist 0.9, inversion 0.6, cool-down 0.9; Yin
opening 0.8, hips 2.4, forward 1.3, backbend 1.1, upper body 0.4, twist 0.9,
closing 0.7. Each focus multiplies some of them (`Templates.weights`), for
example Spine doubles backbends and twists, Balance & core multiplies balance
by 2.6 and core by 3, Shoulders multiplies the Yin upper-body block by 4.

### 3. Pick poses for each block (`pickGroups`)

Blocks are filled in practice order. For each block, poses are drawn one
**group** at a time until its slots are used:

- **Candidates**: poses of the style that can fill the block, not used yet in
  this practice, not blocked, within the difficulty limit, and whose
  counterpose chain fits in the slots left (`chain`, below).
- **Weights**:
  - focus: ×6 if the pose's first target is one of the focus's targets, ×4
    if its second is, ×2 if any later one is, ×1 otherwise. Full body and
    Gentle have no targets, so for them this factor is always 1;
  - Gentle: ×0.4 for standing poses, ×0.3 for poses that work leg strength,
    core or arms;
  - starred: ×1.8;
  - recency: ×0.12 if the pose was in the last practice, ×0.35 if in the
    one before, ×0.65 if in the one before that (multiplied if it was in
    several). Only guided practices of the same style count. Recency
    matches the exact entry ID. Stars, blocks and pose opt-ins use
    the original pose ID across styles.
- **The first warm-up pose** of a Hatha practice is drawn only from poses
  with `order` ≤ 2 (seated, supine, all fours, Child's Pose), if any are
  allowed.
- **Groups**: Bow reserves a preceding slot for Cobra or Locust. Wheel and One-Legged Wheel require Bridge, One-Legged King Pigeon requires Half Pigeon and Kneeling Pigeon requires Low Lunge. The preparation must be unused, available in the style and allowed. All members must fit. Swaps preserve the preparation for any remaining peak pose, and removing a preparation selects the linked group. Poses in `Library.optInPoses` require an explicit choice on the original pose or its cross-style copy. If the drawn pose has a `counter` list, one of its
  counterposes follows it, chosen at random among those allowed (a
  counterpose that needs its own counterpose, like Plough, is chosen with
  weight 0.7 against 1.0, and only if there is room for its chain). The
  group takes as many slots as it has poses. Counterposes may repeat a pose
  already used in the practice; leads never do.

### 4. Fill shortfalls

A block can come up short: its poses were used in an earlier block (Knees to
Chest fills either the warm-up or the cool-down), or all remaining
candidates need counterposes that don't fit. The missing slots go, one group
at a time, to the heaviest block that can still provide a pose (⚠️ BACKLOG,
Needs a decision 4: this ignores the block caps). If nothing anywhere can
fill a slot, the practice is shorter than requested. Blocks and moves can
reduce the number of poses available.

### 5. Order

Blocks run in role order. Inside a block, groups are sorted by
`Templates.flowRank` (Yin only: standing, seated, kneeling and all fours,
prone, inverted, supine) and then by the lead pose's `order`; a group's
poses stay together.

### 6. Sun Salutations

For Hatha with rounds > 0, one `Sun` item goes right after the last warm-up
pose (or first, if the practice has no warm-up). It doesn't count towards
the number of poses.

## Timing

`Timing` (`Plan.kt`):

- **Hold**: base hold × scale, rounded to 5 s with a 10 s minimum (Hatha) or
  to 15 s with a 30 s minimum (Yin). Transferred poses use the practice
  style's scale. Their base hold, rounding and minimum come from the
  original entry by default. A custom base hold uses the destination
  style's rounding and minimum.
- **Item time**: hold, or hold × 2 plus the timed side change for a
  bilateral pose. With manual Yin side changes, the second hold starts on
  Resume and the waiting time is outside the planned duration. Sun
  Salutations take rounds × 24 movements × pace.
- **Rests**: one after every item, including the last when there is a
  savasana; none after the last item without one.
- **Total** (`Timing.total`): get-ready + items + rests + savasana. The
  preview shows this; the practice clock matches it to the millisecond
  (tested).
- **Estimate** (`Timing.estimate`), shown on the home screen as "About N
  min" before a practice exists: uses the average pose of the style instead
  of real ones, so it can be off by a couple of minutes.

## Swap (`replace`)

The preview offers a searchable picker and a random swap. The practice
screen offers a random swap for the current or upcoming pose.
For the pose at index *i*:

- **If the preceding pose requires a counterpose**:
  only the other valid counterposes of that pose can take its place, each
  equally likely. If there are none (Camel has only Child's Pose), nothing
  happens and the preview says "No similar pose available".
- **Otherwise**, candidates are poses of the same style that aren't already
  in the practice, are unblocked, meet the difficulty limit (beginner for
  Gentle), and can be picked on their own. If a candidate needs a
  counterpose or preparation, the adjacent slot must already contain it.
  A candidate replacing a preparation must still prepare the next pose.
  Individual opt-ins still apply.
  The manual picker shows all eligible choices. The random swap prefers
  poses in the same block and otherwise considers poses that share at
  least two targets with the old one. It weights each candidate by
  (1 + shared targets),
  doubles the weight for the same body position, and applies the star and
  recency factors.
- The new pose keeps the old one's role, gets its own hold time, and leaves
  any counterpose after it in place (⚠️ BACKLOG, Needs a decision 2). Swap
  doesn't apply the gentle-first-pose rule (⚠️ Needs a decision 3).

## Removing a pose (preview only)

Remove deletes a single independent item. For adjacent poses connected by
required preparation or recovery, the preview names the whole chain and
asks before removing it. Manual removal must leave a pose, Sun Salutations or Savasana.

With zero poses, the generator skips the pose blocks. Hatha can still include
Sun Salutations. Either style can end with Savasana or use it alone.

In the preview, `Generator.addPose` counts the existing poses in each role
and subtracts their roles from the resolved focus’s skeleton. It picks the
first remaining role with an eligible independent pose, or draws a role
with the usual diminishing weights. Block limits and the Home limits of 24
Hatha or 10 Yin poses apply. The normal exclusions, difficulty, individual pose
choices, starter preference and pose weights apply. A new pose must be
unused and require neither preparation nor a counterpose. Insertion compares
group leaders in block, flow and pose order and skips entire linked groups.
Sun Salutations stay between warm-up and later blocks. If nothing fits,
the draft stays unchanged. Home settings stay unchanged after preview edits.

## Tests

`core/src/test/kotlin/sadhana/core/GeneratorTest.kt` generates practices for
every style and available focus at lengths of 1, 3, 5, 8, 12, 16 and 20
poses (up to 12 for Yin), with 40 seeds per combination. The tests cycle
through difficulty levels and alternate pose opt-ins. They check
exact pose count, blocks in order, every counterpose in place, no over-level pose, no
duplicate leads. Other tests cover exclusions, the recency penalty (under 3
repeats in a 12-pose practice on average), that a focus raises its blocks'
share by at least 10 percentage points, Sun Salutation placement, swaps, and
library consistency.
