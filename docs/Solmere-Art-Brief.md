# Art brief: Solmere's uniform and picture

For Codex, the art agent Andy chose. Claude checks what comes back and paints nothing. Do not hand the drawing to Claude.

## Who they are
The Solmeri left the Overworld long ago and built their cities on a heavier world the way they remembered them. They fly, are
very strong, shrug off blows, and look down on visitors. All wear one uniform. Original design: do not copy the Viltrumites'
white and grey suit from Invincible, or any other character, logo or crest.

## Design (Andy's picks, 2026-12-23: https://claude.ai/artifact/1Vd1uzQVt2MvdaeySoW6aP)
- **One people, three cuts.** Andy: "vary all 3". The same colours, materials and trim on all of them:
  - `coat`: a fitted long coat, high collar, closed on a slant across the chest, to the knee over close trousers and tall boots.
  - `suit`: a close, smooth flying suit in one piece, high collar, wide sash.
  - `court`: old court dress, a long split tabard over a close underlayer, belted.
- **Colours.** Cloth deep sea green (about #1c5155), facing pale stone (about #d8d0ba), trim dull bronze (about #a8763c). Build a
  4 to 7 shade ramp round each. The cloth leads, then the facing, and the trim is thin.
- **No mark or emblem anywhere.** They think everyone should know who they are.
- **Women** wear a longer split skirt with each cut, in the same colours.
- **Ordinary people** look alike from afar. Within a cut the four pictures differ only in collar stitching, belt, cuffs and boot tops.
- **Children**: the same uniform, plain. No bronze trim.
- **Warriors**: the same uniform with thin bronze plates over the shoulders and forearms, on the raised layer.
- **Ruler**: the coat with the colours turned round (stone cloth, sea green facing), heavy bronze trim, a mantle over the
  shoulders on the raised layer. No crown, no circlet: the hat layer stays empty in every picture.
- **Planet**: the ring is what you see first, clear and too round to be natural. A pale land in the middle, a bright blue circle
  round it, dark green islands out to the edge.

## 1. The uniform: MCA clothing
- PNG, exactly 64x64, RGBA, alpha 0 or 255 only. The standard player skin layout with WIDE (4-pixel) arms.
- A game villager is drawn as skin, then face, then this picture, then hair. So leave the head EMPTY (x 0-31, y 0-15) and
  paint NO skin: bare hands and neck stay fully transparent.
- Faces, as x,y,width,height (the villager's own right side is on the left of a front view):

| Part | Top | Bottom | Right side | Front | Left side | Back |
|---|---|---|---|---|---|---|
| Hat layer (leave empty) | 40,0,8,8 | 48,0,8,8 | 32,8,8,8 | 40,8,8,8 | 48,8,8,8 | 56,8,8,8 |
| Body | 20,16,8,4 | 28,16,8,4 | 16,20,4,12 | 20,20,8,12 | 28,20,4,12 | 32,20,8,12 |
| Right arm | 44,16,4,4 | 48,16,4,4 | 40,20,4,12 | 44,20,4,12 | 48,20,4,12 | 52,20,4,12 |
| Left arm | 36,48,4,4 | 40,48,4,4 | 32,52,4,12 | 36,52,4,12 | 40,52,4,12 | 44,52,4,12 |
| Right leg | 4,16,4,4 | 8,16,4,4 | 0,20,4,12 | 4,20,4,12 | 8,20,4,12 | 12,20,4,12 |
| Left leg | 20,48,4,4 | 24,48,4,4 | 16,52,4,12 | 20,52,4,12 | 24,52,4,12 | 28,52,4,12 |

- Second, slightly raised layer (coat skirts, plates, mantle): body at y+16 (front 20,36), right arm y+16 (front 44,36),
  right leg y+16 (front 4,36), left arm x+16 (front 52,52), left leg x-16 (front 4,52). Everything else stays transparent.
- Women: the game adds a chest box that repeats the body pixels x 18-35, y 21-26. Keep any buckle or slanted edge
  out of that area on women's pictures (close the coat's slant above or below it), or it shows twice. The raised layer has a chest box of
  its own (x 18-35, y 37-42): keep it as clear.
- Seams must meet: the edge column of a front face continues on the side face next to it, and hems run level all the way round.
- Style: `docs/Vanilla-Style.md`. Hard pixels, light from above and the top left, 4 to 7 shades for each material, under about
  60 colours in a picture. No noise, blur, gradient or black outline. Shade folds as shapes.
- Looks to match in finish, not design (`kingdoms/src/main/resources/assets/jaymoskingdoms/skins/clothing/`):
  `sky/warden_0.png`, `sky/lord_0.png`, `royal/king_0.png`. It must not be mistaken for those, `zfighter/patrolman_0.png`
  or `cordon/enforcer_0.png`.

Files, 44 in all, in `kingdoms/src/main/resources/assets/jaymoskingdoms/skins/clothing/solmeri/`, `<cut>` being coat, suit, court:
- `folk_m_<cut>_0..3.png`, `folk_f_<cut>_0..3.png` (24)
- `warrior_m_<cut>_0..1.png`, `warrior_f_<cut>_0..1.png` (12)
- `child_<cut>_0..1.png` (6): the same model made smaller, so use bigger, simpler shapes
- `ruler_m_0.png`, `ruler_f_0.png` (2)

ORDER: first round is `folk_m_coat_0`, `folk_m_suit_0`, `folk_m_court_0` and the planet (part 2), then STOP. Andy approves them
before anything else is drawn.

Check and look at each picture: `python tools/clothing_check.py <png...> --sheet out.png` (needs Pillow). It lists faults and
draws front, right, back and left views. Look at the sheet and fix what looks wrong before you call it done.

## 2. The planet
- PNG, exactly 16x16, RGBA: `docs/solmere-art/solmere_planet.png` for now. Once approved it goes into the empty cell at x 16-31, y 48-63 of
  `src/main/resources/assets/jaymospowers/textures/environment/high_sky.png` (64x64). Do not repaint or resave the other cells.
- A disc of the same 172 pixels as the other worlds: every pixel whose distance from (7.5, 7.5) is 7.4 or less.
  Opaque inside, fully transparent outside.
- Lit gently from the upper left, as its neighbours are (the lower right about half as bright). The game adds the night side.
- One land in the middle inside a round ring of sea, big wild islands past it. It must read at 16 pixels and not look like home
  (cell 48,48) or the Verdant World (cell 32,48).

## Checks on what comes back
Size and alpha; head and unused areas empty; no skin tones; seams and hems; colour count; chest box on women; front, back and side
view beside the outfits above; the disc's exact pixels; the other sky cells unchanged byte for byte. Then Andy approves.

## For the thread that builds the people
- `Uniforms.outfits` returns nothing for a baby (`isBaby`), so children need their own branch before that line.
- Each file needs a line in `data/jaymoskingdoms/skins/clothing/{male,female,neutral}.json`, profession `jaymoskingdoms:uniform`.
- Sky: Solmere's `POD_CELLS` entry in `HighSkyClient` becomes `{1, 3}`.
- The star map does not read `high_sky.png`: `ZFighterSpaceArt` draws worlds from two colours and a pattern. For the picture to
  show there too, it has to read this cell.

## 3. Their gold plates (Andy, 2026-12-24)
"they should all have a similar valor", "similar to the gold warrior plate". In a fight, gold plates grow up a Solmeri's arms from the
hand. Every one of them has it, children too, each covering more or less of the arm, in one of three plate shapes and the same gold.
Original design. Match the bronze on `solmeri/warrior_m_coat_0.png`: its ramp is #704424, #a8763c, #c99550, #e4b973. You may add
one darker line shade (about #4a2c18) and one small highlight (about #f6dfa8), and nothing else.

Drawn pixel by pixel by you, not by a noise script. `docs/Vanilla-Style.md` applies: hard pixels, light from above and the top left.
All files go in `kingdoms/src/main/resources/assets/jaymoskingdoms/textures/entity/valor/`. Existing ones there (`iron_*`, `plate_iron*`,
`scale_*`) show the layout; do not change or copy them.

**The coat under the plates**, `solmeri_0.png` to `solmeri_4.png`: 64x64 RGBA, alpha 0 or 255. The player skin layout, base layer only.
It is thin beaten gold over the arm, quieter and darker than the plates so they stand out. The four faces of an arm are side by side
(right arm x 40-55, left arm x 32-47), 12 rows from shoulder to hand (right y 20-31, left y 52-63).
How many rows it covers, counted up from the hand, by number: 0: 3, 1: 6, 2: 8, 3: 12, 4: 12.
- Always also paint the hand's end (right x 47-51, y 16-19; left x 39-43, y 48-51).
- 3 and 4 also paint the shoulder's top (right x 44-47, y 16-19; left x 36-39, y 48-51). Where that meets the hand's end (x 47 and 39), the hand's end is hidden, so
  let the shoulder's top have that column.
- 4 also creeps over the shoulders onto the body: top x 20-21 and 26-27, y 16-19; sides x 16-19 and 28-31, y 20-22; front x 20-21 and
  26-27, y 20-23; back x 32-33 and 38-39, y 20-23.
- The upper edge of 0, 1 and 2 may be uneven by one row. The pattern carries on across the four faces with no seam, and each number is the same
  drawing as the one before it with more of it showing.

**Its glowing lines**, `solmeri_veins_0.png` to `solmeri_veins_4.png`: the same size, only pure white (#ffffff) pixels, on the coat's own engraved lines
and only where that number's coat is painted. Thin and few: the game lights them in a colour.

**The plates**, `plate_solmeri_bands.png`, `plate_solmeri_scales.png`, `plate_solmeri_long.png`: 32x16 RGBA, alpha 0 or 255. A box 8x8 and 2 thick.
Paint the same 8x8 plate at x 2-9, y 2-9 and at x 12-19, y 2-9, and its edges in the dark shades at x 2-17, y 0-1 and at x 0-1 and
x 10-11, y 2-9. Nothing else. The game squeezes the 8x8 to the plate's real size, so keep to a few bold shapes:
- `bands`: a full rectangle, seen about 4.4 wide and 1.3 high. Lit top edge, dark bottom edge.
- `scales`: rounded at the bottom, corners cut away (transparent), seen about 1.6 by 1.6. A lit upper middle, a dark rim.
- `long`: a tall narrow plate with a pointed lower end, corners cut away, seen about 2 wide and 4.4 high. One ridge down the middle.

**Their rims**, `plate_solmeri_<shape>_glow.png`: the same size, only pure white, only on painted pixels of the two 8x8 faces: the plate's rim or ridge.

Check and look: `python tools/valor_check.py --sheet out.png`. It lists faults and draws an arm for each shape at each of the five sizes.
16 files in all. Draw them all, look at the sheet, fix what looks wrong, then stop. Andy approves them before they go in.
