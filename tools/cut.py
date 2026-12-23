"""Cuts the Codex sheets in art/sheets into Nooklings' pictures (res/drawable-nodpi).

    python tools/cut.py            # everything
    python tools/cut.py cat room   # only these sheets

Lodgers (3x2): pet_<name>_<0..5> – awake, looking up, asleep, cold in a scarf, delighted, listening (facing left).
Room: room_day, room_night with the window panes cut out (the sky is drawn behind them); the window, firebox and
clock are found again in the picture and written to art/room.json for ui/art/RoomScene.kt.
Things (4x3): item_<0..11>. Jars (2x2): jar_0..3. Icons (4x3): ic_<name>. Wood: bg_planks, plank, frame.
The launcher icon goes to drawable-nodpi/ic_launcher_art.webp and docs/logo.png.
"""
import json
import sys
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw
from scipy import ndimage

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT / "tools"))
SHEETS = ROOT / "art" / "sheets"
OUT = ROOT / "app" / "src" / "main" / "res" / "drawable-nodpi"
MAX = 360
PETS = ["cat", "dormouse", "moth", "bullfinch", "hedgehog", "raccoon"]


def dist(arr):
    """How far each pixel is from pure magenta (0 = exactly #FF00FF)."""
    r, g, b = arr[..., 0].astype(float), arr[..., 1].astype(float), arr[..., 2].astype(float)
    return np.sqrt((255 - r) ** 2 + g ** 2 + (255 - b) ** 2)


def key(im, flood=True):
    arr = np.array(im.convert("RGBA"))
    d = dist(arr)
    near = d < 100          # could be background (tighter than Inkling's: lavender and pink fur sit near magenta)
    if flood:
        lab, _ = ndimage.label(near)
        edge = set(np.unique(np.concatenate([lab[0], lab[-1], lab[:, 0], lab[:, -1]]))) - {0}
        bg = np.isin(lab, list(edge))
        # background shut inside a shape (between an arm and a bag): pure magenta patches of some size
        lab2, n2 = ndimage.label(d < 32)
        if n2:
            sizes = ndimage.sum(np.ones_like(lab2), lab2, range(n2 + 1))
            holes = np.isin(lab2, [k for k in range(1, n2 + 1) if sizes[k] >= 25])
            bg = bg | ndimage.binary_dilation(holes, iterations=2) & near
    else:
        bg = d < 110
    alpha = arr[..., 3].astype(float)
    alpha[bg & (d < 65)] = 0
    fringe = bg & (d >= 65)
    # pull the pink out of the fringe and fade it
    k = np.clip((100 - d) / 35, 0, 1)
    for c in (0, 2):
        ch = arr[..., c].astype(float)
        arr[..., c] = np.where(fringe, ch - (ch - arr[..., 1]) * k, ch).astype(np.uint8)
    alpha = np.where(fringe, alpha * (1 - k), alpha)
    # pixels next to the cut-out that still look pink lose their tint too
    grown = ndimage.binary_dilation(alpha == 0, iterations=1) & (alpha > 0) & (d < 120)
    for c in (0, 2):
        ch = arr[..., c].astype(float)
        arr[..., c] = np.where(grown, np.minimum(ch, arr[..., 1] + 40), ch).astype(np.uint8)
    # watercolour edges keep a pink cast: within a few pixels of the cut, pull magenta-ish pixels to grey and fade them
    arr[..., 3] = alpha.astype(np.uint8)
    r, g, b = (arr[..., i].astype(float) for i in range(3))
    m = np.minimum(r, b) - g
    band = ndimage.binary_dilation(arr[..., 3] < 20, iterations=6) & (arr[..., 3] > 0)
    # near the cut any pink cast goes; inside a figure only strong magenta (lilac fur and rosy cheeks stay)
    pink = (band & (m > 18)) | ((arr[..., 3] > 0) & (m > 48))
    k = np.clip((m - 18) / 70, 0, 1)
    for c, ch in ((0, r), (2, b)):
        arr[..., c] = np.where(pink, ch - (ch - g) * np.maximum(k, 0.6), ch).astype(np.uint8)
    a = arr[..., 3].astype(float)
    arr[..., 3] = np.where(pink, a * (1 - 0.85 * k), a).astype(np.uint8)
    # bits of pure background shut inside a figure (a lens, a gap under an arm)
    left = (r > 190) & (b > 190) & (g < 100)
    arr[..., 3] = np.where(left, 0, arr[..., 3]).astype(np.uint8)
    return Image.fromarray(arr)


def border_clean(cell):
    """Drops bits of the neighbouring cells: anything opaque that touches the cell's edge."""
    import numpy as np
    from scipy import ndimage
    arr = np.array(cell)
    lab, n = ndimage.label(arr[:, :, 3] > 30)
    edge = set(np.unique(np.concatenate([lab[0], lab[-1], lab[:, 0], lab[:, -1]]))) - {0}
    sizes = ndimage.sum(np.ones_like(lab), lab, range(n + 1))
    big = max(range(1, n + 1), key=lambda k: sizes[k]) if n else 0
    for k in edge:
        if k != big:
            arr[lab == k, 3] = 0
    return Image.fromarray(arr)


def frames(sheet, cols, rows):
    im = key(Image.open(sheet))
    w, h = im.size
    cw, ch = w / cols, h / rows
    out = []
    for j in range(rows):
        for i in range(cols):
            cell = border_clean(im.crop((int(i * cw), int(j * ch), int((i + 1) * cw), int((j + 1) * ch))))
            box = cell.getchannel("A").point(lambda v: 255 if v > 30 else 0).getbbox()
            cell = cell.crop(box) if box else cell
            s = MAX / max(cell.size)
            if s < 1:
                cell = cell.resize((max(1, round(cell.width * s)), max(1, round(cell.height * s))), Image.LANCZOS)
            out.append(cell)
    return out


def save(im, name, q=90):
    im.save(OUT / f"{name}.webp", "WEBP", quality=q, method=6)


def clear_glass(im):
    """Glass keeps a pink cast from the magenta seen through it: magenta-ish pixels go neutral."""
    arr = np.array(im).astype(int)
    r, g, b = arr[..., 0], arr[..., 1], arr[..., 2]
    pink = (r > g + 6) & (b > g + 6)
    n = np.minimum(r, b)
    v = (g + (n - g) * 0.25).clip(0, 255)
    for c in (0, 2):
        arr[..., c] = np.where(pink, v + (arr[..., c] - n) * 0.3, arr[..., c])
    return Image.fromarray(arr.clip(0, 255).astype(np.uint8))


def grid(name, cols, rows, names, size, want):
    f = SHEETS / f"{name}.png"
    if not f.exists() or (want and name not in want):
        return
    for n, fr in zip(names, frames(f, cols, rows)):
        if name == "jars":
            fr = clear_glass(fr)
        fr.thumbnail((size, size), Image.LANCZOS)
        save(fr, n)
    print(name)


def room(want):
    info = {}
    for v in ("day", "night"):
        f = SHEETS / f"room_{v}.png"
        if not f.exists() or (want and "room" not in want):
            continue
        im = Image.open(f).convert("RGBA")
        arr = np.array(im)
        d = dist(arr)
        pane = d < 120
        # only the window: big magenta patches, the panes
        lab, n = ndimage.label(pane)
        sizes = ndimage.sum(np.ones_like(lab), lab, range(n + 1))
        keep = [k for k in range(1, n + 1) if sizes[k] > arr.shape[0] * arr.shape[1] * .002]
        m = np.isin(lab, keep)
        m = ndimage.binary_dilation(m, iterations=2) & (d < 170)
        arr[..., 3] = np.where(m, 0, 255).astype(np.uint8)
        ys, xs = np.nonzero(m)
        if len(xs):
            info["window"] = [xs.min() / arr.shape[1], ys.min() / arr.shape[0], (xs.max() + 1) / arr.shape[1], (ys.max() + 1) / arr.shape[0]]
        out = Image.fromarray(arr)
        out = out.resize((1024, round(1024 * out.height / out.width)), Image.LANCZOS)
        save(out, f"room_{v}", 86)
        print("room", v, info.get("window"))
    if info:
        p = ROOT / "art" / "room.json"
        old = json.loads(p.read_text()) if p.exists() else {}
        old.update(info)
        p.write_text(json.dumps(old, indent=1))


def wood(want):
    f = SHEETS / "planks.png"
    if f.exists() and (not want or "planks" in want):
        g = Image.open(f).convert("RGB").resize((512, 512), Image.LANCZOS)
        save(g, "bg_planks", 82)
        print("planks")
    f = SHEETS / "parts.png"
    if f.exists() and (not want or "parts" in want):
        im = key(Image.open(f))
        w, h = im.size
        for name, box in (("plank", (0, 0, w, h // 2)), ("frame", (0, h // 2, w, h))):
            part = border_clean(im.crop(box))
            bb = part.getchannel("A").point(lambda v: 255 if v > 30 else 0).getbbox()
            part = part.crop(bb)
            part.thumbnail((900, 900), Image.LANCZOS)
            save(part, name)
        print("parts")


def icon(want):
    f = SHEETS / "icon.png"
    if not f.exists() or (want and "icon" not in want):
        return
    g = Image.open(f).convert("RGB").resize((432, 432), Image.LANCZOS)
    g.save(OUT / "ic_launcher_art.webp", "WEBP", quality=92)
    logo = Image.new("RGBA", (512, 512), (0, 0, 0, 0))
    m = Image.new("L", (512, 512), 0)
    ImageDraw.Draw(m).rounded_rectangle((0, 0, 511, 511), 112, fill=255)
    logo.paste(Image.open(f).convert("RGB").resize((512, 512), Image.LANCZOS), (0, 0), m)
    (ROOT / "docs").mkdir(exist_ok=True)
    logo.save(ROOT / "docs" / "logo.png")
    print("icon")


def main():
    OUT.mkdir(parents=True, exist_ok=True)
    want = set(sys.argv[1:])
    for p in PETS:
        f = SHEETS / f"{p}.png"
        if want and p not in want:
            continue
        if not f.exists():
            print("missing", p)
            continue
        for n, fr in enumerate(frames(f, 3, 2)):
            save(fr, f"pet_{p}_{n}")
        print("pet", p)
    room(want)
    grid("items", 4, 3, [f"item_{i}" for i in range(12)], 420, want)
    grid("jars", 2, 2, [f"jar_{i}" for i in range(4)], 300, want)
    from gen_art import ICONS, ICONS2
    grid("icons", 4, 3, [f"ic_{n}" for n, _ in ICONS], 160, want)
    for n, _ in ICONS2:
        grid(f"icon_{n}", 1, 1, [f"ic_{n}"], 160, want)
    wood(want)
    icon(want)
    f = SHEETS / "rug.png"
    if f.exists() and (not want or "rug" in want):
        r = frames(f, 1, 1)[0] if False else key(Image.open(f))
        bb = r.getchannel("A").point(lambda v: 255 if v > 30 else 0).getbbox()
        r = r.crop(bb)
        r.thumbnail((1000, 1000), Image.LANCZOS)
        save(r, "item_0")
        print("rug", r.size)


if __name__ == "__main__":
    main()
