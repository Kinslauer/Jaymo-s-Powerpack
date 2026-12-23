# Immersive Paintings in the art trade - easel canvases for your own pictures, sold, stolen and fenced like any work; graffiti is vandalism

- Andy (2026-12-23) has Conczin's leave to port all five of his Immersive mods, and picked on the picks page: Immersive
  Paintings (GPL-3.0-only, by Conczin / Luke100000) ships unchanged, tied into the art trade. Its picks: "Only at our
  easel: using it with a blank canvas and dyes opens his upload screen, and painting it takes the time and dyes it takes
  now" (i1); "A player's upload is a signed work like a painter's, so it sells, can be stolen and can be fenced" (i2);
  "Keep. Graffiti on a realm's walls is vandalism: a crime, and guards scrub it off" (i3); his 25 bundled pictures
  "Switch them off. They aren't Conczin's to give" (i4); frames and depth "Keep" (i5); his server settings as they are:
  anyone can upload, everyone sees everyone's pictures, unsafe pictures blurred (i6).
- **The easel** (i1): his painting and glowing painting are no longer crafted. With his mod loaded, our easel stretches
  a canvas instead of painting a random picture: the same hold-use, 5 seconds and one dye a block, and the same grade
  by Painter rank, now in sizes up to 4x4 (sneak and use the easel to pick). A glow ink sac in the pack makes it a
  glowing canvas. Hung, the canvas opens his screen as usual; only its painter can put a picture on it, only their own
  upload, and only one that fits the canvas. Then the picture is set for good (frame, material and depth can still be
  changed). His screen opens once the canvas is hung rather than at the easel itself, because his screen works on a
  hung picture.
- **Works of art** (i2): the canvas carries the painter's signed work, so the tooltip shows its grade and painter, it
  sells to nobles (who hang it on the walls round their seat), and on a realm's wall it can't be knocked off or
  changed: sneak and hold use to lift it, the same theft, stolen mark, masterwork cry, swap and fence as a vanilla work.
  Sneaking at one of his pictures no longer opens his screen.
- **Taken down** (i5): any of his pictures comes down as itself, with its work, picture, frame, material and depth,
  and goes back up the same.
- **Graffiti** (i3): spraying a picture on where a realm's law holds is vandalism (`Theft.Crime.GRAFFITI`, light, cried
  as vandalism). Seen or not, the nearest free guard of that realm walks over and scrubs it off: four seconds of
  brushing and splashes, and it is gone. Creative players and those who may take the realm's things aren't charged.
- **Bundled pictures off** (i4): set in his config at start and before every data pack load (by reflection).
- Cost: nothing per tick unless graffiti is waiting on a realm's wall; then every half second, for each one loaded, a
  look for guards within 24 blocks and a path. The waiting list only holds loaded graffiti.
- Classes: `ImmersiveArt` (new), `ImmersiveLink` (new: the only class that uses his), `Artworks` (canvas component, works
  on any hung picture), `EaselPainting`, `PaintingTheft`, `ArtDealing`, `Painters`, `Theft`, `Commandments`, `Echoes`,
  client `ProvenanceTooltips`; mixins `paintings/ImmersivePaintingItemMixin`, `PaintingEditPayloadMixin`,
  `ImmersivePaintingEntityMixin` (optional, only with his mod); recipe overrides for his painting and glowing painting.
- Built; not played. Not checked in a running game: the mixins applying, his screen refusing a picture with our
  message, nobles hanging a canvas, guards scrubbing graffiti, his bundled pictures being gone.
