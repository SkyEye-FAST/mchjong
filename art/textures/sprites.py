"""Interface sprites and built-in riichi-stick textures drawn from the photographs in photos/.

Run with Python 3, NumPy and Pillow. Each photograph is reduced to a small seamless tile and recoloured around a fixed
mean colour; the frame, groove, plaque and seal are then drawn from those tiles. The outputs replace the shipped sprites.
Their .mcmeta files record each tile size and nine-slice border, so update them when a size or border here changes.
"""
from collections import deque
from pathlib import Path

import numpy as np
from PIL import Image

PHOTOS = Path(__file__).resolve().parent / 'photos'
TEXTURES = Path(__file__).resolve().parents[2] / 'common/src/main/resources/assets/mchjong/textures'
OUTPUT = TEXTURES / 'gui/sprites'
# sprite: photograph, edge in texels, mean colour, luminance standard deviation, palette size
MATERIALS = {
    'felt': ('felt', 64, '1f4d42', 8, 10),
    'paper': ('paper', 64, 'f0e9d6', 5, 8),
    'material/bone': ('bone', 64, 'f0e9d6', 6, 7),
    'material/brass': ('brass', 64, 'dab25c', 11, 8),
    'material/jade': ('jade', 64, '2e7a62', 7, 8),
    'material/lacquer': ('lacquer_red', 64, 'ba3428', 7, 8),
    'material/lacquer_black': ('lacquer_black', 64, '2e1d14', 6, 8),
    'material/stone': ('stone', 64, '969690', 6, 7),
}
WOOD = ('wood', 64, '7a4026', 18, 12)


def colour(hex_code, alpha=255):
    return np.array([int(hex_code[i:i + 2], 16) for i in (0, 2, 4)] + [alpha], dtype=float)


def seamless(a, band):
    """Cross-fade each edge band with the opposite edge, one axis at a time, so the photograph wraps."""
    for axis in (0, 1):
        n = a.shape[axis]
        core = np.take(a, np.arange(n - band), axis=axis).copy()
        head = np.take(a, np.arange(band), axis=axis)
        tail = np.take(a, np.arange(n - band, n), axis=axis)
        w = (np.arange(band) / (band - 1)).reshape([-1 if i == axis else 1 for i in range(3)])
        # Rescaling the deviation keeps the blended band as rough as the rest instead of smoothing it.
        mean = a.mean((0, 1))
        blended = mean + ((tail - mean) * (1 - w) + (head - mean) * w) / np.sqrt((1 - w) ** 2 + w ** 2)
        index = [slice(None)] * 3
        index[axis] = slice(0, band)
        core[tuple(index)] = blended
        a = core
    return a


def material(photo, size, target, contrast, colours):
    """A seamless SIZE-texel tile with the photograph's grain around the TARGET mean colour."""
    a = np.asarray(Image.open(PHOTOS / f'{photo}.png').convert('RGB'), dtype=float)
    n = min(a.shape[:2])
    a = seamless(a[:n, :n], n // 5)
    # Scaling a 3x3 tiling and keeping the middle averages the edges with their wrapped neighbours.
    tiled = Image.fromarray(np.clip(np.tile(a, (3, 3, 1)), 0, 255).astype(np.uint8))
    s = np.asarray(tiled.resize((size * 3, size * 3), Image.LANCZOS), dtype=float)[size:2 * size, size:2 * size]
    lum = s @ np.array([.299, .587, .114])
    # The photograph's lighting falls off across the frame; removing the lowest frequencies keeps every repeat of the
    # tile equally bright, so the grid of repeats does not show.
    fy, fx = np.meshgrid(np.fft.fftfreq(size), np.fft.fftfreq(size), indexing='ij')
    low = np.real(np.fft.ifft2(np.fft.fft2(lum) * np.exp(-(fx ** 2 + fy ** 2) * (2 * np.pi * size / 6) ** 2 / 2)))
    lum = lum - low + lum.mean()
    # Keep the relative variation, drop the photograph's own tint and recolour around the target.
    relative = (lum - lum.mean()) / max(lum.std(), 1e-6)
    chroma = s - lum[..., None]
    chroma -= chroma.mean((0, 1))
    out = colour(target)[:3] + relative[..., None] * contrast + chroma * .35
    image = Image.fromarray(np.clip(out, 0, 255).astype(np.uint8), 'RGB')
    return image.quantize(colors=colours, method=Image.Quantize.MEDIANCUT, dither=Image.Dither.NONE).convert('RGB')


def save(a, name):
    path = OUTPUT / f'{name}.png'
    path.parent.mkdir(parents=True, exist_ok=True)
    Image.fromarray(np.clip(a, 0, 255).astype(np.uint8), 'RGBA').save(path)


def frame(wood, size=96, thick=4, shadow=1):
    """The wooden frame: outline, bevel and wood with the grain along each rail, then the felt's shadow under the top
    and left rails. Its nine-slice border is thick + shadow; the middle stays clear for the felt drawn underneath."""
    wood = np.asarray(wood, dtype=float)
    a = np.zeros((size, size, 4))
    line, light, dark = colour('28140a'), colour('a86040'), colour('4a2412')
    for y in range(size):
        for x in range(size):
            # The nearest side owns each pixel, which mitres the corners.
            d = {'t': y, 'l': x, 'b': size - 1 - y, 'r': size - 1 - x}
            side = min(d, key=lambda k: (d[k], 'tlbr'.index(k)))
            depth = d[side]
            if depth >= thick + shadow:
                continue
            if depth >= thick:
                if side in 'tl':
                    a[y, x] = [0, 0, 0, .4 * 255]
            elif depth == 0 or depth == thick - 1:
                a[y, x] = line
            else:
                grain = wood[y % 64, (x * 3 + 7) % 64] if side in 'tb' else wood[(x + 11) % 64, (y * 3) % 64]
                c = np.append(grain, 255)
                if depth == 1:
                    c = c * .6 + (light if side in 'tl' else dark) * .4
                if depth == thick - 2:
                    c = c * .8 + (dark if side in 'tl' else light) * .2
                a[y, x] = c
    # Darken the mitre where two rails meet.
    for i in range(1, thick - 1):
        for y, x in ((i, i), (i, size - 1 - i), (size - 1 - i, i), (size - 1 - i, size - 1 - i)):
            a[y, x, :3] *= .7
    save(a, 'frame')


def groove(size=32):
    """A cut in the felt: shadow along the top and left, the lit lip along the bottom and right. Border 3."""
    a = np.zeros((size, size, 4))
    for y in range(size):
        for x in range(size):
            top, left, bottom, right = y, x, size - 1 - y, size - 1 - x
            if top == 0 or left == 0:
                a[y, x] = [6, 18, 15, 235]
            elif bottom == 0 or right == 0:
                a[y, x] = [66, 130, 110, 150]
            elif top == 1 or left == 1:
                a[y, x] = [0, 0, 0, 90]
            elif top == 2 or left == 2:
                a[y, x] = [0, 0, 0, 38]
    save(a, 'groove')


def plaque(size=32):
    """A lacquered plaque's rim: dark outline, brass lit at the top and a faint bevel inside it. Border 3."""
    a = np.zeros((size, size, 4))
    rim_light, rim, rim_dark = colour('f0d48a'), colour('c89c4c'), colour('7a5a24')
    for y in range(size):
        for x in range(size):
            top, left, bottom, right = y, x, size - 1 - y, size - 1 - x
            depth = min(top, left, bottom, right)
            if depth == 0:
                a[y, x] = colour('120a06', 240)
            elif depth == 1:
                a[y, x] = rim_light if top == 1 and min(left, right) >= 1 else rim_dark if bottom == 1 else rim
            elif depth == 2:
                a[y, x] = [255, 255, 255, 28] if top == 2 or left == 2 else [0, 0, 0, 60]
    save(a, 'plaque')


def seal(width=72, height=38):
    """A cinnabar seal impression: the stamp's outline from the photograph, its ink recoloured to cinnabar, worn specks
    and a broken inner rule in ivory, and transparency outside the stamp. Border 6."""
    im = np.asarray(Image.open(PHOTOS / 'seal.png').convert('RGB'), dtype=float)
    red = np.clip((im[..., 0] - (im[..., 1] + im[..., 2]) / 2) / 160, 0, 1)
    ink = red > .35
    h, w = ink.shape
    # Paper reachable from the border without crossing ink lies outside the stamp.
    outside = np.zeros_like(ink)
    queue = deque()
    for y, x in [(y, x) for y in (0, h - 1) for x in range(w)] + [(y, x) for x in (0, w - 1) for y in range(h)]:
        if not ink[y, x] and not outside[y, x]:
            outside[y, x] = True
            queue.append((y, x))
    while queue:
        y, x = queue.popleft()
        for ny, nx in ((y + 1, x), (y - 1, x), (y, x + 1), (y, x - 1)):
            if 0 <= ny < h and 0 <= nx < w and not outside[ny, nx] and not ink[ny, nx]:
                outside[ny, nx] = True
                queue.append((ny, nx))
    ys, xs = np.nonzero(~outside)
    crop = (slice(ys.min(), ys.max() + 1), slice(xs.min(), xs.max() + 1))

    def small(a):
        image = Image.fromarray((a[crop] * 255).astype(np.uint8)).resize((width, height), Image.LANCZOS)
        return np.asarray(image, dtype=float) / 255

    mask, r = small((~outside).astype(float)), small(red)
    cinnabar, ivory = colour('b8322a')[:3], colour('fcf8ec')[:3]
    out = np.zeros((height, width, 4))
    # Ink density varies a little; only clear gaps in the photograph's ink become paper specks.
    density = .88 + .2 * (r - r[mask > .5].mean())
    out[..., :3] = cinnabar * np.clip(density, .78, 1.08)[..., None]
    out[(r < .45) & (mask > .5), :3] = cinnabar * .45 + ivory * .55
    inset = 4
    rule = np.zeros((height, width), bool)
    rule[inset, inset:width - inset] = rule[height - 1 - inset, inset:width - inset] = True
    rule[inset:height - inset, inset] = rule[inset:height - inset, width - 1 - inset] = True
    rule &= np.random.default_rng(3).random((height, width)) > .08
    out[rule, :3] = ivory * .92 + cinnabar * .08
    out[..., 3] = np.where(mask > .5, 255, 0)
    save(out, 'seal')


def riichi_sticks():
    output = TEXTURES / 'preset/stick'
    output.mkdir(parents=True, exist_ok=True)
    y, x = np.ogrid[:32, :384]
    dot = (x - 191.5) ** 2 + (y - 15.5) ** 2 <= 8 ** 2
    for name, surface, inlay in (
        ('ivory', 'bone', 'lacquer'),
        ('red_lacquer', 'lacquer', 'brass'),
        ('black_lacquer', 'lacquer_black', 'brass'),
        ('jade', 'jade', 'bone'),
    ):
        photo, _, target, contrast, colours = MATERIALS[f'material/{surface}']
        if surface == 'lacquer_black':
            target = '272525'
        grain = np.asarray(material(photo, 128, target, contrast, colours))
        strip = np.tile(grain[48:80], (1, 3, 1))
        photo, _, target, contrast, colours = MATERIALS[f'material/{inlay}']
        insert = np.asarray(material(photo, 32, target, contrast, colours))
        strip[dot] = np.tile(insert, (1, 12, 1))[dot]
        Image.fromarray(strip, 'RGB').convert('RGBA').save(output / f'{name}.png')


def scoring_chart_icon():
    """A 16x16 inventory icon showing a dark-oak framed scoring chart with header bar and grid rules."""
    output = TEXTURES / 'item/scoring_chart.png'
    output.parent.mkdir(parents=True, exist_ok=True)
    frame_dark = colour('28140a')
    frame_mid = colour('5a301c')
    frame_hi = colour('7a482e')
    brass = colour('dab25c')
    paper = colour('f0e9d6')
    paper_shade = colour('e2d7be')
    header = colour('9e2a22')
    header_alt = colour('1f4d42')
    ink = colour('5a4a3a')
    a = np.zeros((16, 16, 4))
    # Outer dark-oak frame (y: 2..13, x: 0..15) in parlor chart aspect ratio.
    for y in range(2, 14):
        for x in range(16):
            if y in (2, 13) or x in (0, 15):
                a[y, x] = frame_dark
            elif y == 3 or x == 1:
                a[y, x] = frame_hi
            elif y == 12 or x == 14:
                a[y, x] = frame_mid
            else:
                a[y, x] = paper
    # Brass corner inlays.
    for cx, cy in ((0, 2), (15, 2), (0, 13), (15, 13)):
        a[cy, cx] = brass
    # Top header bars: left parlor green (non-dealer), right cinnabar red (dealer).
    a[4, 2:8] = header_alt
    a[4, 8:14] = header
    # Table rows and column dividers.
    for y in (6, 8, 10):
        a[y, 2:14] = paper_shade
        a[y, 3:7] = ink
        a[y, 9:13] = ink
    a[4:12, 7] = ink
    a[4:12, 8] = ink
    Image.fromarray(np.clip(a, 0, 255).astype(np.uint8), 'RGBA').save(output)


def main():
    for name, spec in MATERIALS.items():
        image = material(*spec)
        save(np.asarray(image.convert('RGBA'), dtype=float), name)
    frame(material(*WOOD))
    groove()
    plaque()
    seal()
    riichi_sticks()
    scoring_chart_icon()


if __name__ == '__main__':
    main()
