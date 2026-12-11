#!/usr/bin/env python3
"""Genera docs/informe/APIVANCE_Presentacion.pptx a partir de las diapositivas renderizadas (1920×1080)
y de las notas del orador de cada slide (docs/informe/presentacion/project/slides/*.html)."""
import json
import os
import re
import sys
from html import unescape

from PIL import Image
from pptx import Presentation
from pptx.util import Emu

HERE = os.path.dirname(os.path.abspath(__file__))
DOC = os.path.dirname(HERE)
DECK = os.path.join(DOC, "presentacion", "project")
RENDERS = sys.argv[1]  # carpeta con part0.png, part1.png, part2.png (7 diapositivas cada una)
OUT_IMG = os.path.join(DOC, "presentacion", "diapositivas")
os.makedirs(OUT_IMG, exist_ok=True)

order = json.load(open(os.path.join(DECK, "deck.json"), encoding="utf-8"))["order"]
slides = []
for k in range(3):
    im = Image.open(os.path.join(RENDERS, f"part{k}.png")).convert("RGB")
    for i in range(im.height // 1080):
        slides.append(im.crop((0, i * 1080, 1920, (i + 1) * 1080)))
slides = slides[: len(order)]
assert len(slides) == len(order), (len(slides), len(order))

prs = Presentation()
prs.slide_width = Emu(12192000)   # 16:9, 13,333 in
prs.slide_height = Emu(6858000)   # 7,5 in
blank = prs.slide_layouts[6]
for n, (sid, img) in enumerate(zip(order, slides), start=1):
    path = os.path.join(OUT_IMG, f"{n:02d}_{sid}.png")
    img.save(path, optimize=True)
    s = prs.slides.add_slide(blank)
    s.shapes.add_picture(path, 0, 0, width=prs.slide_width, height=prs.slide_height)
    html = open(os.path.join(DECK, "slides", f"{sid}.html"), encoding="utf-8").read()
    m = re.search(r"<aside>(.*?)</aside>", html, re.S)
    if m:
        s.notes_slide.notes_text_frame.text = unescape(re.sub(r"<[^>]+>", "", m.group(1))).strip()
out = os.path.join(DOC, "APIVANCE_Presentacion.pptx")
prs.save(out)
print(out, len(order), "diapositivas")
