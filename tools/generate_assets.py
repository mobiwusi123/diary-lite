#!/usr/bin/env python3
"""为阅记生成内置素材：纸张背景 + 各密度启动图标 PNG。"""
import math
import os
import random
from PIL import Image, ImageDraw, ImageFilter

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
BG_DIR = os.path.join(ROOT, 'app/src/main/assets/backgrounds')
RES = os.path.join(ROOT, 'app/src/main/res')

os.makedirs(BG_DIR, exist_ok=True)


def paper_base(w, h, top, bottom):
    img = Image.new('RGB', (w, h))
    d = ImageDraw.Draw(img)
    for y in range(h):
        t = y / max(1, h - 1)
        d.line([(0, y), (w, y)], fill=tuple(int(top[i] * (1 - t) + bottom[i] * t) for i in range(3)))
    return img


def grain(img, amount=7, seed=1):
    rnd = random.Random(seed)
    px = img.load()
    w, h = img.size
    # 低分辨率噪声放大，得到柔和纸张纤维感
    nw, nh = w // 4, h // 4
    noise = Image.new('L', (nw, nh))
    noise.putdata([rnd.randint(-amount, amount) + 128 for _ in range(nw * nh)])
    noise = noise.resize((w, h), Image.BILINEAR)
    npix = noise.load()
    for y in range(h):
        for x in range(w):
            delta = npix[x, y] - 128
            r, g, b = px[x, y]
            px[x, y] = (max(0, min(255, r + delta)), max(0, min(255, g + delta)), max(0, min(255, b + delta)))
    return img


def vignette(img, strength=18):
    w, h = img.size
    mask = Image.new('L', (w, h), 0)
    d = ImageDraw.Draw(mask)
    d.ellipse([-w * 0.25, -h * 0.25, w * 1.25, h * 1.25], fill=255)
    mask = mask.filter(ImageFilter.GaussianBlur(min(w, h) * 0.15))
    shade = Image.new('RGB', (w, h), (0, 0, 0))
    return Image.composite(img, Image.blend(img, shade, strength / 255), mask)


W, H = 900, 1600

# 1. 宣纸米白：柔和暖底 + 横向淡纹 + 纸纤维
img = grain(paper_base(W, H, (250, 246, 236), (242, 235, 220)), 6, 11)
d = ImageDraw.Draw(img, 'RGBA')
for y in range(0, H, 10):
    d.line([(0, y), (W, y)], fill=(168, 148, 118, 8), width=1)
for cx, cy, r in [(170, 240, 110), (760, 1280, 150)]:
    d.ellipse([cx - r, cy - r, cx + r, cy + r], fill=(226, 205, 170, 22))
img = vignette(img, 14)
img.save(os.path.join(BG_DIR, 'paper_warm.jpg'), quality=86, optimize=True)

# 2. 青瓷素笺：冷青渐层 + 极细点阵
img = grain(paper_base(W, H, (232, 245, 245), (215, 235, 236)), 5, 22)
d = ImageDraw.Draw(img, 'RGBA')
for y in range(36, H, 44):
    for x in range(36, W, 44):
        d.ellipse([x - 1, y - 1, x + 1, y + 1], fill=(82, 145, 152, 30))
img = vignette(img, 12)
img.save(os.path.join(BG_DIR, 'paper_celadon.jpg'), quality=86, optimize=True)

# 3. 夜读深灰：暗底 + 微弱星点，深色主题友好
img = paper_base(W, H, (32, 38, 48), (22, 26, 34))
rnd = random.Random(33)
d = ImageDraw.Draw(img, 'RGBA')
for _ in range(160):
    x, y = rnd.randrange(W), rnd.randrange(H)
    r = rnd.choice([1, 1, 1, 2])
    a = rnd.randint(12, 48)
    d.ellipse([x - r, y - r, x + r, y + r], fill=(210, 224, 245, a))
for _ in range(6):
    x = rnd.randrange(W)
    y = rnd.randrange(H)
    d.ellipse([x - 180, y - 180, x + 180, y + 180], fill=(90, 120, 165, 9))
img = vignette(img, 22)
img.save(os.path.join(BG_DIR, 'paper_night.jpg'), quality=86, optimize=True)

# 4. 横线信纸
img = grain(paper_base(W, H, (252, 250, 244), (246, 242, 232)), 4, 44)
d = ImageDraw.Draw(img, 'RGBA')
for y in range(120, H - 40, 56):
    d.line([(56, y), (W - 56, y)], fill=(150, 160, 175, 55), width=2)
d.line([(96, 40), (96, H - 40)], fill=(214, 138, 138, 48), width=2)
img.save(os.path.join(BG_DIR, 'paper_lines.jpg'), quality=86, optimize=True)

# 5. 方格手账
img = grain(paper_base(W, H, (248, 249, 246), (240, 243, 238)), 4, 55)
d = ImageDraw.Draw(img, 'RGBA')
for x in range(0, W, 48):
    d.line([(x, 0), (x, H)], fill=(140, 165, 150, 30), width=1)
for y in range(0, H, 48):
    d.line([(0, y), (W, y)], fill=(140, 165, 150, 30), width=1)
img.save(os.path.join(BG_DIR, 'paper_grid.jpg'), quality=86, optimize=True)

# 6. 落日笺：柔和霞光渐层
img = Image.new('RGB', (W, H))
d = ImageDraw.Draw(img)
stops = [(255, 236, 224), (250, 220, 214), (235, 219, 232), (214, 222, 240)]
for y in range(H):
    t = y / (H - 1) * (len(stops) - 1)
    i = min(len(stops) - 2, int(t))
    f = t - i
    c = tuple(int(stops[i][k] * (1 - f) + stops[i + 1][k] * f) for k in range(3))
    d.line([(0, y), (W, y)], fill=c)
d = ImageDraw.Draw(img, 'RGBA')
d.ellipse([W * 0.55, H * 0.10, W * 1.10, H * 0.10 + W * 0.55], fill=(255, 226, 188, 70))
d.ellipse([-W * 0.20, H * 0.62, W * 0.55, H * 0.62 + W * 0.75], fill=(196, 176, 214, 38))
img = grain(img, 4, 66)
img = vignette(img, 12)
img.save(os.path.join(BG_DIR, 'paper_sunset.jpg'), quality=86, optimize=True)

# ── 启动图标：翻开的书页 + 书签，米白纸页 + 青瓷底 ──
def draw_icon(size):
    s = size / 108.0
    img = Image.new('RGBA', (size, size), (0, 0, 0, 0))
    d = ImageDraw.Draw(img, 'RGBA')
    def p(*pts):
        return [(int(x * s), int(y * s)) for x, y in pts]

    # 圆角底（自适应旧版与启动器回退都用完整方形圆角）
    d.rounded_rectangle([0, 0, size - 1, size - 1], radius=int(24 * s), fill=(90, 94, 116, 255))
    # 柔和光晕
    d.ellipse([int(-10 * s), int(-12 * s), int(118 * s), int(116 * s)], fill=(122, 128, 154, 40))

    # 书页阴影
    d.polygon(p((22, 78), (54, 84), (86, 78), (86, 81), (54, 87), (22, 81)), fill=(42, 45, 60, 90))
    # 左页
    d.polygon(p((22, 30), (52, 34), (52, 79), (22, 75)), fill=(252, 248, 239, 255))
    # 右页
    d.polygon(p((56, 34), (86, 30), (86, 75), (56, 79)), fill=(241, 235, 223, 255))
    # 书脊
    d.polygon(p((52, 34), (56, 34), (56, 79), (52, 79)), fill=(214, 206, 192, 255))

    # 页面横线
    for y, endx in [(44, 46), (52, 46), (60, 46), (68, 44)]:
        d.line(p((28, y), (endx, y + 1)), fill=(160, 158, 152, 155), width=max(1, int(1.6 * s)))
    for y, startx in [(45, 62), (53, 62), (61, 62), (69, 62)]:
        d.line(p((startx, y + 1), (80, y)), fill=(160, 158, 152, 155), width=max(1, int(1.6 * s)))

    # 青瓷色书签垂在右页
    d.polygon(p((69, 27), (78, 27), (78, 58), (73.5, 52), (69, 58)), fill=(72, 184, 196, 255))
    return img

for folder, px in [('mdpi', 48), ('hdpi', 72), ('xhdpi', 96), ('xxhdpi', 144), ('xxxhdpi', 192)]:
    out = os.path.join(RES, 'mipmap-' + folder)
    os.makedirs(out, exist_ok=True)
    draw_icon(px).convert('RGB').save(os.path.join(out, 'ic_launcher.png'), optimize=True)

print('generated', sorted(os.listdir(BG_DIR)), 'and 5 launcher PNGs')
