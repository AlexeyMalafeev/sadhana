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

`SessionParams.poseCount` requests a number of holds. `SessionPlan.poseCount`
sums the holds in the actual plan. An ordinary pose counts once, a pose
practised on each side counts twice and a Sun block counts zero. A pair
stays in one item so the clock can use a side change between holds and
the preview can edit both together. The closing time is separate.

## Steps

### 1. Resolve the focus

Surprise me picks uniformly among the style's other foci (Full body
included, No Mat excluded). **Gentle** also caps difficulty at beginner for this practice;
Swap applies the same cap.

Hatha **No Mat** filters every candidate, including additions, swaps, preparations and counterposes, by `Position.STANDING`. The first four groups favour standing, standing, balance and standing, in that priority order. The style limit replaces the normal block caps. The first standing pick has order zero when possible. Home caps the request at the number of available standing holds or 24, whichever is lower. No Sun Salutations are inserted, even if requested directly. The optional closing time is seated meditation.

Free practice bypasses selection. A plan with positive `freeSec` has no items and lasts exactly that long.

For Yin **Digestion**, the first groups go to Twists & side bends, Backbend, Opening, Forward fold, Closing and Hips & legs, still performed in the usual Yin block order. The eight poses in `Templates.digestionPoses` are direct matches. Other rotations count as supporting poses. Side bends keep their ordinary weight.

### 2. Choose blocks and groups together (`pickGroups`)

`eligibleGroups` starts with every pose allowed by style, difficulty, blocks
and individual opt-ins. Each lead with a role has a group for each valid
combination of preparation and counterposes. A pose that needs neither is
a group by itself. A group's cost is the total number of holds in it.
For example, Half Pigeon, One-Legged King Pigeon and Child's Pose cost
five holds. The generator checks the remaining practice length before each
draw, so even the first group can use both sides.

For a body focus or Digestion, `keepMatchPossible` reserves space for one
directly relevant lead. Until one is chosen, the generator considers a
group if its lead is a direct match or a matching group can still fit
afterwards. With few single holds available it checks the best achievable
length again after the proposed choice. Later warm-ups need room for a
quiet starter when available. If no match fits, generation continues
with the ordinary eligible groups. The length and linked-pose checks
still apply.

1. **Priorities** come from `Templates.skeleton(style, focus, random)`. Pick the
   first block with a group that fits and remove one occurrence of that
   block from the list. In Hatha, Spine starts with backbend and twist,
   and Hips starts with seated and standing. A preparation and recovery count
   towards length but do not fill a second priority.
2. **Remaining groups** use a random choice of block, with probability
   proportional to `weight / (1 + entries so far)^1.3`. The diminishing
   return keeps any one block from swelling. The block caps in
   `Templates.cap` still count named entries, including preparations and
   counterposes. For instance, two different twists held on both sides
   use two places in a block and four holds in the practice.

Full body uses the generator's seeded coin toss. Hatha gives sixth priority
to either Core or Balance and tenth to the other. Yin gives second priority
to either Upper body or Twists & side bends. When Upper body goes first,
Twists & side bends replaces a second Hips & legs choice further down the list.
Closing stays seventh.

Hatha Hips, Hamstrings and Shoulders have two warm-ups among the first
five priorities. Hamstrings gives a second seated group fourth priority
in Hatha and a second forward fold third priority in Yin. Yin Shoulders
selects Upper body first and third. Hatha Legs offers three standing groups
in its first six choices. Gentle moves Cool-down or Closing to third place.
All these priorities affect selection. Playback always follows block order.

Base weights: Hatha warm-up 1.2, standing 2.4, balance 1.0, core 0.5,
backbend 1.3, seated 1.8, twist 0.9, inversion 0.6, cool-down 0.9; Yin
opening 0.8, hips 2.4, forward 1.3, backbend 1.1, upper body 0.4, twist 0.9,
closing 0.7. Each focus multiplies some of them (`Templates.weights`), for
example Hatha Spine multiplies backbends by 2 and twists by 2.2. Balance &
core multiplies balance by 2.6 and core by 3. Shoulders multiplies the Yin
upper-body block by 4.

### 3. Pick a group in the chosen block

- **Candidates** are distinct leads for groups that still fit. Each
  lead enters the draw once even if it has several possible preparations
  or recoveries.
- **Spine & back** tracks forward bends, backbends, rotations and side bends
  in groups already chosen. Hatha’s Standing and Seated blocks and Yin’s
  Twists & side bends block prefer movements still missing whenever possible.
  Yin gives the block two early choices so both types of movement can fit.
- **Weights** come from [FocusRules.kt](../core/src/main/kotlin/sadhana/core/plan/FocusRules.kt)
  and personal preferences. They compare eligible leads within this draw.
  - Body focuses and Digestion give ×6 to a direct match, ×3 to a supporting
    pose and ×1 otherwise. Rules combine ordered targets with the movement
    and original pose ID, so transfers retain their purpose. For instance,
    Chair and Hero both target the quadriceps. Only Chair gets the Legs &
    strength bonus. See [the focus table](../METHODOLOGY.md#how-a-focus-changes-the-practice).
  - Full body and No Mat leave the pose weights neutral.
  - Gentle multiplies standing poses by 0.4. Strength work gets a factor
    of 0.3. Other supine poses, Child's Pose and Yin Crocodile Rest get ×2.
  - starred: ×1.8;
  - recency: ×0.12 if the pose was in the last practice, ×0.35 if in the
    one before, ×0.65 if in the one before that (multiplied if it was in
    several). Only guided practices of the same style count. Recency
    matches the exact entry ID. Stars, blocks and pose opt-ins use
    the original pose ID across styles.
- **The first warm-up pose** of a Hatha practice is drawn only from poses
  with `order` ≤ 2 (seated, supine, all fours, Child's Pose), if any are
  allowed.
- **Preparations and counterposes** follow the [pairings in the methodology](../METHODOLOGY.md#hatha).
  The preparation must be unused. Among a lead's eligible combinations,
  the generator gives a counterpose that itself needs a counterpose
  (Plough) weight 0.7 against 1.0 for the others. Counterposes may repeat
  an earlier pose. Used poses cannot become new leads or preparations.

### 4. Restricted choices

`fittingGroups` excludes groups that would exceed the remaining count.
When there are too few independent single holds to guarantee a finish,
`fillable` compares how many holds can still fit after each choice. It
counts single holds and pairs directly and tries linked groups with and
without their required members. With only Mountain and Tree available,
requesting two picks Tree. Requesting three gives Mountain and both sides
of Tree. With only pairs available, an odd request falls one short.

When no block has room for the best-fitting options, the heaviest eligible
block may exceed its usual cap (⚠️ BACKLOG, Needs a decision 4). If no
whole group fits, the preview shows the shorter total.

### 5. Order

Blocks run in role order. Inside a block, groups are sorted by
`Templates.flowRank` (Yin only: standing, seated, kneeling and all fours,
prone, inverted, supine) and then by the first member's `order`. A group's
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
  min" before a practice exists, averages the total hold, switch and rest
  seconds of the pool over its number of holds. A pair contributes one
  switch and one rest. The estimate accounts separately for Sun Salutations
  and the final rest. The actual choice of poses can still change the time.

## Swap (`replace`)

The preview offers a searchable picker and a random swap. The practice
screen offers a random swap for the current or upcoming pose.

### Which poses are eligible?

- **If the preceding pose requires a counterpose**, only its other valid
  counterposes can take this slot. Camel has only Child's Pose, for example,
  so the picker offers no alternative.
- **Otherwise**, candidates are poses of the same style that aren't already
  in the practice, are unblocked, meet the difficulty limit (beginner for
  Gentle), and can be picked on their own. If a candidate needs a
  counterpose or preparation, the adjacent slot must already contain it.
  A candidate replacing a preparation must still prepare the next pose.
  Individual opt-ins still apply.
- The new pose keeps the old one's role, gets its own hold time, and leaves
  any counterpose after it in place (⚠️ BACKLOG, Needs a decision 2). Swap
  doesn't apply the gentle-first-pose rule (⚠️ Needs a decision 3).

### Manual picker

`Generator.replacementChoices` starts with the full list from `replacements`,
sorted by English name. A choice can add or subtract one hold within the
style limit. The default list includes only poses that can fill the slot's
assigned block and share a target among the first two targets of each pose.
If that list is empty, any shared target in the same block qualifies.
An identical first target takes priority, followed by the same body
position, then English name.

Search filters the selected list after this fallback. **Show all eligible
poses** opens the full list even if the default list is empty. Selecting a
pose checks eligibility again.

### Random swap

A random swap requires the same number of holds, including for counterposes.
It picks uniformly among valid alternatives for a required counterpose.
Otherwise it prefers poses in the same block. If none qualify, it considers
poses that share at least two targets with the old one. It weights each
candidate by (1 + shared targets), doubles the weight for the same body
position, and applies the star and recency factors.

## Removing a pose (preview only)

Remove deletes a single independent item. For adjacent poses connected by
required preparation or recovery, the preview names the whole chain and
asks before removing it. Manual removal must leave a pose, Sun Salutations or Savasana.

The preview updates both the count and duration after each edit. A
two-sided item is always removed, added or replaced as a pair.

With zero poses, the generator skips the pose blocks. Hatha can still include
Sun Salutations. Either style can end with Savasana or use it alone.

In the preview, `Generator.addPose` counts the existing poses in each role
and subtracts one role per group from the resolved focus’s skeleton. If the
draft lacks a direct match and one is available, it narrows the candidates
to direct matches. It picks the first remaining role with an eligible independent pose, or draws a role
with the usual diminishing weights. Block limits and the Home limits of 24
Hatha or 10 Yin holds apply. A single remaining place rules out a pair. The normal exclusions, difficulty, individual pose
choices, starter preference and pose weights apply. A new pose must be
unused and require neither preparation nor a counterpose. Insertion compares
group leaders in block, flow and pose order and skips entire linked groups.
Sun Salutations stay between warm-up and later blocks. If nothing fits,
the draft stays unchanged. Home settings stay unchanged after preview edits.

## Tests

`core/src/test/kotlin/sadhana/core/GeneratorTest.kt` generates practices for
every style and available focus at every length from 1 to 24 holds for
Hatha and 1 to 12 for Yin (including two beyond the UI limit), with
40 seeds per combination. The tests cycle
through difficulty levels and alternate pose opt-ins. They check
exact pose count, blocks in order, every counterpose in place, no over-level pose, no
duplicate leads, quiet warm-ups and at least one direct match for body
focuses and Digestion with the built-in library. Other tests cover exclusions, the recency penalty (under 3
repeats in a 12-pose practice on average), that a focus raises its blocks'
share by at least 10 percentage points, Sun Salutation placement, swaps, and
library consistency. Manual picker tests cover ranking, the fallback within
the assigned block and the restrictions on the full list.

`FocusTest.kt` compares the share of relevant holds with Full body over
200 seeds per focus and style. It also checks movement variety, the specific
pose weights, short practices, later warm-ups, transfers and restricted
libraries where a direct match would leave a hold unfilled.
