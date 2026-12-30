#!/usr/bin/env python3
"""Draw the M1 textures as reviewable 16x16 pixel grids (Python stdlib only).

Everything comes out of a fallen medieval realm: the Charter and the building plans are parchment
drawn on in ink, the Granary Seal is a timber bin with a carved wheat sheaf. Every grid row must be
exactly 16 characters.

  python3 tools/gen_textures.py            # write the textures
  python3 tools/gen_textures.py --preview  # also write docs/review/m1-textures.png

Outputs: textures/item/{charter,farm_blueprint,stable_blueprint,bunkhouse_blueprint}.png and
textures/block/{granary_seal,granary_seal_top}.png (the seal's item form uses its block model).
"""
import argparse
import os
import struct
import zlib

SIZE = 16
PREVIEW_SCALE = 8

ROOT = os.path.join(os.path.dirname(__file__), "..", "src", "main", "resources",
        "assets", "riseofempires", "textures")
PREVIEW = os.path.join(os.path.dirname(__file__), "..", "docs", "review", "m1-textures.png")

PALETTE = {
    'E': (0x4A, 0x32, 0x1E, 0xFF),  # dark outline
    'P': (0xEA, 0xD9, 0xAE, 0xFF),  # parchment
    'p': (0xD3, 0xBC, 0x8A, 0xFF),  # parchment, worn
    'd': (0xAE, 0x92, 0x60, 0xFF),  # the shadow under a rolled edge
    'L': (0x8A, 0x6A, 0x42, 0xFF),  # faded writing
    'I': (0x3B, 0x2A, 0x20, 0xFF),  # ink
    'R': (0xA8, 0x26, 0x2A, 0xFF),  # red wax, red roof
    'r': (0x6E, 0x15, 0x1B, 0xFF),  # red, in shadow
    'Y': (0xE0, 0xAE, 0x32, 0xFF),  # old gold, ripe wheat
    'y': (0xA6, 0x74, 0x1E, 0xFF),  # gold, in shadow
    'G': (0x5E, 0x7A, 0x2E, 0xFF),  # green stalk
    'S': (0x6E, 0x74, 0x7C, 0xFF),  # iron
    's': (0x48, 0x4C, 0x54, 0xFF),  # iron, in shadow
    'F': (0x5B, 0x42, 0x26, 0xFF),  # timber frame
    'f': (0x7A, 0x5C, 0x36, 0xFF),  # timber frame, lit edge
    'B': (0xB4, 0x8E, 0x55, 0xFF),  # board
    'b': (0x93, 0x70, 0x40, 0xFF),  # board seam
    '.': (0, 0, 0, 0),
}

# The Charter: a deed under a gold crown, with writing, a red wax seal and its ribbon.
CHARTER = [
    ".EEEEEEEEEEEEEE.",
    "EpPPPPPPPPPPPPpE",
    "EddddddddddddddE",
    ".EPPPYPYYPYPPPE.",
    ".EPPPYYYYYYPPPE.",
    ".EPPPYyyyyYPPPE.",
    ".EPPPPPPPPPPPPE.",
    ".EPLLLLLLLLLLPE.",
    ".EPPPPPPPPPPPPE.",
    ".EPLLLLLLLPPPPE.",
    ".EPPPPPPPPRRPPE.",
    ".EPLLLLLPRRrRPE.",
    ".EPPPPPPPRrrRPE.",
    ".EpppppppPRRppE.",
    ".EEEEEEEERERREE.",
    ".........R..R...",
]

# A building plan: a sheet held open between two rolled edges. The drawing goes in the 12x8 middle.
PLAN = [
    "................",
    ".EEEEEEEEEEEEEE.",
    "EpPPPPPPPPPPPPpE",
    "EddddddddddddddE",
    ".EPPPPPPPPPPPPE.",
    ".EPPPPPPPPPPPPE.",
    ".EPPPPPPPPPPPPE.",
    ".EPPPPPPPPPPPPE.",
    ".EPPPPPPPPPPPPE.",
    ".EPPPPPPPPPPPPE.",
    ".EPPPPPPPPPPPPE.",
    ".EpppppppppppPE.",
    "EpPPPPPPPPPPPPpE",
    "EddddddddddddddE",
    ".EEEEEEEEEEEEEE.",
    "................",
]

# Three ears of wheat standing in ploughed ground.
FARM = [
    "..Y...Y...Y.",
    ".Y.Y.Y.Y.Y.Y",
    ".yYy.yYy.yYy",
    ".Y.Y.Y.Y.Y.Y",
    ".yYy.yYy.yYy",
    "..G...G...G.",
    "IIIIIIIIIIII",
    ".I.I.I.I.I.I",
]

# A horseshoe.
STABLE = [
    "....SSSS....",
    "..SSSSSSSS..",
    "..SsS..SsS..",
    ".SSS....SSS.",
    ".SsS....SsS.",
    ".SSS....SSS.",
    "..SsS..SsS..",
    "..sss..sss..",
]

# A cabin with a red roof, a chimney, a door and lit windows.
BUNKHOUSE = [
    ".....RR..II.",
    "...RRRRRRII.",
    ".RRRRRRRRRR.",
    ".rrrrrrrrrr.",
    "..I......I..",
    "..I.YIIY.I..",
    "..I..II..I..",
    "..IIIIIIII..",
]

# The wheat sheaf carved into each side of the Granary Seal, tied with a red band.
SHEAF = {
    2: ".......YY.......",
    3: "....Y..YY..Y....",
    4: "...YyY.yy.YyY...",
    5: "...yYyYYYYyYy...",
    6: "....YyYyyYyY....",
    7: "....yYyYYyYy....",
    8: ".....YyYYyY.....",
    9: "......RRRR......",
    10: "......rrrr......",
    11: ".....yYyyYy.....",
    12: "....yY.yy.Yy....",
    13: "...yY..yy..Yy...",
}


def plan(drawing):
    """A building plan with this 12x8 drawing on it."""
    rows = [list(r) for r in PLAN]
    for y, line in enumerate(drawing):
        assert len(line) == 12, f"drawing row is {len(line)} wide: {line!r}"
        for x, ch in enumerate(line):
            if ch != '.':
                rows[4 + y][2 + x] = ch
    return [''.join(r) for r in rows]


def bin_side():
    """The Granary Seal from the side: boards in a timber frame, with the sheaf carved on them."""
    rows = []
    for y in range(SIZE):
        row = []
        for x in range(SIZE):
            edge = min(x, y, SIZE - 1 - x, SIZE - 1 - y)
            if edge == 0:
                row.append('F')
            elif edge == 1:
                row.append('f' if y == 1 or x == 1 else 'F')
            else:
                row.append('b' if y in (5, 9, 13) else 'B')
        rows.append(row)
    for y, line in SHEAF.items():
        for x, ch in enumerate(line):
            if ch != '.':
                rows[y][x] = ch
    return [''.join(r) for r in rows]


def bin_top():
    """The Granary Seal from above: the frame, full of grain."""
    rows = []
    for y in range(SIZE):
        row = []
        for x in range(SIZE):
            edge = min(x, y, SIZE - 1 - x, SIZE - 1 - y)
            if edge <= 1:
                row.append('F' if edge == 0 else 'f')
            elif edge == 2 and (x == 2 or y == 2):
                row.append('y')  # the frame's shadow on the grain
            else:
                row.append('y' if (x * 5 + y * 3) % 7 in (0, 3) else 'Y')
        rows.append(row)
    return [''.join(r) for r in rows]


def pixels(grid):
    assert len(grid) == SIZE, f"grid has {len(grid)} rows"
    out = []
    for row in grid:
        assert len(row) == SIZE, f"row is {len(row)} wide: {row!r}"
        out.append([PALETTE[ch] for ch in row])
    return out


def write_png(path, data):
    """Write an RGBA PNG. data is a list of rows of (r, g, b, a) tuples."""
    height = len(data)
    width = len(data[0])
    raw = bytearray()
    for row in data:
        assert len(row) == width
        raw.append(0)  # filter: none, deterministic
        for rgba in row:
            raw.extend(rgba)

    def chunk(kind, payload):
        return (struct.pack('>I', len(payload)) + kind + payload
                + struct.pack('>I', zlib.crc32(kind + payload) & 0xFFFFFFFF))

    ihdr = struct.pack('>IIBBBBB', width, height, 8, 6, 0, 0, 0)
    idat = zlib.compress(bytes(raw), 9)
    with open(path, 'wb') as f:
        f.write(b'\x89PNG\r\n\x1a\n')
        f.write(chunk(b'IHDR', ihdr))
        f.write(chunk(b'IDAT', idat))
        f.write(chunk(b'IEND', b''))


# A tiny 3x5 font for preview labels (uppercase letters, digits, underscore).
FONT = {
    'A': ["010", "101", "111", "101", "101"],
    'B': ["110", "101", "110", "101", "110"],
    'C': ["011", "100", "100", "100", "011"],
    'D': ["110", "101", "101", "101", "110"],
    'E': ["111", "100", "110", "100", "111"],
    'F': ["111", "100", "110", "100", "100"],
    'G': ["011", "100", "101", "101", "011"],
    'H': ["101", "101", "111", "101", "101"],
    'I': ["111", "010", "010", "010", "111"],
    'K': ["101", "101", "110", "101", "101"],
    'L': ["100", "100", "100", "100", "111"],
    'M': ["101", "111", "111", "101", "101"],
    'N': ["101", "111", "111", "111", "101"],
    'O': ["010", "101", "101", "101", "010"],
    'P': ["110", "101", "110", "100", "100"],
    'R': ["110", "101", "110", "101", "101"],
    'S': ["011", "100", "010", "001", "110"],
    'T': ["111", "010", "010", "010", "010"],
    'U': ["101", "101", "101", "101", "111"],
    'Y': ["101", "101", "010", "010", "010"],
    '_': ["000", "000", "000", "000", "111"],
}


def preview(textures):
    """One row of 8x nearest-neighbour textures with labels beneath, left to right."""
    cell = SIZE * PREVIEW_SCALE
    label_h = 7
    sheet_w = cell * len(textures)
    sheet_h = cell + label_h
    background = (0x20, 0x20, 0x24, 0xFF)
    sheet = [[background] * sheet_w for _ in range(sheet_h)]
    for i, (name, data) in enumerate(textures):
        for y in range(SIZE):
            for x in range(SIZE):
                for dy in range(PREVIEW_SCALE):
                    for dx in range(PREVIEW_SCALE):
                        sheet[y * PREVIEW_SCALE + dy][i * cell + x * PREVIEW_SCALE + dx] = data[y][x]
        # Centre the label under its texture; labels are drawn in two lines if long.
        words = name.upper().split('_')
        lines = ['_'.join(words)] if len(name) * 4 <= cell else ['_'.join(words[:-1]), words[-1]]
        for li, line in enumerate(lines):
            lx = i * cell + max(0, (cell - len(line) * 4) // 2)
            ly = cell + li * 6
            for ch in line:
                glyph = FONT.get(ch, FONT['_'])
                for gy, row in enumerate(glyph):
                    for gx, bit in enumerate(row):
                        if bit == '1' and ly + gy < sheet_h and lx + gx < sheet_w:
                            sheet[ly + gy][lx + gx] = (0xF0, 0xF0, 0xF0, 0xFF)
                lx += 4
    return sheet


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--preview', action='store_true', help='write the review sheet as well')
    args = parser.parse_args()

    textures = [
        ('charter', 'item', pixels(CHARTER)),
        ('granary_seal', 'block', pixels(bin_side())),
        ('granary_seal_top', 'block', pixels(bin_top())),
        ('farm_blueprint', 'item', pixels(plan(FARM))),
        ('stable_blueprint', 'item', pixels(plan(STABLE))),
        ('bunkhouse_blueprint', 'item', pixels(plan(BUNKHOUSE))),
    ]
    for name, kind, data in textures:
        folder = os.path.join(ROOT, kind)
        os.makedirs(folder, exist_ok=True)
        write_png(os.path.join(folder, name + '.png'), data)
        print(f"{kind}/{name}.png")
    if args.preview:
        os.makedirs(os.path.dirname(PREVIEW), exist_ok=True)
        write_png(PREVIEW, preview([(name, data) for name, _, data in textures]))
        print("docs/review/m1-textures.png (left to right: " + ", ".join(n for n, _, _ in textures) + ")")


if __name__ == '__main__':
    main()
