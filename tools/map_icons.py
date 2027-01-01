"""Draws the map's icons, 16 by 16 pixels each, into one image. Run it after changing a drawing."""
import pathlib
import struct
import zlib

OUT = pathlib.Path(__file__).resolve().parents[1] / 'src/main/resources/assets/exiles_utilities/textures/gui/map_icons.png'
COLUMNS = 16


class Picture:
    def __init__(self, width, height):
        self.width, self.height, self.rows = width, height, [[(0, 0, 0, 0)] * width for _ in range(height)]

    def putpixel(self, at, color): self.rows[at[1]][at[0]] = color

    def paste(self, other, at):
        for y, row in enumerate(other.rows): self.rows[at[1] + y][at[0]:at[0] + other.width] = row

    def save(self, path):
        def part(kind, data): return struct.pack('>I', len(data)) + kind + data + struct.pack('>I', zlib.crc32(kind + data))
        raw = b''.join(b'\0' + bytes(v for p in row for v in p) for row in self.rows)
        path.write_bytes(b'\x89PNG\r\n\x1a\n' + part(b'IHDR', struct.pack('>IIBBBBB', self.width, self.height, 8, 6, 0, 0, 0))
                         + part(b'IDAT', zlib.compress(raw, 9)) + part(b'IEND', b''))


# One character for each colour of a drawing. A space shows the tile behind it.
INK = {
    'k': 0x10161B, 'K': 0x26323C, 'g': 0x56636E, 'G': 0x8C9BA6, 'w': 0xE9F1F4, 'W': 0xC3D0D8,
    'r': 0xB03A2C, 'R': 0xE86450, 'n': 0x6E231C, 'o': 0xD98232, 'O': 0xF7B955, 'y': 0xFFE58A,
    'b': 0x2E6FAE, 'B': 0x58B4E8, 'c': 0x9BE3F5, 'v': 0x173F68, 'p': 0x7B46A8, 'P': 0xB57BE0, 'q': 0x432363,
    'e': 0x3F8A46, 'E': 0x6CC46A, 'f': 0x24562C, 't': 0x6B4A2B, 'T': 0x9C7043, 'm': 0xC79A62,
}
# The middle 12 by 12 pixels of a tile.
ART = {
    'hostile': (0x7A2A20, '''
r          r
Rr        rR
RRr      rRR
RRRRRRRRRRRR
RRRRRRRRRRRR
RkkRRRRRRkkR
RRkyRRRRykRR
RRRRRRRRRRRR
RRRknnnnkRRR
 RRwkkkkwRR
 rRRRRRRRRr
  rrrrrrrr  '''),
    'safe': (0x1F4E7C, '''
B          B
BB        BB
BcB      BcB
BBBBBBBBBBBB
BBBBBBBBBBBB
BBkkBBBBkkBB
BBkcBBBBkcBB
BBBBBkkBBBBB
cBBBkBBkBBBc
 BBBBBBBBBB
 bBBBBBBBBb
  bbbbbbbb  '''),
    'boss': (0x4A2A66, '''
O   O  O   O
OO OOOOOO OO
OOOOyOOyOOOO
oOOOOOOOOOOo
PPPPPPPPPPPP
PkkPPPPPPkkP
PkRkPPPPkRkP
PPkkPPPPkkPP
PPPPPPPPPPPP
PPkwkwkwkwPP
 pkkkkkkkkp
  pppppppp  '''),
    'special': (0x2B3946, '''
  GGGGGGGG
 GWWWWWWWWG
GWgggggggGWG
GWgkkkkkkgWG
GWgkkOkkkgWG
GWgkOyOkkgWG
GWgkkOkkkgWG
GWgkkkkBkgWG
GWgkRkkkkgWG
GWgkkkkkkgWG
GWgkkkkkkgWG
GGGkkkkkkGGG'''),
    'elder': (0x3B2F1C, '''
  OOOOOOOO
 OyyyyyyyyO
OyoooooooOyO
OyokkkkkkoyO
OyokkwwkkoyO
OyokwkkwkoyO
OyokwkwwkoyO
OyokwkkwkoyO
OyokkwwkkoyO
OyokkkkkkoyO
OyokkkkkkoyO
OOOkkkkkkOOO'''),
    'crafting': (0x3A2A1C, '''
tttttttttttt
tmmtmmmmtmmt
tmmtmmmmtmmt
tttttttttttt
tmmtGWWGtmmt
tmmtGccGtmmt
tmmtGWWGtmmt
tttttttttttt
tmmtmmmmtmmt
tmmtmmmmtmmt
tttttttttttt
 T        T '''),
    'campfire': (0x2A2620, '''
     r
    rR
    rRr  r
  r RRr rR
  RrROR RR
 rRRROORRRr
 rROOyOORRr
  ROyyyORR
  rOywyyOr
 tTryywyrTt
tTTtTTTTtTTt
tt  tttt  tt'''),
    'npc': (0x274034, '''
   ffffff
  fEEEEEEf
  fEEEEEEf
  fEkEEkEf
  fEEEEEEf
  fEEkkEEf
   fEEEEf
  eeeffeee
 eEEEEEEEEe
 eEEEEEEEEe
 eEEEEEEEEe
 eeeeeeeeee '''),
    'npc-buy': (0x274034, '''
  ffffff
 fEEEEEEf
 fEkEEkEf
 fEEEEEEf
 fEEkkEEf
  fEEEEf
 eeefeeOOOO
eEEEEEOyyyyO
eEEEEEOyooyO
eEEEEEOyyyyO
eeeeee OOOO
            '''),
    'npc-sell': (0x274034, '''
  ffffff
 fEEEEEEf
 fEkEEkEf
 fEEEEEEf
 fEEkkEEf
  fEEEEf
 eeefee nnnn
eEEEEE nRRRR
eEEEEEnRwRRR
eEEEEE nRRRR
eeeeee  nnnn
            '''),
    'npc-special': (0x274034, '''
  ffffff
 fEEEEEEf
 fEkEEkEf
 fEEEEEEf
 fEEkkEEf y
  fEEEEf  y
 eeefee  yyy
eEEEEE yyyyy
eEEEEEE yyy
eEEEEEE yyy
eeeeee yy yy
            '''),
    'flight': (0x26333D, '''
WW
wwWW
WwwwWWW
 WwwwwwWWW
 GWwwwwwwwWW
  GGWWwwwwwW
   gGGWWwwwW
     gGGWwwW
       gGWwW
        gGWW
         gGG
          gg'''),
    'portal': (0x16263A, '''
  bbbbbbbb
 bBBBBBBBBb
bBccccccccBb
bBcBvvvvBcBb
bBcvkvvkvcBb
bBcvvccvvcBb
bBcvvccvvcBb
bBcvkvvkvcBb
bBcBvvvvBcBb
bBccccccccBb
 bBBBBBBBBb
  bbbbbbbb  '''),
    'spawn': (0x2C3A2C, '''
     kk
     kRR
    rRRr
   rRRRRr
  rRRRRRRr
 rRRRRRRRRr
rrrrrrrrrrrr
 wwwwwwwwww
 wBBwttwBBw
 wBBwtTwBBw
 wwwwttwwww
 WWWWttWWWW '''),
}
# Shapes without a tile.
LOOSE = {
    # Tinted when drawn.
    'pin': '''
     kkkkkk
   kkwwwwwwkk
  kwwwwwwwwwwk
  kwwwwwwwwwwk
 kwwwwkkkkwwwwk
 kwwwkkkkkkwwwk
 kwwwkkkkkkwwwk
 kwwwwkkkkwwwwk
  kwwwwwwwwwwk
  kWwwwwwwwwWk
   kWwwwwwwWk
    kWwwwwWk
     kWwwWk
      kWWk
       kk
''',
    'flag': '''
   kkk
   kwkkkkkkkk
   kwkwwwwwwwkk
   kwkwwwwwwwwk
   kwkwwwwwwwk
   kwkwwwwwwk
   kwkwwwwwwwk
   kwkWWWWWWWWk
   kwkkkkkkkkkk
   kwk
   kwk
   kwk
   kwk
   kwk
  kkwkk
  kkkkk
''',
    'death': '''
    kkkkkkkk
   kwwwwwwwwk
  kwwwwwwwwwwk
  kwwwwwwwwwwk
  kwkkkwwkkkwk
  kwkkkwwkkkwk
  kwkkkwwkkkwk
  kwwwwkkwwwwk
  kWwwwkkwwwWk
   kWwwwwwwWk
    kwkwwkwk
    kwkwwkwk
    kWkWWkWk
     kkkkkk


''',
    # Points up. Turned with the player.
    'player': '''
       kk
       kk
      kwwk
      kwwk
     kwwwwk
     kwwwwk
    kwwwwwwk
    kwwwwwwk
   kwwwwwwwwk
   kwwwwwwwwk
  kwwwwWWwwwwk
  kwwwWkkWwwwk
 kwwwWk  kWwwwk
 kwwWk    kWwwk
 kkkk      kkkk

''',
    # For the player's own waypoints. Tinted as well.
    'house': (
        '       kk       \n'
        '      kwwk      \n'
        '     kwwwwk     \n'
        '    kwwwwwwk    \n'
        '   kwwwwwwwwk   \n'
        '  kwwwwwwwwwwk  \n'
        ' kwwwwwwwwwwwwk \n'
        ' kkkwwwwwwwwkkk \n'
        '   kwwwwwwwwk   \n'
        '   kwwwwwwwwk   \n'
        '   kwwwwwwwwk   \n'
        '   kwwwwwwwwk   \n'
        '   kwwwkkwwwk   \n'
        '   kWWWkkWWWk   \n'
        '   kkkkkkkkkk   \n'
    ),
    'star': (
        '       kk       \n'
        '      kwwk      \n'
        '      kwwk      \n'
        '     kwwwwk     \n'
        ' kkkkkwwwwkkkkk \n'
        ' kwwwwwwwwwwwwk \n'
        '  kwwwwwwwwwwk  \n'
        '   kwwwwwwwwk   \n'
        '    kwwwwwwk    \n'
        '    kwwwwwwk    \n'
        '   kwwwwwwwwk   \n'
        '   kwwwWWwwwk   \n'
        '  kwwWkkkkWwwk  \n'
        '  kwWk    kWwk  \n'
        '  kkk      kkk  \n'
    ),
    'heart': (
        '                \n'
        '  kkk      kkk  \n'
        ' kwwwk    kwwwk \n'
        'kwwwwwk  kwwwwwk\n'
        'kwwwwwwkkwwwwwwk\n'
        'kwwwwwwwwwwwwwwk\n'
        'kwwwwwwwwwwwwwwk\n'
        'kwwwwwwwwwwwwwwk\n'
        ' kwwwwwwwwwwwwk \n'
        '  kwwwwwwwwwwk  \n'
        '   kwwwwwwwwk   \n'
        '    kwwwwwwk    \n'
        '     kWwwWk     \n'
        '      kWWk      \n'
        '       kk       \n'
    ),
    'crown': (
        '                \n'
        '                \n'
        '       kk       \n'
        ' kk   kwwk   kk \n'
        'kwwk kwwwwk kwwk\n'
        'kwwwkwwwwwwkwwwk\n'
        'kwwwwwwwwwwwwwwk\n'
        'kwwwwwwwwwwwwwwk\n'
        'kwwwwwwwwwwwwwwk\n'
        'kwwwwwwwwwwwwwwk\n'
        'kWkkWWkkkkWWkkWk\n'
        'kWWWWWWWWWWWWWWk\n'
        ' kkkkkkkkkkkkkk \n'
    ),
    'sword': (
        '            kkkk\n'
        '           kwwwk\n'
        '          kwwwwk\n'
        '         kwwwwk \n'
        '        kwwwwk  \n'
        '       kwwwwk   \n'
        '      kwwwwk    \n'
        '  kk kwwwwk     \n'
        '  kwkwwwwk      \n'
        '   kwwwwk       \n'
        '   kWwwk        \n'
        '  kWWkwwk       \n'
        ' kWWk kkk       \n'
        'kWWk            \n'
        'kWk             \n'
        'kk              \n'
    ),
    'pickaxe': (
        '     kkkkkk     \n'
        '   kkwwwwwwkk   \n'
        '  kwwwwwwwwwwk  \n'
        ' kwwkkkkkkwwwwk \n'
        ' kkk     kwwwwk \n'
        '        kWwkwwk \n'
        '       kWWk kwwk\n'
        '      kWWk  kwwk\n'
        '     kWWk   kwwk\n'
        '    kWWk    kwk \n'
        '   kWWk     kk  \n'
        '  kWWk          \n'
        ' kWWk           \n'
        'kWWk            \n'
        'kWk             \n'
        'kk              \n'
    ),
    'shield': (
        '                \n'
        ' kkkkkkkkkkkkkk \n'
        ' kwwwwwWWwwwwwk \n'
        ' kwwwwwWWwwwwwk \n'
        ' kwwwwwWWwwwwwk \n'
        ' kwwwwwWWwwwwwk \n'
        ' kWWWWWWWWWWWWk \n'
        ' kwwwwwWWwwwwwk \n'
        ' kwwwwwWWwwwwwk \n'
        '  kwwwwWWwwwwk  \n'
        '  kwwwwWWwwwwk  \n'
        '   kwwwWWwwwk   \n'
        '    kwwWWwwk    \n'
        '     kkWWkk     \n'
        '       kk       \n'
    ),
    'chest': (
        '                \n'
        '                \n'
        '  kkkkkkkkkkkk  \n'
        ' kwwwwwwwwwwwwk \n'
        'kwwwwwwwwwwwwwwk\n'
        'kwwwwwwwwwwwwwwk\n'
        'kkkkkkkkkkkkkkkk\n'
        'kwwwwkwwwwkwwwwk\n'
        'kwwwwkwwwwkwwwwk\n'
        'kwwwwkkkkkkwwwwk\n'
        'kwwwwwwwwwwwwwwk\n'
        'kwwwwwwwwwwwwwwk\n'
        'kWWWWWWWWWWWWWWk\n'
        ' kkkkkkkkkkkkkk \n'
    ),
    'coin': (
        '                \n'
        '     kkkkkk     \n'
        '   kkwwwwwwkk   \n'
        '  kwwwwwwwwwwk  \n'
        ' kwwwWWWWWWwwwk \n'
        ' kwwWwwwwwwWwwk \n'
        'kwwWwwwkkwwwWwwk\n'
        'kwwWwwwkkwwwWwwk\n'
        'kwwWwwwkkwwwWwwk\n'
        'kwwWwwwkkwwwWwwk\n'
        ' kwwWwwwwwwWwwk \n'
        ' kwwwWWWWWWwwwk \n'
        '  kWwwwwwwwwWk  \n'
        '   kkWWWWWWkk   \n'
        '     kkkkkk     \n'
    ),
    'gem': (
        '                \n'
        '                \n'
        '   kkkkkkkkkk   \n'
        '  kwwwwwwwwwwk  \n'
        ' kwwwwwwwwwwwwk \n'
        'kwwwwkkwwkkwwwwk\n'
        'kkkkkkkkkkkkkkkk\n'
        'kWwwwkwwwwkwwwWk\n'
        ' kWwwwkwwkwwwWk \n'
        '  kWwwkwwkwwWk  \n'
        '   kWwwkkwwWk   \n'
        '    kWwkkwWk    \n'
        '     kWwwWk     \n'
        '      kWWk      \n'
        '       kk       \n'
    ),
    'key': (
        '                \n'
        '                \n'
        '                \n'
        '   kkkkk        \n'
        '  kwwwwwk       \n'
        ' kwwkkkwwk      \n'
        ' kwk   kwkkkkkkk\n'
        ' kwk   kwwwwwwwk\n'
        ' kwk   kwkkwkwkk\n'
        ' kwwkkkwwk kwkwk\n'
        '  kWwwwWk  kkkkk\n'
        '   kkkkk        \n'
    ),
    'potion': (
        '     kkkkkk     \n'
        '     kWWWWk     \n'
        '     kkkkkk     \n'
        '      kwwk      \n'
        '      kwwk      \n'
        '     kwwwwk     \n'
        '    kwwwwwwk    \n'
        '   kwwwwwwwwk   \n'
        '  kwwwwwwwwwwk  \n'
        '  kWWWWWWWWWWk  \n'
        ' kWWWWWWWWWWWWk \n'
        ' kWWWWWWWWWWWWk \n'
        ' kWWWWWWWWWWWWk \n'
        '  kWWWWWWWWWWk  \n'
        '   kkkkkkkkkk   \n'
    ),
    'book': (
        '                \n'
        '                \n'
        ' kkkkk    kkkkk \n'
        'kwwwwwkkkkwwwwwk\n'
        'kwkkkwwkkwwkkkwk\n'
        'kwwwwwwkkwwwwwwk\n'
        'kwkkkkwkkwkkkkwk\n'
        'kwwwwwwkkwwwwwwk\n'
        'kwkkkkwkkwkkkkwk\n'
        'kwwwwwwkkwwwwwwk\n'
        'kwwwwwwkkwwwwwwk\n'
        'kWWWWWwkkwWWWWWk\n'
        ' kkkkkWkkWkkkkk \n'
        '      kkkk      \n'
    ),
    'fish': (
        '                \n'
        '                \n'
        '                \n'
        '                \n'
        '    kkkkkk      \n'
        '  kkwwwwwwkk kk \n'
        ' kwwwwwwwwwwkwwk\n'
        'kwwkwwwwwwwwwwk \n'
        'kwwwwwwwwwwwwwk \n'
        ' kWwwwwwwwwkwwwk\n'
        '  kkWWWWWWkk kk \n'
        '    kkkkkk      \n'
    ),
    'tree': (
        '       kk       \n'
        '      kwwk      \n'
        '     kwwwwk     \n'
        '    kwwwwwwk    \n'
        '   kwwwwwwwwk   \n'
        '    kwwwwwwk    \n'
        '   kwwwwwwwwk   \n'
        '  kwwwwwwwwwwk  \n'
        '   kwwwwwwwwk   \n'
        '  kwwwwwwwwwwk  \n'
        ' kwwwWWWWWWwwwk \n'
        'kkkkkkkkkkkkkkkk\n'
        '      kWWk      \n'
        '      kWWk      \n'
        '      kkkk      \n'
    ),
    'warning': (
        '                \n'
        '       kk       \n'
        '      kwwk      \n'
        '      kwwk      \n'
        '     kwwwwk     \n'
        '     kwkkwk     \n'
        '    kwwkkwwk    \n'
        '    kwwkkwwk    \n'
        '   kwwwkkwwwk   \n'
        '   kwwwkkwwwk   \n'
        '  kwwwwwwwwwwk  \n'
        '  kwwwwkkwwwwk  \n'
        ' kwwwwwkkwwwwwk \n'
        ' kWWWWWWWWWWWWk \n'
        ' kkkkkkkkkkkkkk \n'
    ),
}
LETTERS = {
    'A': '.###.#...######...##...#', 'B': '####.#...#####.#...#####.', 'C': '.#####....#....#.....####', 'D': '####.#...##...##...#####.',
    'E': '######....####.#....#####', 'F': '######....####.#....#....', 'G': '.#####....#..###...#.####', 'H': '#...##...#######...##...#',
    'I': '#####..#....#....#..#####', 'J': '#####...#....#.#..#..##..', 'K': '#...##..#.###..#..#.#...#', 'L': '#....#....#....#....#####',
    'M': '#...###.###.#.##...##...#', 'N': '#...###..##.#.##..###...#', 'O': '.###.#...##...##...#.###.', 'P': '####.#...#####.#....#....',
    'Q': '.###.#...##.#.##..#..##.#', 'R': '####.#...#####.#..#.#...#', 'S': '.#####.....###.....#####.', 'T': '#####..#....#....#....#..',
    'U': '#...##...##...##...#.###.', 'V': '#...##...##...#.#.#...#..', 'W': '#...##...##.#.###.###...#', 'X': '#...#.#.#...#...#.#.#...#',
    'Y': '#...#.#.#...#....#....#..', 'Z': '#####...#...#...#...#####',
}
LETTERS['A'] = '.###.#...#######...##...#'
# From the first mines in the forest to the last ones at the volcano.
TILES = [0x8A979F, 0x47B04B, 0x3FA66B, 0x5CB535, 0x2F9C8C, 0x2B8E9E, 0x2F9E77, 0x3C7FC4, 0x3A66C9, 0x4B58CF, 0x5E4FD0, 0x6E47C8, 0x4F6B3A,
         0xB08D3F, 0xC98A2E, 0xD9A02F, 0xCC7A2B, 0xE0702A, 0xC9542B, 0xD1405E, 0xB53A3A, 0xA8324E, 0xD94A2B, 0x6B4A8E, 0x4A5561, 0x30383F]


def rgb(v): return v >> 16, v >> 8 & 255, v & 255, 255
def mix(a, b, t): return tuple(round(x + (y - x) * t) for x, y in zip(a[:3], b[:3])) + (255,)


def tile(color, border):
    """A framed square with cut corners, lighter at the top."""
    im = Picture(16, 16)
    for y in range(16):
        for x in range(16):
            edge = min(x, y, 15 - x, 15 - y)
            if (x in (0, 15)) and (y in (0, 15)): continue
            if edge == 0: p = rgb(INK['k'])
            elif edge == 1: p = mix(border, (255, 255, 255), .25 if y == 1 else 0) if y < 14 else mix(border, (0, 0, 0), .35)
            else: p = mix(mix(rgb(color), (255, 255, 255), .06), rgb(INK['k']), .28 * (y - 2) / 12)
            im.putpixel((x, y), p)
    return im


def art(im, text, left, top):
    for y, row in enumerate(text.strip('\n').split('\n')):
        for x, c in enumerate(row):
            if c != ' ': im.putpixel((left + x, top + y), rgb(INK[c]))
    return im


def letter(c, color):
    im = tile(color, mix(rgb(color), (255, 255, 255), .55))
    for shade in (1, 0):
        for i, on in enumerate(LETTERS[c]):
            if on != '#': continue
            for d in range(4):
                x, y = 3 + i % 5 * 2 + d % 2, 3 + i // 5 * 2 + d // 2 + shade
                im.putpixel((x, y), mix(rgb(color), (0, 0, 0), .62) if shade else rgb(0xFFFFFF))
    return im


def icons():
    for i, c in enumerate(LETTERS): yield c.lower(), letter(c, TILES[i])
    for name, (color, text) in ART.items():
        border = 0xF2C868 if name == 'elder' else 0xD8A9F2 if name == 'boss' else 0xA9BDCB
        yield name, art(tile(color, rgb(border)), text, 2, 2)
    for name, text in LOOSE.items(): yield name, art(Picture(16, 16), text, 0, 0)


if __name__ == '__main__':
    assert all(len(v) == 25 for v in LETTERS.values()), [k for k, v in LETTERS.items() if len(v) != 25]
    all_icons = list(icons())
    sheet = Picture(COLUMNS * 16, 64)
    for i, (_, im) in enumerate(all_icons): sheet.paste(im, (i % COLUMNS * 16, i // COLUMNS * 16))
    OUT.parent.mkdir(parents=True, exist_ok=True)
    sheet.save(OUT)
    # The order that MapIcons.java lists them in.
    print(' '.join(name for name, _ in all_icons))
