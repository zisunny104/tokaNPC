"""Draws the original 64x64 skin of the baker pack; with an argument also writes a front and side preview there."""
import random, sys
from pathlib import Path
from PIL import Image

random.seed(7)
img = Image.new('RGBA', (64, 64), (0, 0, 0, 0))

SKIN, CHEEK, HAIR = (232, 180, 140), (226, 140, 120), (122, 74, 40)
WHITE, SHADE, HAT_BAND = (245, 242, 234), (214, 208, 196), (196, 188, 174)
SHIRT, APRON, APRON_DARK = (170, 62, 48), (236, 222, 190), (190, 168, 128)
PANTS, SHOE, BELT, EYE = (84, 66, 52), (44, 32, 24), (120, 84, 46), (58, 40, 30)

def fill(x, y, w, h, color, noise=5):
    for i in range(x, x + w):
        for j in range(y, y + h):
            d = random.randint(-noise, noise)
            img.putpixel((i, j), tuple(max(0, min(255, c + d)) for c in color) + (255,))

def dot(x, y, color):
    fill(x, y, 1, 1, color, 0)

def box(u, v, w, h, d, color):
    """All six faces of a body part whose texture block starts at (u, v)."""
    fill(u + d, v, w * 2, d, color)
    fill(u, v + d, d * 2 + w * 2, h, color)

# head: skin, hair at the back and sides, the white hat over the top
box(0, 0, 8, 8, 8, SKIN)
fill(24, 8, 8, 8, HAIR)          # back
for x in (0, 16):                # sides
    fill(x, 8, 8, 4, HAIR)
fill(8, 0, 8, 8, WHITE)          # top
fill(0, 8, 32, 2, WHITE)         # hat on every side
fill(0, 10, 32, 1, HAT_BAND, 2)
# face
for x in (9, 13):
    dot(x, 12, (255, 255, 255)); dot(x + 1, 12, EYE)
fill(9, 11, 2, 1, HAIR); fill(13, 11, 2, 1, HAIR)   # brows
dot(8, 13, CHEEK); dot(15, 13, CHEEK)
fill(10, 14, 4, 1, HAIR); dot(9, 15, HAIR); dot(14, 15, HAIR)   # moustache
fill(11, 15, 2, 1, (170, 90, 80), 0)                  # smile
# puffy hat on the outer head layer
fill(40, 0, 8, 8, WHITE)
fill(32, 8, 32, 2, WHITE)
fill(32, 10, 32, 1, SHADE, 2)
for x in range(33, 64, 3):
    fill(x, 8, 1, 2, SHADE, 2)

# body: red shirt, cream apron with straps and a pocket
box(16, 16, 8, 12, 4, SHIRT)
fill(21, 23, 6, 9, APRON)                      # apron front
dot(21, 20, APRON); dot(26, 20, APRON); dot(21, 21, APRON); dot(26, 21, APRON); dot(21, 22, APRON); dot(26, 22, APRON)
fill(16, 25, 24, 1, BELT)                      # tie around the waist
fill(22, 27, 4, 3, APRON_DARK, 3)              # pocket
fill(23, 27, 2, 1, (214, 160, 80), 4)          # a bun peeking out
fill(22, 20, 4, 1, WHITE); fill(23, 21, 2, 1, WHITE)   # collar

# arms: rolled sleeves, bare forearms with flour on the hands
for u, v in ((40, 16), (32, 48)):
    box(u, v, 4, 12, 4, SKIN)
    fill(u + 4, v, 4, 4, SHIRT)
    fill(u, v + 4, 16, 5, SHIRT)
    fill(u, v + 9, 16, 1, WHITE)
    fill(u, v + 14, 16, 2, (240, 214, 190), 8)

# legs
for u, v in ((0, 16), (16, 48)):
    box(u, v, 4, 12, 4, PANTS)
    fill(u, v + 13, 16, 3, SHOE)
    fill(u + 4, v + 4, 4, 5, APRON)            # apron hangs to the knees

out = Path(__file__).resolve().parent.parent / 'packs' / 'baker' / 'skin.png'
img.save(out)

if len(sys.argv) > 1:
    def view(parts):
        canvas = Image.new('RGBA', (16, 33), (120, 160, 200, 255))
        for src, at in parts:
            piece = img.crop((src[0], src[1], src[0] + src[2], src[1] + src[3]))
            canvas.alpha_composite(piece, at)
        return canvas.resize((256, 528), Image.NEAREST)
    front = view([((8, 8, 8, 8), (4, 1)), ((40, 8, 8, 8), (4, 1)), ((20, 20, 8, 12), (4, 9)),
                  ((44, 20, 4, 12), (0, 9)), ((36, 52, 4, 12), (12, 9)), ((4, 20, 4, 12), (4, 21)), ((20, 52, 4, 12), (8, 21))])
    back = view([((24, 8, 8, 8), (4, 1)), ((56, 8, 8, 8), (4, 1)), ((32, 20, 8, 12), (4, 9)),
                 ((44, 52, 4, 12), (0, 9)), ((52, 20, 4, 12), (12, 9)), ((28, 52, 4, 12), (4, 21)), ((12, 20, 4, 12), (8, 21))])
    both = Image.new('RGBA', (528, 528), (120, 160, 200, 255))
    both.paste(front, (0, 0)); both.paste(back, (272, 0))
    both.save(sys.argv[1])
