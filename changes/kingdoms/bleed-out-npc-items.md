# Fainted: helpers hand you food and water, and lend their waterskin
- A villager or settlement worker who wakes you from a faint and helps (Tell and help) no longer puts thirst or food
  straight into you. They hand you something from their own pack with their line: for thirst a bottle of water
  (Kitchen's clean water first), else their waterskin; for hunger the first plain food they carry. A bottle or food is
  yours to keep. An Emberborn is handed food, never water.
- A waterskin is lent. About 20 s later they ask for it back, or call after you as soon as you walk off (10 blocks);
  use it on them to hand it back, with thanks. A villager with no waterskin in their pack has their own (a full leather
  one of clean water). After 10 minutes it's given up for lost; a server restart forgets the loan too.
- With nothing on them to give, they say so (new lines by temperament) instead of the "here, drink" line.
- Searched for other places villagers feed or water a player: FaintWakers was the only one (BloodAsk, Hemomancy and the
  vampire drinks are the player's own drinking; Careers, Feasting, Herbalists and StartPerks aren't a villager giving).
- `FaintWakers`, `KitchenCompat` (waterskin and Emberborn checks), `Approaches.NOT_FOOD` shared; lang part
  `faint_handing.json`.
- Built; not played.
