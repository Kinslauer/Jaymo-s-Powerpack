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
