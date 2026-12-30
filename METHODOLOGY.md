# How Sadhana builds a practice

Sadhana builds short home asana practices using its own Hatha and Yin templates. The books below inform the pose instructions and teaching principles. Sadhana chooses the block order, preparation and recovery pairings, timer settings and variety weights. Different teaching traditions use different orders.

## Practising without a mat or a sequence

Choose **No Mat** in Hatha for standing poses and balances. The sequence opens with a gentle standing movement or Mountain when available. Some balances and folds involve reaching down to the floor. Sun Salutations are omitted. You can end with a seated meditation, including on a chair, or finish after the last pose. The same standing restriction applies when you add or replace a pose.

Choose **Free** to set a timer and decide your own sequence. Free practice counts towards your streak and leaves the recent guided poses used for variety unchanged.

## Sources

| Source | Used for |
|---|---|
| B.K.S. Iyengar, *Light on Yoga* (1966) | Pose descriptions and cautions; Headstand before Shoulderstand, Plough after it; right side first |
| Swami Satyananda Saraswati, *Asana Pranayama Mudra Bandha* (Bihar School of Yoga, 1969; 4th ed. 2008) | Counterposes; Crocodile as a rest after prone backbends; the 12-position Sun Salutation with its breathing |
| Mark Stephens, *Yoga Sequencing* (2012) | The arc of a Hatha class; grouping poses by family to keep transitions natural |
| Leslie Kaminoff & Amy Matthews, *Yoga Anatomy* (2nd ed. 2012) | Target areas of each pose |
| Paul Grilley, *Yin Yoga: Principles and Practice* (2002/2012) | Yin principles: find an appropriate edge, be still, hold for time; target areas (hips, pelvis, lower spine) |
| Bernie Clark, *The Complete Guide to Yin Yoga* (2nd ed. 2019) | Yin pose list, hold times (3–5 minutes, less for beginners), rebound between poses, Toe Squat then Ankle Stretch, counterposes for deep backbends |
| Sarah Powers, *Insight Yoga* (2008) | Yin variants of yang poses |
| Ministry of Ayush, [Common Yoga Protocol](https://yoga.ayush.gov.in/uploads/assets/cyp/CYP_Book_English_2026.pdf) | Shashankasana (arms-forward Hare Pose), Thunderbolt and Half Camel |
| Bernie Clark, *YinSights* ([Dragon](https://yinyoga.com/yinsights/dragon/), [Half Butterfly](https://yinyoga.com/yinsights/half-butterfly/)) | Dragon Flying Low and the side bend in Half Butterfly |

For example, the Bihar manual describes simpler backbends before Bow and earlier experience before Wheel. Sadhana turns this teaching into the short preparation rules below. Its choice of where to put inversions is also specific to this app. Sivananda’s published sequence opens its twelve main postures with Headstand and Shoulderstand. [Bihar manual, Bow](https://www.znakovi-vremena.net/en/Swami-Satyananda-Saraswati---Asana-Pranayama-Mudra-Bandha.pdf#page=218) · [Sivananda’s sequence](https://sivananda.org/teachings/12-basic-asanas/)

The library distinguishes [Kneeling Pigeon](https://iyengarbks.yoga/pose/kapotasana)
from [One-Legged King Pigeon](https://iyengarbks.yoga/pose/eka-pada-rajakapotasana-i).
The former starts on both knees. The latter has one leg folded in front
and the other reaching back. Half Pigeon keeps the back leg extended.

## Hatha

A Hatha practice runs through these blocks in order. Each pose belongs to one or more blocks (`roles` in `core/.../HathaLibrary.kt`).

1. **Warm-up**: centring, gentle spinal movement (Easy Pose, Cat-Cow, Child's Pose, Down Dog). When this block is present, the generator favours a quiet first pose and uses another warm-up if all the quiet choices are unavailable.
2. *(optional)* **Sun Salutations**: Adapted from Satyananda’s 12 positions. Step the right leg back and bring the left foot forward in the first half. Reverse in the second half. The app sets a movement pace. Follow a comfortable breath and pause when needed.
3. **Standing** poses, in a natural order: Mountain and Chair, the Warriors, Side Angle, Triangle, Pyramid, wide-legged folds, squats.
4. **Balance**.
5. **Core**.
6. **Backbends**, usually prone first, then kneeling, then supine. Linked poses stay together in the order below.
7. **Seated** postures, forward bends and hip openers.
8. **Twists**, placed late in this template.
9. **Inversions**.
10. **Cool-down**, lying on the back.
11. **Savasana**.

Sadhana reserves a preparation immediately before each of these backbends.
The pairings are choices for the app and assume you already know the pose.
When the full group cannot fit, the generator chooses another pose.

| Backbend | Preparation |
|---|---|
| Bow | Cobra or Locust |
| Wheel, One-Legged Wheel | Bridge |
| One-Legged King Pigeon | Half Pigeon |
| Kneeling Pigeon | Low Lunge |

**Individual opt-in.** Open a pose in the library and turn on **Include in
practices** once you have learned it. Difficulty and blocks still apply.
Each of these poses has a separate switch.

- Headstand, Shoulderstand, Plough, Hand-Supported Inversion and Yin Snail
- Dancer with Overhead Grip, Shoulder Pressing Pose and Rooster
- Bound Revolved Side Angle and Noose Pose
- One-Legged Wheel, Kneeling Pigeon and One-Legged King Pigeon

Sadhana enforces its chosen counterposes: a pose that needs one is always followed directly by it.

| Pose | Followed by |
|---|---|
| Bow | Child's Pose or Crocodile |
| Camel, Half Camel | Child's Pose |
| Upward-Facing Dog | Child's Pose or Downward Dog |
| Wheel, One-Legged Wheel | Knees to Chest |
| Kneeling Pigeon, One-Legged King Pigeon | Child's Pose |
| Hand-Supported Inversion | Fish |
| Headstand | Child's Pose |
| Shoulderstand | Fish, or Plough then Fish |
| Plough | Fish |

## Yin

1. **Opening**: a gentle pose (Child's Pose, Butterfly, Reclining Butterfly), or Toe Squat followed by Ankle Stretch.
2. **Hips and legs**: the main target area of Yin.
3. **Backbend** (spinal extension): Sphinx, Seal, Saddle, Supported Bridge. Seal and Saddle are followed by Child's Pose.
4. **Forward fold** (spinal flexion): Caterpillar, Dragonfly, Snail. Snail is followed by a supine pose.
5. **Upper body**, mainly when you choose the shoulders focus.
6. **Twist** or side bend.
7. **Closing**: a passive pose, such as Reclining Butterfly or Crocodile Rest.
8. **Savasana**.

Within a block, Yin poses move from standing to seated, kneeling, prone and finally supine, so you sink gradually towards the floor. Use a sustainable depth and come out slowly, even before the timer sounds. The optional rest between poses gives time to notice the effects (the rebound). In Settings, Timing, you can choose to start the second Yin side yourself with Resume.

Clark suggests choosing hold time according to the person, pose and sensations that day. The countdown gives a planned duration, and you can leave early. [Holding for time](https://yinyoga.com/yinsights/holding-for-time/)

**Digestion** is a Yin focus. Short practices give priority to a twist and a backbend. Longer ones make room for folds, hip poses and a quiet close. The generator favours poses such as Reclining Twist, Sphinx, Supported Bridge and Child’s Pose, drawn from Janice Quirt’s digestion practice and Nancy Nelson’s stomach-meridian sequence. The pose choices and their weights are Sadhana’s adaptation. [Quirt’s sequence](https://yogainternational.com/article/view/yin-yoga-for-digestion/) · [Nelson’s sequence](https://www.nancynelsonyoga.com/blog/2018/04/17/yin-yoga-video-written-sequence-for-the-stomach-meridian)

## Length, focus and variety

- **Number of poses** counts each hold. Mountain counts as one and Triangle counts as two, right then left. With ten selected, four poses held once and three held on both sides fill the practice. Sun Salutations and the closing time are separate. Hold lengths, rests and side changes still affect total time.
- **Choosing poses** starts with the most important blocks for the chosen focus. The generator draws whole groups, counting each side of every preparation, main pose and counterpose. It shares any remaining places among blocks at random, favouring those with fewer poses. A restricted library can give a shorter practice. For example, if only two-sided poses are available, a request for five gives four holds.
- **Hold time scale** multiplies every pose's base hold. Hatha holds round to 5 seconds (minimum 10), Yin holds to 15 seconds (minimum 30). Bilateral poses are held for that time on each side.
- **Focus** tilts both the block sizes and the choice of poses within a block: a pose whose main target matches the focus is six times as likely to be picked. *Gentle* also caps difficulty at beginner and reduces the chance of standing and strength poses. *Surprise me* picks a focus at random, excluding No Mat.
- **Variety**: the selection weights for poses from your last three guided practices of the same style are multiplied by 0.12, 0.35 and 0.65, most recent first. A star multiplies a pose's weight by 1.8. Blocked poses never appear.
- **Swap** keeps the count the same. It prefers a pose from the same block and gives more weight to similar targets and body positions. If that block has no alternatives, another pose must share at least two targets. A required counterpose can only be swapped for another valid counterpose.
- **Zero poses** lets you practise Savasana alone in either style. In Hatha you can also do one or more Sun Salutation rounds, with or without Savasana. Get-ready time alone cannot make a practice.
- **Add pose** in the preview fills a missing part of the chosen focus first. Otherwise it favours blocks with room to grow according to the usual weights. Each tap inserts one independent pose in sequence, adding one or two holds. All existing poses stay in order and linked groups stay together. Warm-ups stay before Sun Salutations.
- **Remove** keeps required preparations, peak poses and counterposes together. The preview names the linked poses and asks before removing them together.
- **Choose a replacement** in the preview to see similar poses from the same part of the practice. The picker compares the first two targets of each pose and looks for one in common. If it finds none, it checks all targets within that part of the practice. **Show all eligible poses** lets you choose from other parts too. Your difficulty, blocked poses, opt-ins, length limit and required preparations and recoveries still apply. The picker marks choices that change the pose count.
- **Move or copy a pose** from the pose library to make it available in the other style. It appears under Transfers and keeps the original instructions and timing by default. You can set a custom base hold for the transferred entry. The practice style's hold scale still applies, and a custom hold uses that style's rounding and minimum. If the pose needs a counterpose, that counterpose must be available in the same style.

## Changing the rules

- Poses: `core/src/main/kotlin/sadhana/core/library/HathaLibrary.kt` and `YinLibrary.kt`.
- Block order, skeletons, weights and caps: `core/src/main/kotlin/sadhana/core/plan/Templates.kt`.
- Run `./gradlew :core:test` to check every generated plan still respects the rules, and `./gradlew :core:samples` to print example practices.
