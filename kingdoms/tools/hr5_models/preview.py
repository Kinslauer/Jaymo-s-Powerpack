"""Preview sheets: rest turnarounds, labelled move strips and a uniform-scale lineup, drawn with the repo's
tools/bbmodel_bake.py + tools/bbmodel_preview.py (game-faithful poses) and kingdoms/tools/bbmodel_render.py."""
from __future__ import annotations

import json
import os
import subprocess
import sys

from PIL import Image, ImageDraw

from .common import ROOT

sys.path.insert(0, os.path.join(ROOT, "kingdoms", "tools"))
import bbmodel_render  # noqa: E402

BG = (26, 28, 34, 255)


def bake(art_path, tmp, name, drop=()):
	"""Bakes a copy of the bbmodel for tools/bbmodel_preview.py: rotation x/y turned round as the exporter does.
	The preview ignores the scale channel, so bones a move hides are dropped from the bake instead (drop=)."""
	with open(art_path, encoding="utf-8") as f:
		bb = json.load(f)
	for a in bb.get("animations", []):
		for an in a.get("animators", {}).values():
			for kf in an.get("keyframes", []):
				if kf["channel"] == "rotation":
					for dp in kf["data_points"]:
						dp["x"], dp["y"] = -dp["x"], -dp["y"]
	p = os.path.join(tmp, f"{name}_src.bbmodel")
	with open(p, "w", encoding="utf-8") as f:
		json.dump(bb, f)
	cmd = [sys.executable, "-I", os.path.join(ROOT, "tools", "bbmodel_bake.py"), p, tmp, name]
	if drop:
		cmd += ["--drop", ",".join(sorted(drop))]
	subprocess.run(cmd, check=True, stdout=subprocess.DEVNULL)


def panel(tmp, name, anim, t, idx, tex):
	out = os.path.join(tmp, f"panel_{name}_{anim}_{t:.2f}_{idx}.png")
	cmd = [sys.executable, "-I", os.path.join(ROOT, "tools", "bbmodel_preview.py"), tmp, name, out, anim, str(t)]
	if tex:
		cmd.append(tex)
	subprocess.run(cmd, check=True, stdout=subprocess.DEVNULL)
	im = Image.open(out).convert("RGBA")
	pw = im.width // 5
	return im.crop((pw * idx, 0, pw * (idx + 1), im.height))


def strip(cards, out_path, title="", cols=0):
	pad, head, lab = 10, 28 if title else 0, 22
	cw = max(c.width for _, c in cards)
	ch = max(c.height for _, c in cards)
	cols = cols or len(cards)
	rows = (len(cards) + cols - 1) // cols
	w = cols * (cw + pad) + pad
	h = head + rows * (ch + lab + pad) + pad
	sheet = Image.new("RGBA", (w, h), BG)
	d = ImageDraw.Draw(sheet)
	if title:
		d.text((pad + 4, 8), title, fill=(242, 238, 228, 255))
	for i, (lbl, im) in enumerate(cards):
		ox = pad + (i % cols) * (cw + pad)
		oy = head + (i // cols) * (ch + lab + pad) + pad
		d.text((ox + 6, oy), lbl, fill=(224, 220, 212, 255))
		sheet.alpha_composite(im, (ox + (cw - im.width) // 2, oy + lab + (ch - im.height)))
	os.makedirs(os.path.dirname(out_path), exist_ok=True)
	sheet.convert("RGB").save(out_path)
	print("rendered", os.path.relpath(out_path, ROOT))


def rest_sheet(tmp, name, tex, out_path):
	cmd = [sys.executable, "-I", os.path.join(ROOT, "tools", "bbmodel_preview.py"), tmp, name, out_path, "-", "0.0"]
	if tex:
		cmd.append(tex)
	os.makedirs(os.path.dirname(out_path), exist_ok=True)
	subprocess.run(cmd, check=True, stdout=subprocess.DEVNULL)
	print("rendered", os.path.relpath(out_path, ROOT))


def moves(art_path, tmp, key, tex, frames, out_path, title, drop=()):
	"""frames: [(label, animation, seconds, panel 0-4)]."""
	bake(art_path, tmp, key, drop)
	cards = [(lbl, panel(tmp, key, an, t, idx, tex)) for lbl, an, t, idx in frames]
	strip(cards, out_path, title, cols=4 if len(cards) > 5 else 0)


def scale_lineup(items, out_path, title, scale=7.0):
	"""items: [(label, bbmodel path, hide tuple, texture path or None)] standing on one ground line at one scale, with
	0 to 6 block rulers (16 units a block)."""
	renders = []
	for label, path, hide, tex in items:
		renders.append((label, bbmodel_render.render(path, hide=hide, yaw=32.0, scale=scale, tex=tex)))
	gap, top, bot = 22, 36, 34
	max_h = max(im.height for _, im in renders)
	total_w = sum(im.width for _, im in renders) + gap * (len(renders) + 1) + 56
	blocks = int(max_h / (16 * scale)) + 1
	total_h = max(max_h, int(blocks * 16 * scale)) + top + bot
	sheet = Image.new("RGBA", (total_w, total_h), (32, 35, 42, 255))
	d = ImageDraw.Draw(sheet)
	ground = total_h - bot
	for blk in range(0, blocks + 1):
		y = int(round(ground - blk * 16 * scale))
		if 8 <= y < total_h:
			d.line([(44, y), (total_w - 12, y)], fill=(90, 96, 110, 255) if blk == 0 else (56, 62, 74, 255))
			d.text((8, y - 6), f"{blk}b", fill=(185, 192, 205, 255))
	d.text((12, 10), title, fill=(240, 236, 226, 255))
	x = 56
	for label, im in renders:
		sheet.alpha_composite(im, (x, ground - im.height + 4))
		d.text((x, ground + 10), label, fill=(224, 220, 212, 255))
		x += im.width + gap
	os.makedirs(os.path.dirname(out_path), exist_ok=True)
	sheet.convert("RGB").save(out_path)
	print("rendered", os.path.relpath(out_path, ROOT))
