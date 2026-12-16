"""Localized App Store headers (3840x1646 PNG, RGB) from listings.json taglines.

The background and eye come from make-header.py. The text is laid out by
Microsoft Edge (headless), because Pillow here has no complex-script shaping
(Hindi). The tagline shrinks to fit Apple's art safe area (1646x661 at 1097, 493).

Run: python -I render-locale-headers.py [locale ...]
Writes locales/amk-header-<locale>.png and a contact sheet, locales/sheet.png.
"""
import base64
import importlib.util
import io
import json
import subprocess
import sys
import tempfile
from pathlib import Path

from PIL import Image

HERE = Path(__file__).resolve().parent
EDGE = Path(r"C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe")
spec = importlib.util.spec_from_file_location("make_header", HERE / "make-header.py")
mh = importlib.util.module_from_spec(spec)
spec.loader.exec_module(mh)

FONTS = {
    "zh-Hans": "'Microsoft YaHei UI', 'Microsoft YaHei'",
    "zh-Hant": "'Microsoft JhengHei UI', 'Microsoft JhengHei'",
    "ja": "'Yu Gothic UI', 'Yu Gothic', 'Meiryo'",
    "hi": "'Nirmala UI'",
}
LANG = {"zh-Hans": "zh-CN", "zh-Hant": "zh-TW"}


def data_url(img):
    buf = io.BytesIO()
    img.save(buf, "PNG")
    return "data:image/png;base64," + base64.b64encode(buf.getvalue()).decode()


def page(bg_url, eye_url, eye_w, eye_h, loc, lines):
    x0, y0, x1, y1 = mh.SAFE
    family = FONTS.get(loc, "'Segoe UI'")
    return f"""<!DOCTYPE html><html lang="{LANG.get(loc, loc)}"><head><meta charset="utf-8"><style>
html,body{{margin:0;width:{mh.W}px;height:{mh.H}px;overflow:hidden;background:#024f50}}
#bg{{position:absolute;left:0;top:0}}
#safe{{position:absolute;left:{x0}px;top:{y0}px;width:{x1 - x0}px;height:{y1 - y0}px;
display:flex;align-items:center;justify-content:center;gap:110px}}
#eye{{width:{eye_w}px;height:{eye_h}px;flex:none}}
#text{{color:#fff;font-family:'Segoe UI';white-space:nowrap}}
#title{{font-weight:700;font-size:200px;line-height:1.05}}
.tag{{font-family:{family},'Segoe UI';font-size:96px;line-height:1.3;color:#b2e6de;margin-left:6px}}
</style></head><body>
<img id="bg" src="{bg_url}"><div id="safe"><img id="eye" src="{eye_url}">
<div id="text"><div id="title">AMK</div><div class="tag">{lines[0]}</div><div class="tag">{lines[1]}</div></div></div>
<script>
const safe=document.getElementById('safe'), text=document.getElementById('text'), eye=document.getElementById('eye');
let s=1;
function fits(){{const r=text.getBoundingClientRect(),q=safe.getBoundingClientRect();return r.right<=q.right-4&&r.left>=q.left+4&&r.height<=q.height-8;}}
while(!fits()&&s>0.4){{s-=0.02;document.querySelectorAll('.tag').forEach(t=>t.style.fontSize=(96*s)+'px');
 document.getElementById('title').style.fontSize=(200*Math.max(s,0.75))+'px';
 eye.style.width=({eye_w}*Math.max(s,0.75))+'px';eye.style.height=({eye_h}*Math.max(s,0.75))+'px';safe.style.gap=(110*Math.max(s,0.6))+'px';}}
</script></body></html>"""


def render(html, out):
    with tempfile.TemporaryDirectory() as tmp:
        src = Path(tmp) / "h.html"
        src.write_text(html, encoding="utf-8")
        shot = Path(tmp) / "shot.png"
        subprocess.run([str(EDGE), "--headless=new", "--disable-gpu", "--hide-scrollbars",
                        "--force-device-scale-factor=1", f"--window-size={mh.W},{mh.H}",
                        "--virtual-time-budget=3000", f"--user-data-dir={tmp}\\profile",
                        f"--screenshot={shot}", src.as_uri()], check=True, capture_output=True, timeout=120)
        img = Image.open(shot).convert("RGB")
        if img.size != (mh.W, mh.H):
            raise SystemExit(f"{out.name}: Edge gave {img.size}")
        img.save(out, optimize=True)


def main(argv):
    listings = json.loads((HERE.parent / "appstore-locales" / "listings.json").read_text(encoding="utf-8"))["locales"]
    wanted = argv or [l for l in listings if l != "en-US"]
    bg = mh.background()
    mask = mh.eye_mask(380)
    eye = Image.new("RGBA", mask.size, (255, 255, 255, 0))
    eye.putalpha(mask)
    out_dir = HERE / "locales"
    out_dir.mkdir(exist_ok=True)
    bg_url, eye_url = data_url(bg), data_url(eye)
    made = []
    for loc in wanted:
        out = out_dir / f"amk-header-{loc}.png"
        render(page(bg_url, eye_url, eye.width, eye.height, loc, listings[loc]["tagline"]), out)
        made.append(out)
        print(out.name)
    # Contact sheet: safe-area crops, 3 per row.
    x0, y0, x1, y1 = mh.SAFE
    tiles = [Image.open(p).crop((x0 - 40, y0 - 40, x1 + 40, y1 + 40)).resize(((x1 - x0 + 80) // 3, (y1 - y0 + 80) // 3)) for p in made]
    tw, th = tiles[0].size
    sheet = Image.new("RGB", (tw * 3, th * ((len(tiles) + 2) // 3)), (255, 255, 255))
    for i, t in enumerate(tiles):
        sheet.paste(t, ((i % 3) * tw, (i // 3) * th))
    sheet.save(out_dir / "sheet.png")


if __name__ == "__main__":
    main(sys.argv[1:])
