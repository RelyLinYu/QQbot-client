from PIL import Image, ImageDraw
import os

S = 1024
img = Image.new("RGBA", (S, S), (0, 0, 0, 0))

# 背景：对角渐变
bg = Image.new("RGBA", (S, S))
bd = ImageDraw.Draw(bg)
c1 = (0x2E, 0x96, 0xFF)
c2 = (0x00, 0x57, 0xD9)
for i in range(S * 2):
    t = i / (S * 2 - 1)
    bd.line(
        [(0, i), (i, 0)],
        fill=(
            int(c1[0] + (c2[0] - c1[0]) * t),
            int(c1[1] + (c2[1] - c1[1]) * t),
            int(c1[2] + (c2[2] - c1[2]) * t),
            255,
        ),
        width=2,
    )

mask = Image.new("L", (S, S), 0)
ImageDraw.Draw(mask).rounded_rectangle([0, 0, S - 1, S - 1], radius=int(S * 0.22), fill=255)
img.paste(bg, (0, 0), mask)

d = ImageDraw.Draw(img)


def sc(x):
    return x / 108.0 * S


WHITE = (255, 255, 255, 255)
BLUE = (0x0A, 0x6B, 0xE0, 255)

# 天线
d.rounded_rectangle([sc(52.8), sc(27), sc(55.2), sc(38)], radius=sc(1.2), fill=WHITE)
d.ellipse([sc(50.8), sc(20.8), sc(57.2), sc(27.2)], fill=WHITE)

# 气泡 + 尾巴
d.rounded_rectangle([sc(31), sc(38), sc(77), sc(68)], radius=sc(10), fill=WHITE)
d.polygon([(sc(43.5), sc(66)), (sc(53), sc(66)), (sc(43.5), sc(78))], fill=WHITE)

# 眼睛、嘴
d.ellipse([sc(41.6), sc(49.6), sc(48.4), sc(56.4)], fill=BLUE)
d.ellipse([sc(59.6), sc(49.6), sc(66.4), sc(56.4)], fill=BLUE)
d.rounded_rectangle([sc(50), sc(60.5), sc(58), sc(64.5)], radius=sc(2), fill=BLUE)

out_dir = "icon_out"
os.makedirs(out_dir, exist_ok=True)
img.save(os.path.join(out_dir, "preview_1024.png"))

canvas = Image.new("RGBA", (1200, 1200), (247, 248, 250, 255))
icon = img.resize((720, 720), Image.LANCZOS)
canvas.paste(icon, (240, 240), icon)
canvas.save(os.path.join(out_dir, "preview_sheet.png"))

sizes = {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}
for name, px in sizes.items():
    img.resize((px, px), Image.LANCZOS).save(os.path.join(out_dir, f"ic_launcher_{name}.png"))

round_img = Image.new("RGBA", (S, S), (0, 0, 0, 0))
rmask = Image.new("L", (S, S), 0)
ImageDraw.Draw(rmask).ellipse([0, 0, S - 1, S - 1], fill=255)
round_img.paste(img, (0, 0), rmask)
for name, px in sizes.items():
    round_img.resize((px, px), Image.LANCZOS).save(os.path.join(out_dir, f"ic_launcher_round_{name}.png"))

print("done")
