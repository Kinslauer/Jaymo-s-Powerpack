# Bloody showcase - pixel stains for everyone, jet lines, blood in water, writing in blood
Andy's picks from the "minecraft but it's BLOODY" video (2026-12-17), ideas only.
- **Stains in the pack too**: Kitchen's block-pixel stains (`client/splat`) now also hold Jaymo's Powers' blood (`StainApi`, which Powers calls by name). They last 10 minutes and dry brown over the first 4; drops of 1.0 or more leave the finest flecks, smaller ones don't.
- **Blocks**: a broken bloody block's blood falls as a few drops that splat again below; a stained door keeps its blood and turns with it as it swings; stains near the player are checked every 2 ticks (`Stains.changed/swung/fall`).
- **Jets** (`Brush.jet`): an artery's drop draws a line along the way it flew; on the floor, meeting a wall, it climbs up to 2 blocks then runs back down in drips.
- **Water** (`Water`): drops and washed-off stains (water over them) make a cloud of 2-4 puffs layered under the surface, drifting with the current for 20-30 s; the water takes a deep red tint that spreads downstream and lasts about 5 minutes.
- **Per-limb splats** (`CorpseImpacts.parts`, from `RagdollBody#impacts`): each part of a body that lands at 3+ blocks/s splats, at most 3 a tick, while the body has blood (Powers decides with Powers; alone, not bled white or bare).
- **Writing in blood** (`blood/BloodWriting`, client `Writing`): with a bottle of blood in hand (aimed at a block it writes instead of being drunk; 160 pixels a bottle) or bloodied bare hands (skinning or gutting, a bare-handed kill, or pressing a bare hand on fresh blood; 96 pixels, 3 minutes), hold use and move the crosshair. Pixels go to players within 48 blocks. Kingdoms is told every 2 s (`setOnWrite`).
- **Settings**: `/kitchenblood amount <0-200>` and `/kitchenblood opacity <30-100>` (Powers' sliders stand in for these in the pack).
- Peeled stains (blood magic, `Brush.erode`) lose pixels from the edge in, small red bits rising off them.
- Cost: stains as before (2047 at most, one quad each); up to 192 water puffs + 400 tinted blocks (2 quads each) in one batch; up to 512 Powers streaks a frame.
- Built (Kitchen, Powers, Kingdoms compile); not played.
