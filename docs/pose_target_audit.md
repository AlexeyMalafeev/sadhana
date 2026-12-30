# Which poses make good replacements?

Audit of Sadhana’s 128 built-in poses, 30 December 2026. The [preview](ui.md#practice-preview) now uses the recommended replacement list and fallback. The [new focus rules](../METHODOLOGY.md#how-a-focus-changes-the-practice) also account for the purpose of each movement. The library tags and random swaps are unchanged. The findings and pose weights below describe the original behaviour.

**The manual picker was the main reason unrelated poses appeared.** It started with every eligible replacement in the style, sorted by English name. In the version before the counting change, 57% of Hatha options and 53% of Yin options shared no target with the pose being replaced. Removing secondary targets from the library would leave those unfiltered lists just as long.

I recommend showing poses from the same part of the practice that share a main or second target first. If that leaves no choices, allow a match on any target in the same part. Keep **Show all eligible poses** for intentional changes and for poses without a close match. Keep all existing restrictions on difficulty, opt-ins, blocks, preparation, recovery and length.

## How the original picker worked

A **block** is a part of a practice, such as Standing, Balance or Backbend. A **target** is a body area or skill, such as quadriceps or balance. A **focus** is a choice on Home, such as Legs & strength, which changes the mix of blocks and the weights of poses within them. A pose can have several targets while belonging to just one block.

- **Choose replacement pose** checks eligibility and neighbouring poses. It requires no shared block, target or body position. Typing a search matches either name or any target label, including a pose’s fifth target. A new pose keeps the old block heading.
- **Swap for a similar pose** tries the same block first. A match there can have zero shared targets. Shared targets and the same body position increase the chance of a match. Only if the block has no candidate does Swap require two shared targets elsewhere. Required recoveries follow their own rules. The side-count change also makes random swaps keep the same number of holds.

I reproduced the heading problem on the Android emulator. Chair Pose lists quadriceps, glutes, leg strength and upper back. The first option was Bharadvaja’s Twist, which lists spine and shoulders. After selection the seated twist appeared under **Standing**. The library correctly puts it in **Twist**. The display kept the original slot’s heading. Compare the descriptions of [Chair Pose](https://www.yogajournal.com/poses/chair-pose-2/) and [Bharadvaja’s Twist](https://iyengarbks.yoga/pose/bharadvajasana-i). If a user explicitly picks outside the block, I would flag that difference on the row and keep the sequence in place.

## How much narrower could the list be?

I compared the existing picker with four filters on the same lists. Each cell gives the median number of options and the percentage of lists that would be empty. These are measurements on the original app, before changing how sides count. A median of four means half the lists had at most four choices and half had at least four.

| Rule for showing a replacement | Hatha | Yin |
|---|---:|---:|
| All eligible, as shown at the time of the audit | 63 · 0% empty | 23 · 0% empty |
| Same block only | 7 · 0.6% empty | 4 · 0.1% empty |
| Same block and any shared target | 5 · 1.5% empty | 3 · 3.4% empty |
| Same block and identical first target | 1 · 33.6% empty | 1 · 39.6% empty |
| **Same block and a match within both poses’ first two targets, falling back to any match in the block** | **4 · 1.5% empty** | **2 · 3.4% empty** |

An identical first target is too strict. Plank lists core then arms & wrists. Low Plank reverses those two, so this rule loses a close match. The recommended filter kept the list to ten or fewer choices in every sampled case. The full list would still be useful for the 145 Hatha and 333 Yin cases with no shared target in the block.

Examples from the first generated practice of each style, before the counting change, show why both block and target matter.

| Original pose | Eligible | Same block and any shared target | First two targets on both poses |
|---|---:|---:|---|
| Tree | 63 | 5 | Dancer, Extended Hand-to-Big-Toe, Half Moon, Standing Eagle, Warrior III |
| Sphinx, Hatha | 63 | 4 | Cobra, Fish, Locust |
| Triangle | 63 | 16 | Extended Side Angle, Pyramid, Reverse Warrior, Revolved Triangle, Standing Crescent Moon, Standing Forward Bend, Upward Salute |
| Banana | 23 | 1 | Half Butterfly Side Bend |
| Ankle Stretch | 23 | 0 | No match in Opening |

Tree and Sphinx had **identical** alphabetical lists. Triangle matched every other available Standing pose if any target was enough, including Chair Pose through leg strength alone. Even the narrower rule can surface a weak match such as Upward Salute through side body. I would rank matching first targets and the same body position higher within the shorter list.

## Where classification deserves review

The inventory contains 91 Hatha and 37 Yin entries. All have targets and none repeats a target within an entry. Only 18 entries can fill more than one block. In contrast, 38 have four or five targets, and 19 match four or more target-based focuses. A high count alone does not establish an error.

| Number of targets | Hatha entries | Yin entries |
|---|---:|---:|
| 1 | 1 | 2 |
| 2 | 19 | 14 |
| 3 | 36 | 18 |
| 4 | 30 | 3 |
| 5 | 5 | 0 |

### Strongest evidence for changing the focus rules

**Hamstrings & forward folds** accepts any of hamstrings, calves & ankles or lower back. Of 58 matching entries, 27 mention hamstrings, 25 qualify through lower back alone and six through calves & ankles without hamstrings. One of the 58 is Hatha Crocodile, used only for recovery. Some indirect matches are forward folds. Others are backbends or ankle work.

- Sphinx in both styles, Yin Seal and Yin Crocodile Rest get the strongest target multiplier (×6) for Hamstrings & forward folds because lower back is their first target. Caterpillar gets the same multiplier for hamstrings. They compete in different blocks, so their overall selection probabilities differ. [Yin Yoga’s Sphinx and Seal description](https://yinyoga.com/yinsights/sphinx-seal/) and [its movement table](https://yinyoga.com/creating-yin-yoga-flows/) distinguish extension from forward bending.
- Yin Ankle Stretch also gets ×6 for Hamstrings & forward folds because the app combines calves and ankles. [The pose description](https://yinyoga.com/yinsights/ankle-stretch/) emphasises the ankles. I would keep its ankle target and remove the automatic link from ankle work to this focus.
- Knees to Chest has just two targets. Lower back gives it ×6 for both Spine & back and Hamstrings & forward folds. Glutes gives it ×4 for both Hips and Legs & strength. Cutting every pose to two targets would leave this case unchanged.
- Noose Pose, Locust, Bow, Bridge and Hatha Reclining Twist each match five of the six Hatha focuses. For example, Bridge gets a bonus for Hamstrings & forward folds solely from its fourth target, lower back.

I would base this focus on a direct hamstrings target or a forward fold, with separate consideration for supporting poses. A backbend can still supply variety in a backbend block without receiving a special bonus for forward folds.

### Pose-level findings and judgement calls

| Entry | Evidence | Recommendation for review |
|---|---|---|
| Yin Dangling | The app puts hamstrings first, lower back second, and assigns only Opening. Its instructions use bent knees. [Bernie Clark’s description](https://yinyoga.com/yinsights/dangling/) emphasises the lower back in that variation and names Caterpillar as an alternative. | Review lower back as the first target. Consider allowing Forward fold where a standing pose fits. |
| Banana and Half Butterfly Side Bend | Both are in Twist. The [app’s method](../METHODOLOGY.md#yin) explicitly groups twists and side bends. [Clark’s movement table](https://yinyoga.com/creating-yin-yoga-flows/) distinguishes side bending from rotation. | Label the block “Twists & side bends” and favour the same movement within it. The current heading hides the distinction. |
| Hatha and Yin Child’s Pose | Both put lower back and outer hips first. Hatha adds shoulders, Yin adds spine. They share a name but play different roles in their respective sequences. | Keep the shared main targets. The third tag alone is weak evidence that either pose is wrong. |
| Hatha Chair Pose | Upper back is fourth. That one label pulls Chair into both Spine & back and Shoulders & chest. The main targets are quadriceps and glutes. | Keep useful secondary labels for search. Give them less influence when suggesting replacements. |

These are checks of the app’s classification and a selection of pose descriptions. The sources support the specific comparisons above. They do not determine a unique ranking for every pose.

## How the measurements were made

I ran the [generator](../core/src/main/kotlin/sadhana/core/plan/Generator.kt) with Kotlin random seeds 0–999 for each style, Full body, 10 requested poses, Intermediate difficulty, no Sun Salutations, no history, transfers, opt-ins, stars or exclusions. For each preview row outside a linked preparation or recovery group, I counted every result from `Generator.replacements`. An option appearing in several lists counts once per appearance. A shared block means the candidate can fill the original row’s assigned role. A shared target means an exact target in common.

| Version | Style | Lists checked | Options with no shared target | Median list length | Median with recommended rule |
|---|---|---:|---:|---:|---:|
| Original [c680c8d](https://github.com/AlexeyMalafeev/sadhana/tree/c680c8d) | Hatha | 10,000 | 359,831 of 630,399 (57.1%) | 63 | 4 |
| Original | Yin | 9,678 | 118,013 of 224,637 (52.5%) | 23 | 2 |
| Each side counts | Hatha | 5,767 | 221,413 of 384,683 (57.6%) | 67 | 4 |
| Each side counts | Yin | 6,431 | 55,646 of 113,826 (48.9%) | 13 | 2 |

The second run checks that the conclusion still holds with the [new counting rule](https://github.com/AlexeyMalafeev/sadhana/commit/f557b0a). Ten holds usually occupy fewer rows. Yin is also at its ten-hold limit, so a single hold cannot be replaced with a pair there. These samples describe the built-in library under the settings above. Individual lists will vary with the practice and personal settings.

### Check after implementation

I repeated the second run with the new picker. For independent poses, the median list fell from 67 to 4 choices in Hatha and from 13 to 2 in Yin. Checking later targets found alternatives for 103 Hatha and 164 Yin rows. Even after that fallback, 16 Hatha and 150 Yin rows had no similar pose. **Show all eligible poses** lets the user see any remaining alternatives.

The [pose model](../core/src/main/kotlin/sadhana/core/model/Model.kt) defines the groups and [the preview](../app/src/main/java/sadhana/app/ui/PreviewScreen.kt) displays the [ranked suggestions and full list](generator.md#manual-picker). The reference below lists all [Hatha](../core/src/main/kotlin/sadhana/core/library/HathaLibrary.kt) and [Yin](../core/src/main/kotlin/sadhana/core/library/YinLibrary.kt) entries.

## Target counts across the 128 built-in poses

The first target in each entry is its main target. The totals in the “All” columns include main and secondary targets. Counts include all 91 Hatha entries and 37 Yin entries before transfers or difficulty limits. Poses in both styles have separate entries. Each entry counts once here, even when practised on both sides.

| Target | Main in Hatha | All in Hatha | Main in Yin | All in Yin | Main overall | All entries |
|---|---|---|---|---|---|---|
| lower back | 6 | 22 | 5 | 18 | 11 | 40 |
| shoulders | 5 | 32 | 3 | 4 | 8 | 36 |
| outer hips | 8 | 21 | 6 | 11 | 14 | 32 |
| hamstrings | 11 | 20 | 5 | 7 | 16 | 27 |
| chest | 8 | 20 | 1 | 6 | 9 | 26 |
| inner thighs | 5 | 15 | 6 | 9 | 11 | 24 |
| quadriceps | 2 | 18 | 3 | 6 | 5 | 24 |
| hip flexors | 3 | 16 | 1 | 7 | 4 | 23 |
| spine | 12 | 15 | 3 | 7 | 15 | 22 |
| balance | 9 | 21 | 0 | 0 | 9 | 21 |
| core | 7 | 16 | 0 | 0 | 7 | 16 |
| upper back | 0 | 11 | 0 | 5 | 0 | 16 |
| glutes | 1 | 10 | 0 | 5 | 1 | 15 |
| leg strength | 1 | 15 | 0 | 0 | 1 | 15 |
| calves & ankles | 0 | 10 | 1 | 3 | 1 | 13 |
| side body | 6 | 10 | 2 | 2 | 8 | 12 |
| arms & wrists | 4 | 11 | 0 | 0 | 4 | 11 |
| neck | 2 | 6 | 0 | 3 | 2 | 9 |
| feet | 1 | 3 | 1 | 3 | 2 | 6 |

## How targets matched a practice focus at the time of the audit

Each row counts entries with at least one matching target, including entries that require individual opt-in. One entry may match several focuses. Legs & strength and Balance & core are available only in Hatha. Digestion uses a separate list of Yin poses. Full body, Gentle, No Mat and Surprise me have no target list.

| Practice focus | Targets that qualify | Hatha | Yin |
|---|---|---|---|
| Hips | outer hips, inner thighs, hip flexors, glutes | 51 | 21 |
| Spine & back | spine, lower back, upper back, side body | 49 | 25 |
| Hamstrings & forward folds | hamstrings, calves & ankles, lower back | 38 | 20 |
| Shoulders & chest | shoulders, chest, upper back, neck, arms & wrists | 49 | 10 |
| Legs & strength | leg strength, quadriceps, glutes, calves & ankles | 42 | — |
| Balance & core | balance, core | 29 | — |

## Pose-by-pose reference

A block is a part of the practice such as Warm-up or Backbend. The table uses the original block names. Yin’s Twist block is now called **Twists & side bends**.

The original generator gave ×6 for the first target, ×4 for the second and ×2 for any later match. These historical weights applied within each block. The [current generator](generator.md) also considers movement and uses ×6, ×3 and ×1 for direct, supporting and other poses. Hatha Crocodile appears only as a required recovery, so it counts in the tables above but has no independent selection weight.

### Hatha

| Pose | Blocks | Main target | Other targets | Focus weights |
|---|---|---|---|---|
| Balancing Table | Warm-up, Core | core | balance, glutes | Balance & core ×6, Hips ×2, Legs & strength ×2 |
| Bharadvaja's Twist | Twist | spine | shoulders | Spine & back ×6, Shoulders & chest ×4 |
| Boat | Core | core | hip flexors | Balance & core ×6, Hips ×4 |
| Bound Angle | Seated | inner thighs | outer hips | Hips ×6 |
| Bound Revolved Side Angle | Standing | spine | shoulders, leg strength, balance | Spine & back ×6, Shoulders & chest ×4, Legs & strength ×2, Balance & core ×2 |
| Bow | Backbend | chest | quadriceps, hip flexors, shoulders, lower back | Shoulders & chest ×6, Legs & strength ×4, Hips ×2, Spine & back ×2, Hamstrings & forward folds ×2 |
| Bridge | Backbend | glutes | hip flexors, chest, lower back | Hips ×6, Legs & strength ×6, Spine & back ×2, Hamstrings & forward folds ×2, Shoulders & chest ×2 |
| Camel | Backbend | chest | hip flexors, quadriceps, shoulders | Shoulders & chest ×6, Hips ×4, Legs & strength ×2 |
| Cat-Cow | Warm-up | spine | lower back, upper back, neck | Spine & back ×6, Hamstrings & forward folds ×4, Shoulders & chest ×2 |
| Chair Pose | Standing | quadriceps | glutes, leg strength, upper back | Legs & strength ×6, Hips ×4, Spine & back ×2, Shoulders & chest ×2 |
| Child's Pose | Warm-up, Cool-down | lower back | outer hips, shoulders | Spine & back ×6, Hamstrings & forward folds ×6, Hips ×4, Shoulders & chest ×2 |
| Cobra | Backbend | lower back | upper back, chest | Spine & back ×6, Hamstrings & forward folds ×6, Shoulders & chest ×4 |
| Cow Face | Seated | outer hips | shoulders, chest | Hips ×6, Shoulders & chest ×4 |
| Crocodile | Recovery only | lower back | — | — |
| Crow | Core | arms & wrists | core, balance | Shoulders & chest ×6, Balance & core ×4 |
| Dancer | Balance | balance | quadriceps, hip flexors, chest | Balance & core ×6, Legs & strength ×4, Hips ×2, Shoulders & chest ×2 |
| Dancer with Overhead Grip | Balance | balance | shoulders, quadriceps, chest, hip flexors | Balance & core ×6, Shoulders & chest ×4, Hips ×2, Legs & strength ×2 |
| Dolphin | Inversion | shoulders | hamstrings, arms & wrists, core | Shoulders & chest ×6, Hamstrings & forward folds ×4, Balance & core ×2 |
| Downward-Facing Dog | Warm-up | hamstrings | calves & ankles, shoulders, arms & wrists | Hamstrings & forward folds ×6, Legs & strength ×4, Shoulders & chest ×2 |
| Easy Pose | Warm-up | outer hips | spine | Hips ×6, Spine & back ×4 |
| Easy Pose Forward Fold | Seated | outer hips | lower back | Hips ×6, Spine & back ×4, Hamstrings & forward folds ×4 |
| Easy Seated Twist | Twist | spine | upper back | Spine & back ×6, Shoulders & chest ×4 |
| Extended Hand-to-Big-Toe | Balance | balance | hamstrings | Balance & core ×6, Hamstrings & forward folds ×4 |
| Extended Puppy | Warm-up | shoulders | chest, upper back | Shoulders & chest ×6, Spine & back ×2 |
| Extended Side Angle | Standing | side body | leg strength, inner thighs | Spine & back ×6, Legs & strength ×4, Hips ×2 |
| Eye of the Needle | Cool-down | outer hips | glutes | Hips ×6, Legs & strength ×4 |
| Fire Log | Seated | outer hips | inner thighs | Hips ×6 |
| Fish | Backbend | chest | neck, upper back | Shoulders & chest ×6, Spine & back ×2 |
| Garland (Squat) | Standing | outer hips | inner thighs, calves & ankles, lower back | Hips ×6, Spine & back ×2, Hamstrings & forward folds ×2, Legs & strength ×2 |
| Gate | Seated | side body | hamstrings, inner thighs | Spine & back ×6, Hamstrings & forward folds ×4, Hips ×2 |
| Goddess | Standing | inner thighs | outer hips, quadriceps, leg strength | Hips ×6, Legs & strength ×2 |
| Half Camel | Backbend | chest | hip flexors, quadriceps, shoulders | Shoulders & chest ×6, Hips ×4, Legs & strength ×2 |
| Half Lord of the Fishes | Twist | spine | outer hips, lower back | Spine & back ×6, Hips ×4, Hamstrings & forward folds ×2 |
| Half Moon | Balance | balance | side body, leg strength, inner thighs | Balance & core ×6, Spine & back ×4, Hips ×2, Legs & strength ×2 |
| Half Pigeon | Seated | outer hips | glutes, hip flexors | Hips ×6, Legs & strength ×4 |
| Half Split | Warm-up | hamstrings | calves & ankles | Hamstrings & forward folds ×6, Legs & strength ×4 |
| Hand-Supported Inversion | Inversion | core | shoulders, spine | Balance & core ×6, Shoulders & chest ×4, Spine & back ×2 |
| Happy Baby | Cool-down | inner thighs | outer hips, lower back | Hips ×6, Spine & back ×2, Hamstrings & forward folds ×2 |
| Hare Pose (Rabbit) | Warm-up | shoulders | upper back, lower back, outer hips | Shoulders & chest ×6, Spine & back ×4, Hips ×2, Hamstrings & forward folds ×2 |
| Head-to-Knee | Seated | hamstrings | lower back, inner thighs | Hamstrings & forward folds ×6, Spine & back ×4, Hips ×2 |
| Headstand | Inversion | core | shoulders, balance | Balance & core ×6, Shoulders & chest ×4 |
| Hero | Seated | quadriceps | calves & ankles, feet | Legs & strength ×6, Hamstrings & forward folds ×4 |
| High Lunge | Standing | hip flexors | quadriceps, leg strength, balance | Hips ×6, Legs & strength ×4, Balance & core ×2 |
| Kneeling Pigeon | Backbend | chest | shoulders, hip flexors, quadriceps | Shoulders & chest ×6, Hips ×2, Legs & strength ×2 |
| Knees to Chest | Warm-up, Cool-down | lower back | glutes | Spine & back ×6, Hamstrings & forward folds ×6, Hips ×4, Legs & strength ×4 |
| Legs Up the Wall | Inversion, Cool-down | hamstrings | lower back | Hamstrings & forward folds ×6, Spine & back ×4 |
| Lion Pose | Seated | neck | feet, quadriceps | Shoulders & chest ×6, Legs & strength ×2 |
| Locust | Backbend | lower back | glutes, upper back, hamstrings | Spine & back ×6, Hamstrings & forward folds ×6, Hips ×4, Legs & strength ×4, Shoulders & chest ×2 |
| Low Lunge | Warm-up | hip flexors | quadriceps, chest | Hips ×6, Legs & strength ×4, Shoulders & chest ×2 |
| Low Plank | Core | arms & wrists | core, shoulders | Shoulders & chest ×6, Balance & core ×4 |
| Marichi's Twist | Twist | spine | outer hips | Spine & back ×6, Hips ×4 |
| Mountain Pose | Standing | balance | leg strength | Balance & core ×6, Legs & strength ×4 |
| Noose Pose | Standing | spine | calves & ankles, shoulders, outer hips | Spine & back ×6, Hamstrings & forward folds ×4, Legs & strength ×4, Hips ×2, Shoulders & chest ×2 |
| One-Legged King Pigeon | Backbend | outer hips | hip flexors, quadriceps, shoulders, chest | Hips ×6, Shoulders & chest ×2, Legs & strength ×2 |
| One-Legged Wheel | Backbend | chest | shoulders, arms & wrists, glutes, balance | Shoulders & chest ×6, Hips ×2, Legs & strength ×2, Balance & core ×2 |
| Plank | Core | core | arms & wrists, shoulders | Balance & core ×6, Shoulders & chest ×4 |
| Plough | Inversion | spine | hamstrings, neck, shoulders | Spine & back ×6, Hamstrings & forward folds ×4, Shoulders & chest ×2 |
| Pyramid | Standing | hamstrings | calves & ankles, balance | Hamstrings & forward folds ×6, Legs & strength ×4, Balance & core ×2 |
| Raised Legs | Core | core | hip flexors | Balance & core ×6, Hips ×4 |
| Reclining Bound Angle | Cool-down | inner thighs | outer hips, chest | Hips ×6, Shoulders & chest ×2 |
| Reclining Hand-to-Big-Toe | Warm-up, Cool-down | hamstrings | calves & ankles | Hamstrings & forward folds ×6, Legs & strength ×4 |
| Reclining Twist | Twist, Cool-down | spine | lower back, glutes, chest | Spine & back ×6, Hamstrings & forward folds ×4, Hips ×2, Shoulders & chest ×2, Legs & strength ×2 |
| Reverse Warrior | Standing | side body | leg strength, quadriceps | Spine & back ×6, Legs & strength ×4 |
| Revolved Chair | Standing | spine | quadriceps, leg strength | Spine & back ×6, Legs & strength ×4 |
| Revolved Head-to-Knee | Seated | side body | hamstrings, shoulders | Spine & back ×6, Hamstrings & forward folds ×4, Shoulders & chest ×2 |
| Revolved Side Angle | Standing | spine | leg strength, balance, hip flexors | Spine & back ×6, Legs & strength ×4, Hips ×2, Balance & core ×2 |
| Revolved Triangle | Standing | hamstrings | spine, balance | Hamstrings & forward folds ×6, Spine & back ×4, Balance & core ×2 |
| Rooster | Core | arms & wrists | core, balance, outer hips | Shoulders & chest ×6, Balance & core ×4, Hips ×2 |
| Seated Forward Bend | Seated | hamstrings | lower back, calves & ankles | Hamstrings & forward folds ×6, Spine & back ×4, Legs & strength ×2 |
| Seated Side Bend | Warm-up | side body | shoulders | Spine & back ×6, Shoulders & chest ×4 |
| Shoulder Pressing Pose | Core | arms & wrists | balance, core, outer hips | Shoulders & chest ×6, Balance & core ×4, Hips ×2 |
| Shoulderstand | Inversion | neck | shoulders, core | Shoulders & chest ×6, Balance & core ×2 |
| Side Plank | Core | core | arms & wrists, side body, balance | Balance & core ×6, Shoulders & chest ×4, Spine & back ×2 |
| Side-Reclining Leg Lift | Core | balance | core, hamstrings, inner thighs | Balance & core ×6, Hips ×2, Hamstrings & forward folds ×2 |
| Sphinx | Backbend | lower back | chest | Spine & back ×6, Hamstrings & forward folds ×6, Shoulders & chest ×4 |
| Staff Pose | Seated | spine | hamstrings, core | Spine & back ×6, Hamstrings & forward folds ×4, Balance & core ×2 |
| Standing Crescent Moon | Standing | side body | shoulders | Spine & back ×6, Shoulders & chest ×4 |
| Standing Eagle | Balance | balance | shoulders, outer hips, upper back | Balance & core ×6, Shoulders & chest ×4, Hips ×2, Spine & back ×2 |
| Standing Forward Bend | Standing | hamstrings | calves & ankles, lower back | Hamstrings & forward folds ×6, Legs & strength ×4, Spine & back ×2 |
| Thread the Needle | Warm-up | shoulders | upper back, neck | Shoulders & chest ×6, Spine & back ×4 |
| Thunderbolt Pose | Seated | feet | calves & ankles, quadriceps | Hamstrings & forward folds ×4, Legs & strength ×4 |
| Tree | Balance | balance | outer hips, leg strength | Balance & core ×6, Hips ×4, Legs & strength ×2 |
| Triangle | Standing | hamstrings | side body, inner thighs, leg strength | Hamstrings & forward folds ×6, Spine & back ×4, Hips ×2, Legs & strength ×2 |
| Upward Salute | Standing | shoulders | side body, upper back | Shoulders & chest ×6, Spine & back ×4 |
| Upward-Facing Dog | Backbend | chest | lower back, arms & wrists, shoulders | Shoulders & chest ×6, Spine & back ×4, Hamstrings & forward folds ×4 |
| Warrior I | Standing | hip flexors | quadriceps, leg strength, chest, shoulders | Hips ×6, Legs & strength ×4, Shoulders & chest ×2 |
| Warrior II | Standing | leg strength | quadriceps, inner thighs, shoulders | Legs & strength ×6, Hips ×2, Shoulders & chest ×2 |
| Warrior III | Balance | balance | leg strength, core, glutes | Balance & core ×6, Legs & strength ×4, Hips ×2 |
| Wheel | Backbend | chest | shoulders, hip flexors, arms & wrists | Shoulders & chest ×6, Hips ×2 |
| Wide-Angle Seated Forward Bend | Seated | inner thighs | hamstrings, lower back | Hips ×6, Hamstrings & forward folds ×4, Spine & back ×2 |
| Wide-Legged Forward Bend | Standing | hamstrings | inner thighs, lower back | Hamstrings & forward folds ×6, Hips ×4, Spine & back ×2 |

### Yin

| Pose | Blocks | Main target | Other targets | Focus weights |
|---|---|---|---|---|
| Ankle Stretch | Opening | calves & ankles | feet, quadriceps | Hamstrings & forward folds ×6 |
| Banana | Twist | side body | outer hips | Spine & back ×6, Hips ×4 |
| Butterfly | Opening, Hips & legs, Forward fold | inner thighs | lower back, spine | Hips ×6, Spine & back ×4, Hamstrings & forward folds ×4 |
| Cat Pulling Its Tail | Twist | quadriceps | spine, hip flexors | Spine & back ×4, Hips ×2 |
| Caterpillar | Forward fold | hamstrings | lower back, spine | Hamstrings & forward folds ×6, Spine & back ×4 |
| Child's Pose | Opening, Forward fold | lower back | outer hips, spine | Spine & back ×6, Hamstrings & forward folds ×6, Hips ×4 |
| Crocodile Rest | Opening, Closing | lower back | — | Spine & back ×6, Hamstrings & forward folds ×6 |
| Dangling | Opening | hamstrings | lower back, neck | Hamstrings & forward folds ×6, Spine & back ×4, Shoulders & chest ×2 |
| Deer | Hips & legs | outer hips | inner thighs | Hips ×6 |
| Dragon | Hips & legs | hip flexors | quadriceps, inner thighs | Hips ×6 |
| Dragon Flying Low | Hips & legs | inner thighs | hip flexors, quadriceps | Hips ×6 |
| Dragonfly | Forward fold, Hips & legs | inner thighs | hamstrings, lower back | Hips ×6, Hamstrings & forward folds ×4, Spine & back ×2 |
| Frog | Hips & legs | inner thighs | outer hips | Hips ×6 |
| Half Butterfly | Forward fold, Hips & legs | hamstrings | lower back | Hamstrings & forward folds ×6, Spine & back ×4 |
| Half Butterfly Side Bend | Twist | side body | lower back, hamstrings | Spine & back ×6, Hamstrings & forward folds ×4 |
| Half Monkey | Forward fold | hamstrings | calves & ankles | Hamstrings & forward folds ×6 |
| Half Saddle | Backbend | quadriceps | hip flexors | Hips ×4 |
| Happy Baby | Closing, Hips & legs | inner thighs | outer hips, lower back | Hips ×6, Spine & back ×2, Hamstrings & forward folds ×2 |
| Legs Up the Wall | Closing | hamstrings | lower back | Hamstrings & forward folds ×6, Spine & back ×4 |
| Melting Heart | Upper body, Backbend | shoulders | chest, upper back | Shoulders & chest ×6, Spine & back ×2 |
| Reclining Butterfly | Opening, Closing | inner thighs | chest | Hips ×6, Shoulders & chest ×4 |
| Reclining Swan (Eye of the Needle) | Hips & legs, Closing | outer hips | glutes | Hips ×6 |
| Reclining Twist | Twist | spine | lower back, chest, glutes | Spine & back ×6, Hamstrings & forward folds ×4, Hips ×2, Shoulders & chest ×2 |
| Saddle | Backbend | quadriceps | hip flexors, lower back, feet | Hips ×4, Spine & back ×2, Hamstrings & forward folds ×2 |
| Seal | Backbend | lower back | chest | Spine & back ×6, Hamstrings & forward folds ×6, Shoulders & chest ×4 |
| Seated Eagle Arms | Upper body | shoulders | upper back | Shoulders & chest ×6, Spine & back ×4 |
| Shoelace | Hips & legs | outer hips | glutes, lower back | Hips ×6, Spine & back ×2, Hamstrings & forward folds ×2 |
| Snail | Forward fold | spine | neck, upper back | Spine & back ×6, Shoulders & chest ×4 |
| Sphinx | Backbend | lower back | chest | Spine & back ×6, Hamstrings & forward folds ×6, Shoulders & chest ×4 |
| Square | Hips & legs | outer hips | glutes | Hips ×6 |
| Squat | Opening, Hips & legs | outer hips | inner thighs, calves & ankles, lower back | Hips ×6, Spine & back ×2, Hamstrings & forward folds ×2 |
| Supported Bridge | Backbend, Closing | lower back | hip flexors | Spine & back ×6, Hamstrings & forward folds ×6, Hips ×4 |
| Supported Fish | Backbend, Upper body | chest | upper back, shoulders | Shoulders & chest ×6, Spine & back ×4 |
| Swan / Sleeping Swan | Hips & legs | outer hips | glutes, hip flexors | Hips ×6 |
| Thread the Needle | Upper body | shoulders | upper back, neck | Shoulders & chest ×6, Spine & back ×4 |
| Toe Squat | Opening | feet | — | — |
| Twisted Roots | Twist | spine | outer hips, lower back | Spine & back ×6, Hips ×4, Hamstrings & forward folds ×2 |
