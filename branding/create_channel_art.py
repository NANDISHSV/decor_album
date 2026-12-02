from pathlib import Path
from PIL import Image, ImageDraw, ImageFont
import math

OUT = Path(__file__).resolve().parent
W, H = 2048, 1152
im = Image.new("RGB", (W, H))
px = im.load()
for y in range(H):
    for x in range(W):
        glow = max(0, 1 - math.sqrt(((x-W/2)/(W*.78))**2 + ((y-H/2)/(H*.9))**2))
        px[x, y] = (int(12+5*glow), int(17+5*glow), int(31+10*glow))

d = ImageDraw.Draw(im)
gold = (212, 162, 78)
soft_gold = (169, 131, 75)
ivory = (247, 239, 222)

# Fine frame and a pair of architectural arches evoke the app's wedding-decor albums.
d.rounded_rectangle((52, 52, W-52, H-52), radius=30, outline=(91, 73, 49), width=2)
d.arc((260, 62, W-260, 1270), 180, 360, fill=soft_gold, width=3)
d.arc((360, 145, W-360, 1140), 180, 360, fill=(68, 58, 48), width=2)
d.line((260, 600, 260, 920), fill=soft_gold, width=3)
d.line((W-260, 600, W-260, 920), fill=soft_gold, width=3)

# Small festoon lights along the outer arch.
for i in range(19):
    x = 280 + i * (W-560)/18
    y = 155 + 0.00056 * (x-W/2)**2
    d.line((x, y, x, y+30), fill=(121, 94, 57), width=2)
    d.ellipse((x-5, y+27, x+5, y+37), fill=(249, 202, 112))

# Simplified floral clusters at both edges, kept outside the central safe area.
for side in (0, 1):
    cx = 132 if side == 0 else W-132
    for yy in range(280, 880, 82):
        for dx, dy, r in ((0,0,15),(-25,-12,9),(24,-14,10),(-17,20,9),(18,18,8)):
            x = cx+dx
            d.ellipse((x-r, yy+dy-r, x+r, yy+dy+r), fill=(220, 204, 169), outline=gold, width=2)
        d.line((cx, yy+25, cx, yy+67), fill=(113, 130, 91), width=3)

def font(name, size):
    return ImageFont.truetype("C:/Windows/Fonts/" + name, size)

def centered(text, y, f, fill, spacing=0):
    if spacing == 0:
        box = d.textbbox((0,0), text, font=f)
        d.text(((W-(box[2]-box[0]))/2, y), text, font=f, fill=fill)
    else:
        widths = [d.textlength(c, font=f) for c in text]
        x = (W - (sum(widths)+spacing*(len(text)-1)))/2
        for c, width in zip(text, widths):
            d.text((x, y), c, font=f, fill=fill)
            x += width + spacing

centered("D", 295, font("georgiab.ttf", 130), gold)
d.line((915, 460, 1133, 460), fill=gold, width=2)
centered("DECOR ALBUM", 485, font("georgiab.ttf", 76), ivory, spacing=8)
centered("WEDDING  ·  EVENT  ·  DECOR INSPIRATION", 602, font("arial.ttf", 25), gold, spacing=3)
centered("Real celebrations. Beautiful ideas.", 676, font("georgia.ttf", 28), (211, 199, 180))

im.save(OUT / "decor-album-youtube-banner.png", optimize=True)

# Matching channel avatar: clean at small sizes and consistent with the app's gold D mark.
icon = Image.new("RGB", (512, 512), (14, 19, 33))
idraw = ImageDraw.Draw(icon)
idraw.ellipse((20,20,492,492), outline=gold, width=7)
idraw.ellipse((35,35,477,477), outline=(91,73,49), width=2)
f = font("georgiab.ttf", 300)
b = idraw.textbbox((0,0), "D", font=f)
idraw.text(((512-(b[2]-b[0]))/2, (512-(b[3]-b[1]))/2-b[1]-8), "D", font=f, fill=gold)
icon.save(OUT / "decor-album-youtube-avatar.png", optimize=True)
