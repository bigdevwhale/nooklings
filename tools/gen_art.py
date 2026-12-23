"""Draws Nooklings' art with the Codex CLI image tool (storybook ink and watercolour, no pixels).

Codex saves images into ~/.codex/generated_images/<session>/; the image of the session named in the run's
output is copied to art/sheets/<id>.png. Already present sheets are skipped. Jobs run 4 at a time; the night
room is an edit of the day room (-i), so it keeps the same layout and runs after it.
tools/cut.py then cuts the sheets into the app's pictures.

    python tools/gen_art.py               # everything missing
    python tools/gen_art.py cat items     # only these
"""
import re
import shutil
import subprocess
import sys
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
OUT = ROOT / "art" / "sheets"
GEN = Path.home() / ".codex" / "generated_images"

HEAD = "Use your image generation tool to create ONE image. Do nothing else (no file copying, no code).\n\n"

STYLE = (
    "Style: a classic picture-book illustration, like a fine old children's book: delicate brown ink line drawing with light hatching, "
    "coloured with soft transparent watercolour washes. Muted, faded, warm palette (rust, ochre, moss green, slate blue, warm grey, cream), "
    "like an old printed storybook, never neon or candy-bright. Drawn by a skilled human illustrator, gentle and believable, "
    "not a cartoon mascot and not a generated picture. "
    "IMPORTANT for cutting out: every figure has a clean continuous ink outline and the watercolour stays strictly inside it; "
    "no paint splashes, no ground shadow, no grass, no paper texture on the background."
)

GRID = (
    "Layout: 3 columns x 2 rows of equal square cells on ONE flat, solid, perfectly uniform pure magenta (#FF00FF) background. "
    "One figure per cell, centred, about 70% of the cell, with clear margin; nothing touches the cell borders. "
    "No text, no letters, no numbers, no grid lines, no frames, nothing else in the picture."
)

# The six lodgers. Frames (left to right, top to bottom) are what the room and the screens use: see tools/cut.py.
PETS = {
    "cat": ("a small plump ginger tabby cat with a cream chest and white paws, soft and round",
            "four legs, one tail, two ears.",
            "curled up into a round bun, tail around the nose, eyes closed",
            "curled up asleep, wrapped in a long rust-red knitted scarf"),
    "dormouse": ("a tiny hazel dormouse: round golden-brown body, cream belly, big dark eyes, small round ears and a fluffy tail",
                 "four tiny legs, one fluffy tail, two round ears.",
                 "curled up into a tight ball with the fluffy tail wrapped around, eyes closed",
                 "curled up asleep, wrapped in a long rust-red knitted scarf"),
    "moth": ("a soft, fluffy little moth: plump cream fuzzy body, feathery tan antennae, four rounded wings in faded cream, pale rose and tan, big kind dark eyes",
             "exactly four wings, two feathery antennae, six tiny legs, no arms.",
             "resting with wings folded down like a little cape, antennae lowered, eyes closed",
             "resting asleep with wings folded, a long rust-red knitted scarf wrapped round its neck"),
    "bullfinch": ("a plump little bullfinch: rosy-red breast, black cap, soft grey back, black wings with a white bar, tiny black beak",
                  "two wings, two thin legs, one beak.",
                  "fluffed up into a round ball, head tucked into the feathers, eyes closed",
                  "fluffed up asleep, wrapped in a long rust-red knitted scarf"),
    "hedgehog": ("a small round hedgehog: brown-and-cream spines, soft pale face, small black nose, tiny paws",
                 "four tiny legs, two small ears, one nose.",
                 "curled up asleep, nose tucked in, eyes closed",
                 "curled up asleep, wrapped in a long rust-red knitted scarf"),
    "raccoon": ("a small young raccoon: soft grey fur, dark mask round the eyes, ringed bushy tail, small clever hands",
                "four legs (two small hands in front), one ringed tail, two ears.",
                "curled up asleep with the ringed tail wrapped round, eyes closed",
                "curled up asleep, wrapped in a long rust-red knitted scarf"),
}


def pet(key):
    desc, anatomy, sleep, cold = PETS[key]
    return HEAD + f"""Image: a character sheet of one little lodger of a cosy room, for a calm app: {desc}.
{STYLE}
{GRID}
Cells, left to right, top to bottom:
1) awake, sitting calmly and contentedly, three-quarter view facing right, eyes open
2) awake, sitting and looking up with curiosity, three-quarter view facing right
3) asleep: {sleep}
4) cold: {cold}, eyes closed, a little sad but safe
5) delighted, just had something tasty: eyes happily squinted, a small smile, sitting, facing right
6) sitting cosily, seen from the side facing LEFT, listening to a story by a warm fire
The SAME character, same size, same colours and markings in every cell. Correct anatomy: {anatomy} Exactly that, never more limbs."""


SCENE = (
    "Style: a classic picture-book illustration: delicate ink line with soft transparent watercolour washes, muted faded warm palette, "
    "calm and quiet, painted by a skilled human illustrator, not a generated picture. "
    "Nothing random added for decoration: no swirls, no sparkles, not every surface decorated."
)

ROOM = HEAD + f"""Image: the whole inside of one small cosy wooden cottage room, portrait 2:3, filling the image edge to edge (no frame, no border), seen straight from the front like a stage set, at a slightly high eye level. It is the main screen of a calm app: little creatures and jars will be drawn into it later, so the places for them are clear and EMPTY.
Layout, exactly:
- Upper left (from 4% to 40% of the width, from 6% to 30% of the height): a window with four square panes in a wooden frame and two short green curtains. EVERY window pane is filled with flat, solid, perfectly uniform pure magenta (#FF00FF) – nothing seen through the glass (the sky is added later). Below the window, a wide empty windowsill.
- Upper middle (from 42% to 70% of the width, from 4% to 34% of the height): a built-in open pantry: a dark wooden cupboard with no doors and THREE long empty wooden shelves, one above another, with nothing at all on them.
- The whole right side (from 72% to 100% of the width, from 16% to 60% of the height): a tall old tiled stove with cream and faded blue tiles, a flat wide EMPTY top ledge, and at the bottom of the stove an arched firebox opening that is dark and EMPTY inside, no fire, no logs inside. A small stack of birch logs on the floor beside the stove.
- Middle left (from 10% to 60% of the width, around 40% to 50% of the height): a small wooden table with a red-and-cream checked tablecloth; on it only a table lamp with a cream fabric shade, switched OFF, standing at the left of the table; the rest of the table is empty.
- Between the table and the stove on the wall: a small pendulum wall clock with a plain round cream face with NO hands and NO numbers.
- The whole lower half (from 52% to 100% of the height): a warm old wooden plank floor, wide, calm and EMPTY, with gentle light and shade.
- Walls: warm faded wallpaper with a very small quiet pattern.
Daylight from the window, soft and calm.
{SCENE}
No animals, no creatures, no people, no jars, no rug, no text, no letters, no signature."""

ROOM_NIGHT = HEAD + f"""Edit the attached picture. Keep EVERYTHING exactly where it is: the same room, the same layout, the same furniture, the same drawing; do not add or move anything.
Change only the light: it is a winter evening. The table lamp is now switched ON and casts a warm golden glow on the table and the wall around it; the rest of the room is in soft deep blue evening shadow, with a warm reddish glow on the floor in front of the stove's firebox (the firebox stays dark and empty inside). The window panes stay flat, solid, perfectly uniform pure magenta (#FF00FF).
{SCENE}"""

ITEMS = ["an oval braided rag rug in faded red, ochre and teal, lying flat on a floor, seen in perspective from above at a low angle (much wider than tall)",
         "a short white candle in a small brass holder, unlit",
         "a small old picture postcard of a snowy village, pinned to a wall with one pin",
         "a sprig of red rowan berries with a few leaves in a small brown clay jug",
         "a single big autumn maple leaf in rust and ochre",
         "a long drooping string of small coloured paper lanterns (much wider than tall)",
         "one grey felt boot (valenok), standing",
         "a round low wicker basket with a soft folded blanket inside",
         "a big white teacup on a saucer, empty",
         "a ball of slate-blue wool yarn",
         "a small knitted cushion in mustard yellow",
         "a red apple"]


def sheet(title, items, cols, rows, extra=""):
    listed = "\n".join(f"{i + 1}) {t}" for i, t in enumerate(items))
    return HEAD + f"""Image: {title}, for a cosy calm app.
{STYLE}
These are plain objects: NO faces, NO eyes, NO mouths, nothing alive about them. {extra}
Layout: {cols} columns x {rows} rows of equal square cells on ONE flat, solid, perfectly uniform pure magenta (#FF00FF) background. One object per cell, centred, about 72% of the cell, with clear margin; nothing touches the cell borders; no text, no letters, no numbers, no grid lines.
Objects in order (left to right, top to bottom):
{listed}"""


JARS = ["a small clear EMPTY glass jar, front view, with a red-and-cream gingham cloth cap tied on with string; the glass is clear and pale, almost colourless, with a soft white highlight on the left",
        "the SAME clear empty glass jar with no cap, open at the top",
        "the same red-and-cream gingham cloth cap alone, tied with string, seen from the front",
        "a small rolled paper note tied with a red thread"]

ICONS = [("settings", "a small brass cog wheel"),
         ("room", "a little wooden cottage with a smoking chimney"),
         ("pantry", "a small glass jar with a gingham cloth cap, glowing softly amber inside"),
         ("lodgers", "an oval wooden picture frame with a little cat portrait in it"),
         ("sound", "an old brass ear trumpet"),
         ("light", "an old wooden box camera"),
         ("quiet", "a single soft grey feather"),
         ("walk", "a pair of small brown walking boots"),
         ("memo", "a folded paper note with a small pencil"),
         ("brew", "a small copper jam pot with a wooden spoon"),
         ("gallery", "a small stack of old photographs"),
         ("bin", "a small wicker waste basket")]

# drawn later, one to a picture: the video catch (#4)
ICONS2 = [("video", "a small old cine film camera with two round film reels on top and one short lens, seen from the side")]

TEXTURES = HEAD + f"""Image: a seamless calm background texture for a cosy app, square 1:1, filling the whole image edge to edge: dark old painted wooden boards in deep evening blue-grey, vertical planks with soft grain and a few quiet knots, in ink and watercolour, low contrast, very calm; nothing on it.
{SCENE} No objects, no text."""

PARTS = HEAD + f"""Image: two separate parts for a cosy app, on ONE flat, solid, perfectly uniform pure magenta (#FF00FF) background, nothing touching the image edges.
{STYLE}
These are plain objects: NO faces, NO eyes.
Top half: one long straight wooden shelf plank seen exactly from the front, from 5% to 95% of the image width and about 6% of the image height tall, warm brown wood with soft grain and two small iron brackets underneath.
Bottom half: one empty oval wooden picture frame, carved and gilded softly, front view, about 45% of the image width; the inside of the frame is the same flat pure magenta (#FF00FF).
No text, nothing else."""

ICON = HEAD + """Image: an app icon, square 1:1, the picture fills the whole square edge to edge (no border, no rounded corners, no text, no letters).
Subject in a picture-book style (ink line and soft muted watercolour): a small glass jar with a red-and-cream gingham cloth cap, glowing with a warm amber light inside, and a small plump ginger cat curled up asleep against it; both centred and fitting inside the middle 62% of the square, big clear shapes that read at a small size.
Background: a flat deep evening blue with a very soft warm glow around the jar.
Correct anatomy: the cat has four legs, one tail, two ears. No sparkles, no rays, nothing else in the picture."""

JOBS = {k: pet(k) for k in PETS}
JOBS["room_day"] = ROOM
JOBS["items"] = sheet("a sheet of twelve small cosy household things", ITEMS, 4, 3)
JOBS["jars"] = sheet("a sheet of four parts of a homemade jar", JARS, 2, 2)
JOBS["icons"] = sheet("a sheet of small interface icons painted like tiny spot illustrations in an old storybook: bold, simple, instantly readable at 32 pixels, "
                      "big clear silhouette, strong dark-brown ink outline, flat soft watercolour fill, very little inner detail, no background, no shadow",
                      [t for _, t in ICONS], 4, 3)
for _n, _t in ICONS2:
    JOBS[f"icon_{_n}"] = HEAD + f"""Image: one small interface icon painted like a tiny spot illustration in an old storybook: {_t}. Bold, simple, instantly readable at 32 pixels: big clear silhouette, strong dark-brown ink outline, flat soft watercolour fill in muted ochre and brown, very little inner detail.
{STYLE}
It is a plain object: NO face, NO eyes, nothing alive about it. Square 1:1, the object centred, about 70% of the image, on ONE flat, solid, perfectly uniform pure magenta (#FF00FF) background; nothing else, no shadow, no text."""
JOBS["planks"] = TEXTURES
JOBS["parts"] = PARTS
JOBS["icon"] = ICON
JOBS["rug"] = HEAD + f"""Image: landscape 3:2. One oval braided rag rug in faded red, ochre, cream and slate teal, lying flat on a floor, seen from the front at a low angle so it looks like a wide flat oval (about three times wider than tall), filling 90% of the image width, centred.
{STYLE}
It is a plain object: no faces, no eyes. ONE flat, solid, perfectly uniform pure magenta (#FF00FF) background around it; nothing else, no floor, no shadow, no text."""
EDITS = {"room_night": ("room_day", ROOM_NIGHT)}


def image_of(output):
    m = re.search(r"session id:\s*([0-9a-f-]+)", output)
    if not m:
        return None
    pngs = sorted((GEN / m.group(1)).glob("*.png"), key=lambda p: p.stat().st_mtime)
    return pngs[-1] if pngs else None


def run(name):
    dst = OUT / f"{name}.png"
    if dst.exists():
        print("skip", name, flush=True)
        return
    if name in EDITS:
        src, prompt = EDITS[name]
        ref = ["-i", str(OUT / f"{src}.png")]
    else:
        prompt, ref = JOBS[name], []
    cmd = [shutil.which("codex.cmd") or shutil.which("codex") or "codex", "exec", "--skip-git-repo-check", "--sandbox", "read-only", *ref, "-"]
    r = None
    for _ in range(2):
        r = subprocess.run(cmd, input=prompt, text=True, encoding="utf-8", errors="replace", capture_output=True, cwd=str(ROOT))
        p = image_of((r.stdout or "") + (r.stderr or ""))
        if p is not None:
            shutil.copy(p, dst)
            print("ok", name, flush=True)
            return
    print("FAIL", name, (r.stdout or "")[-300:], (r.stderr or "")[-300:], flush=True)


def main():
    OUT.mkdir(parents=True, exist_ok=True)
    want = sys.argv[1:]
    names = [k for k in JOBS if not want or k in want]
    with ThreadPoolExecutor(4) as ex:
        list(ex.map(run, names))
    for k, (src, _) in EDITS.items():
        if (not want or k in want) and (OUT / f"{src}.png").exists():
            run(k)


if __name__ == "__main__":
    main()
