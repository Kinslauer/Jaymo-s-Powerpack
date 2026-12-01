#!/usr/bin/env python3
"""
Hunter's Road 8 models (art only): the hunter's gear, the cyclebow and the alchemical forge.

Follows docs/Vanilla-Style.md (the Reason look): colours are steps of tools/vanilla_style/vstyle.py MAT ramps or the repo's
own palettes, no noise, no gradients, no half-transparent pixels, lit from above. Writes the Powers assets
(src/main/resources/assets/jaymospowers), the Kingdoms ones (plague doctor's outfit, barding) and preview sheets in
docs/previews/hunters-road-8-models/.

Run from the repository root:  python3 -I tools/gen_hr8_models.py [--only bolts,armour,plague,barding,blades,forge,cyclebow]
"""
from __future__ import annotations

import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)

from hr8_models import common  # noqa: E402

GROUPS = ["bolts", "armour", "plague", "barding", "blades", "forge", "cyclebow", "previews"]


def main(argv):
	only = GROUPS
	for i, a in enumerate(argv):
		if a == "--only":
			only = argv[i + 1].split(",")
	for g in only:
		mod = __import__(f"hr8_models.run_{g}", fromlist=["run"])
		mod.run()
	print(f"{len(common.MANIFEST)} assets")


if __name__ == "__main__":
	main(sys.argv[1:])
