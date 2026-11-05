# Pose photos

Where the photos come from, how they were chosen, the licences, and how to
add or replace one. Described as implemented in v0.1.0.

## What is bundled

`app/src/main/assets/images/` holds 99 JPEGs (about 4.2 MB): 91 poses, the
seven distinct Sun Salutation positions (`sun_1` … `sun_7`) and `savasana`.
Each is at most 720 px on its long side, quality 82, with near-white margins
trimmed. File names are pose ids, so a pose shows a photo simply when
`<id>.jpg` exists; the 15 poses without one show a placeholder icon (list in
BACKLOG, Features 2).

`app/src/main/assets/credits.json` maps each image id to the Commons file
name, author, licence, source page and an optional note. The pose screen
shows the credit under the photo (tapping it opens the source page); the
About screen lists them all. Eight credits carry a note because the photo
shows a variation rather than the exact pose: Half Pigeon (the Yin Swan
photo), Side Plank (top leg lifted), Dragon (arms raised), Legs Up the Wall
in both styles (no wall), Supported Bridge (no block), Supported Fish (no
support), High Lunge (hands on the floor).

## Sources and licences

All from Wikimedia Commons:

| Licence | Photos |
|---|---|
| CC BY-SA 3.0 | 52 |
| CC BY 3.0 | 16 |
| CC BY-SA 4.0 | 14 |
| CC BY 2.0 | 10 |
| CC BY 4.0 | 3 |
| CC0 | 2 |
| CC BY-SA 2.0, public domain | 1 each |

CC BY and BY-SA require credit to the author and a link to the licence or
source, which the About and pose screens provide. BY-SA's share-alike
applies to adapted images; resizing and trimming margins is the only change
made.

Most photos come from three consistent series, preferred where they had the
pose:

- **Joseph Renger** (31): a man in white in a warm wooden studio, including
  the whole Sun Salutation, savasana and many classical poses. The first
  choice for consistency.
- **Kennguru** (12): the "Yoga-Asana Nina-Mel" studio series used across
  Wikipedia's asana articles: a woman in red on a white background.
- **Christy Collins** (9): black-and-white Yin photos (Sphinx, Swan, Saddle,
  Caterpillar, Shoelace, Square, Happy Baby).

The rest are individual photos; their styles vary.

## How they were chosen

1. The image of each pose in Wikipedia's "List of asanas" table, the files in
   Commons' per-asana categories (`Category:Asanas by name`), the uploads of
   the series authors above, and a few searches gave up to six candidates per
   pose.
2. Candidates were reviewed on contact sheets and picked by hand: correct
   pose, clear shape, consistent series first.
3. `tools/image_selection.json` records the choice (pose id → Commons file
   name, optional `note`, optional `mirror`).
4. `tools/fetch_images.py tools/image_selection.json app/src/main/assets`
   downloads each file at Commons' standard 960 px thumbnail width, trims
   near-white margins, resizes to 720 px and writes the JPEG and its credit.
   It is resumable: images already present are kept and their credits
   refreshed. It needs Pillow (`pip install pillow` in a virtualenv).

A second round (November 2026) searched Commons by English and Sanskrit
name for each of the 21 poses then missing, listed the per-asana categories
that could hold them and the uploads of the three series authors, and tried
Openverse. It added six photos (Knees to Chest, Standing Crescent Moon, High
Lunge, Raised Legs, Marichi's Twist, Yin Eagle Arms). For the other 15,
Commons has nothing usable: Half Split only as full splits, Frog only as
Bhekasana (a different, prone pose), Half Saddle only as full Supta Virasana,
and no hits at all for most Yin names (Banana, Cat Pulling Its Tail, Twisted
Roots, Toe Squat, Deer). Openverse returned almost nothing for these
queries and timed out on many. Those poses need another source (BACKLOG,
Features 2).

Wikipedia's list has an odd image here and there (Setu Bandha's is a
historical manuscript drawing), so don't take its images on trust.

## Wikimedia's rate limits

Wikimedia throttles clients hard, and the dev machine has been throttled
for long stretches:

- The search API (`list=search`) refuses with `cirrussearch-too-busy-error`
  or HTTP 429 after a few dozen queries; category listings and
  `prop=imageinfo` were far more tolerant.
- Thumbnails at non-standard widths are rendered on demand and throttled
  harder; stick to widths Wikimedia pre-renders (250 and 960 px worked; a
  200 px request triggered the long penalty).
- After a burst, HTTP 429 comes with `Retry-After: 600`, and then only about
  a dozen downloads get through per ten minutes. Downloading the 93 photos
  took over an hour that way.

So: requests one at a time with a pause between them (the tools wait 1–3 s),
honour `Retry-After`, keep progress on disk so a run can resume, and never
retry in a tight loop. Identify the client in the User-Agent (the tools send
`SadhanaYogaApp/0.1 (personal non-commercial project)`); don't disguise it
as a browser.

## Adding or replacing a photo

1. Find a freely licensed photo (Commons, or Openverse for other CC
   sources) that shows the pose clearly, ideally from one of the series
   above.
2. Add or change the pose's entry in `tools/image_selection.json`; add a
   `note` if it shows a variation.
3. For a replacement, delete the old `assets/images/<id>.jpg` first (the
   script keeps existing files).
4. Run `tools/fetch_images.py`, look at the result, and check the pose and
   About screens on the emulator.
5. A photo from elsewhere than Commons needs its credit added to
   `credits.json` by hand, with the same fields.
