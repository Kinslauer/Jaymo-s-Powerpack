# paranoid king's lines, sketch refused line, lang key check
- **Paranoid rulers** now speak real lines on their round instead of the raw key `temper.jaymoskingdoms.paranoid.line0`
  (red over his head, as villagers shrink from him): "You. Why are you watching me?", "Keep your hands where I can see
  them.", "Who sent you? Whose coin is in your purse?", "Not one step closer. Back, I said!" (`Tempers.say`, lang
  `parts/temper.json`; the four lines were never written).
- **Selling a repeat Sketch** at the post (one of a kind already sold today) says "The post had a sketch of that already
  today. It pays nothing for this one." instead of the raw key `message.jaymoskingdoms.sketch.stale`.
- New PR check `tools/check_lang_keys.py`: every lang key in the three mods' Java (whole, glued from parts, or through a
  dialect) must have an en_us line, and its `FAMILIES` table checks every temper's lines 0-3. It found only these two
  gaps across Powers, Kingdoms and Kitchen.
- Built by CI; not played.
