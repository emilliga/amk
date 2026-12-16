"""App Store product page header for AMK (3840x1646, 21:9, PNG, no alpha).

Apple's spec: art safe area 1646x661 at (1097, 493). The eye and the tagline
stay inside it; the word "world" in other languages fills the auxiliary area
as faint background texture.

Run: python -I make-header.py  (writes amk-header-3840x1646.png and a
preview with the safe area outlined next to this script).
"""
from pathlib import Path
import random

from PIL import Image, ImageDraw, ImageFilter, ImageFont

HERE = Path(__file__).resolve().parent
ICON = HERE.parents[1] / "amk-icon-master.png"
FONTS = Path("C:/Windows/Fonts")

W, H = 3840, 1646
SAFE = (1097, 493, 1097 + 1646, 493 + 661)
BG = (2, 79, 80)  # AMK teal #024F50
WORD = (18, 112, 112)  # faint teal for the background words
WHITE = (255, 255, 255)
MINT = (178, 230, 222)

WORLDS = [
    ("world", "segoeui.ttf"), ("mundo", "segoeui.ttf"), ("monde", "segoeui.ttf"),
    ("Welt", "segoeui.ttf"), ("mondo", "segoeui.ttf"), ("világ", "segoeui.ttf"),
    ("wereld", "segoeui.ttf"), ("svět", "segoeui.ttf"), ("κόσμος", "segoeui.ttf"),
    ("мир", "segoeui.ttf"), ("świat", "segoeui.ttf"), ("dünya", "segoeui.ttf"),
    ("世界", "msyh.ttc"), ("세계", "malgun.ttf"), ("verden", "segoeui.ttf"),
    ("värld", "segoeui.ttf"), ("lume", "segoeui.ttf"), ("svijet", "segoeui.ttf"),
]


def font(name, size):
    return ImageFont.truetype(str(FONTS / name), size)


def eye_mask(height):
    """White eye from the icon master as an alpha mask of the given height."""
    icon = Image.open(ICON).convert("L")
    # The eye is white on teal: keep bright pixels, soften edges.
    mask = icon.point(lambda v: 255 if v > 200 else (0 if v < 140 else (v - 140) * 4))
    mask = mask.crop(mask.getbbox())
    w = round(mask.width * height / mask.height)
    return mask.resize((w, height), Image.LANCZOS)


def background():
    """Glow and faint words, without the eye or any text."""
    img = Image.new("RGB", (W, H), BG)

    # Soft lighter glow behind the safe area.
    glow = Image.new("L", (W, H), 0)
    ImageDraw.Draw(glow).ellipse((900, 250, 2940, 1400), fill=255)
    glow = glow.filter(ImageFilter.GaussianBlur(260))
    img = Image.composite(Image.new("RGB", (W, H), (3, 99, 100)), img, glow)

    # Background words, kept out of the safe area (with margin).
    d = ImageDraw.Draw(img)
    rng = random.Random(7)
    keep_out = (SAFE[0] - 120, SAFE[1] - 160, SAFE[2] + 120, SAFE[3] + 160)
    placed = []
    words = WORLDS * 3
    rng.shuffle(words)
    for text, fname in words:
        for _ in range(200):
            size = rng.choice([90, 110, 130, 160, 190])
            f = font(fname, size)
            l, t, r, b = d.textbbox((0, 0), text, font=f)
            x = rng.randint(40, W - (r - l) - 40)
            y = rng.randint(30, H - (b - t) - 60)
            box = (x - 40, y - 30, x + (r - l) + 40, y + (b - t) + 40)
            overlaps = any(not (box[2] < p[0] or box[0] > p[2] or box[3] < p[1] or box[1] > p[3])
                           for p in placed + [keep_out])
            if not overlaps:
                d.text((x - l, y - t), text, font=f, fill=WORD)
                placed.append(box)
                break
    return img


def main():
    img = background()
    d = ImageDraw.Draw(img)

    # Eye, left part of the safe area; tagline to its right.
    eye = eye_mask(380)
    title = font("segoeuib.ttf", 200)
    tag = font("segoeui.ttf", 96)
    t_w = max(d.textlength("AMK", font=title), d.textlength("One keyboard.", font=tag),
              d.textlength("Your languages.", font=tag))
    gap = 110
    total = eye.width + gap + t_w
    x0 = int((SAFE[0] + SAFE[2] - total) // 2)
    cy = (SAFE[1] + SAFE[3]) // 2
    img.paste(WHITE, (x0, cy - eye.height // 2), eye)
    tx = int(x0 + eye.width + gap)
    d.text((tx, cy - 300), "AMK", font=title, fill=WHITE)
    d.text((tx + 6, cy - 40), "Your languages.", font=tag, fill=MINT)
    d.text((tx + 6, cy + 90), "One keyboard.", font=tag, fill=MINT)

    out = HERE / "amk-header-3840x1646.png"
    img.save(out, optimize=True)

    prev = img.copy()
    ImageDraw.Draw(prev).rectangle(SAFE, outline=(255, 80, 80), width=6)
    prev.resize((W // 3, H // 3), Image.LANCZOS).save(HERE / "preview-safe-area.png")
    print(out, img.size, img.mode)


if __name__ == "__main__":
    main()
