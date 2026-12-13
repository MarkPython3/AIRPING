# Redraws public/beachplease-2026.png as a night map (public/map-dark.webp) for the dark
# dashboard: same size and pixels, so every zone coordinate still lines up.
# Grass goes near-black, walkways a lit grey, buildings graphite with a faint edge, and
# the white glyphs inside pins and buildings stay readable. Run: python3 scripts/night-map.py
import cv2, numpy as np

a = cv2.imread("public/beachplease-2026.png")
hsv = cv2.cvtColor(a, cv2.COLOR_BGR2HSV).astype(np.float32)
h, s, v = hsv[..., 0], hsv[..., 1], hsv[..., 2]
gray = cv2.cvtColor(a, cv2.COLOR_BGR2GRAY).astype(np.float32)
grass = (s > 18) & (h > 25) & (h < 95) & (v > 120)
path = (~grass) & (gray > 205)
dark = gray < 110
mid = (~grass) & (~path) & (~dark)
out = np.zeros_like(gray)
out[grass], out[path], out[mid], out[dark] = 9, 25, 17, 31
glyph = (gray > 200) & (cv2.dilate(dark.astype(np.uint8), np.ones((5, 5))) > 0) & ~grass
out[glyph] = 112
out = cv2.GaussianBlur(out, (3, 3), 0)
edges = cv2.Canny(dark.astype(np.uint8) * 255, 50, 150) > 0
out[edges] = np.maximum(out[edges], 50)
pe = cv2.Canny(path.astype(np.uint8) * 255, 50, 150) > 0
out[pe] = np.maximum(out[pe], 33)
o = np.clip(out, 0, 255).astype(np.uint8)
rgb = cv2.merge([np.clip(o * 1.04, 0, 255).astype(np.uint8), o, np.clip(o * 0.98, 0, 255).astype(np.uint8)])
cv2.imwrite("public/map-dark.webp", rgb, [cv2.IMWRITE_WEBP_QUALITY, 88])
