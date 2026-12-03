"""Rasterizes the Forza Optimizer "F" logo (same shape as installer/ui/assets/logo.svg) into a PNG."""
import sys
from PIL import Image, ImageDraw

F = [(48.8, 25.8), (117.9, 22.8), (109.8, 41.1), (67.1, 43.5), (62, 57.3), (99, 55.9), (92.1, 73.6), (54.9, 75.6),
     (42.7, 105.1), (20.3, 112.2)]

def render(size):
    ss = 8
    big = size * ss
    k = big / 128.0
    img = Image.new("RGBA", (big, big), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    d.rounded_rectangle([0, 0, big - 1, big - 1], radius=28 * k, fill=(11, 11, 13, 255))
    d.polygon([(x * k, y * k) for x, y in F], fill=(255, 255, 255, 255))
    return img.resize((size, size), Image.LANCZOS)

render(int(sys.argv[2])).save(sys.argv[1])
