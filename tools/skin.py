"""產生內建與範例造型（64x64 PNG，原創圖案，只用標準函式庫）。

用法：python tools/skin.py
輸出：src/main/resources/skins/default.png、packs/baker/skin.png
"""
import struct
import zlib
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent


class Skin:
    def __init__(self):
        self.pixels = [[(0, 0, 0, 0)] * 64 for _ in range(64)]

    def fill(self, x, y, w, h, colour):
        """填色，帶一點固定的明暗變化，避免整片單調。"""
        for py in range(y, y + h):
            for px in range(x, x + w):
                shade = ((px * 7 + py * 13) % 5 - 2) * 2
                self.pixels[py][px] = tuple(max(0, min(255, c + shade)) for c in colour) + (255,)

    def box(self, u, v, w, h, d, colour):
        """方塊六面：上、下在第一列，四個側面在第二列。"""
        self.fill(u + d, v, w * 2, d, colour)
        self.fill(u, v + d, (w + d) * 2, h, colour)

    def band(self, u, v, w, d, top, height, colour):
        """繞四個側面一圈的橫帶。"""
        self.fill(u, v + d + top, (w + d) * 2, height, colour)

    def save(self, path):
        raw = b"".join(b"\0" + b"".join(bytes(p) for p in row) for row in self.pixels)

        def chunk(kind, data):
            return struct.pack(">I", len(data)) + kind + data + struct.pack(">I", zlib.crc32(kind + data))

        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_bytes(b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", 64, 64, 8, 6, 0, 0, 0))
                         + chunk(b"IDAT", zlib.compress(raw, 9)) + chunk(b"IEND", b""))


def person(skin_tone, hair, shirt, trousers, shoes, eyes):
    s = Skin()
    s.box(0, 0, 8, 8, 8, skin_tone)
    s.fill(8, 0, 8, 8, hair)
    s.band(0, 0, 8, 8, 0, 2, hair)
    s.fill(24, 8, 8, 6, hair)
    for x in (9, 13):
        s.fill(x, 12, 2, 1, (240, 240, 240))
    s.fill(10, 12, 1, 1, eyes)
    s.fill(13, 12, 1, 1, eyes)
    s.fill(11, 14, 2, 1, tuple(c * 3 // 4 for c in skin_tone))
    s.box(16, 16, 8, 12, 4, shirt)
    for u, v in ((40, 16), (32, 48)):
        s.box(u, v, 4, 12, 4, shirt)
        s.band(u, v, 4, 4, 9, 3, skin_tone)
        s.fill(u + 8, v, 4, 4, skin_tone)
    for u, v in ((0, 16), (16, 48)):
        s.box(u, v, 4, 12, 4, trousers)
        s.band(u, v, 4, 4, 10, 2, shoes)
        s.fill(u + 8, v, 4, 4, shoes)
    return s


def default():
    s = person((222, 178, 140), (92, 64, 48), (62, 124, 138), (66, 72, 92), (48, 42, 40), (52, 84, 96))
    s.band(16, 16, 8, 4, 10, 1, (196, 160, 84))
    return s


def baker():
    s = person((228, 186, 150), (112, 72, 44), (238, 232, 220), (96, 78, 66), (60, 46, 38), (84, 60, 40))
    s.fill(20, 22, 8, 10, (206, 142, 78))
    s.fill(21, 27, 6, 3, (178, 116, 60))
    s.fill(20, 20, 8, 1, (190, 74, 62))
    # 帽子畫在頭部外層
    s.fill(40, 0, 8, 8, (250, 248, 242))
    s.fill(32, 8, 32, 2, (250, 248, 242))
    s.fill(32, 10, 32, 1, (214, 208, 196))
    return s


if __name__ == "__main__":
    default().save(ROOT / "src/main/resources/skins/default.png")
    baker().save(ROOT / "packs/baker/skin.png")
