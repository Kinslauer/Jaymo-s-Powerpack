# HUD layout (pack 0.19.79)

Andy (2026-11-03): "rework the hud so nothing is clashing, there are alot of new elements now, so everything needs to
feel coherent". Every HUD piece of Powers, Kingdoms and Kitchen that isn't a full-screen wash (vignettes, veins,
curtains, film bars) is placed by one of eight zones. Previews: project files `art-overhaul/hud-rework/` (`hud-before.png`,
`hud-after.png`, `hud-zones.png`, `mock.py` draws them with the same maths).

## How it works
- `client/hud/HudZones` (Powers; Kingdoms and Kitchen keep identical copies in their own `client/hud/`, since the mods
  don't depend on each other). They share one table through Fabric Loader's object share (`jaymos:hud_zones`).
- A piece calls `HudZones.place(zone, id, row, width, height)` on each frame it draws and draws at the corner it gets
  back. `null` means a film hides the HUD: don't draw.
- Lower rows sit nearer the zone's anchor; pieces in the same row sit side by side. Positions come from every piece
  seen in the last 150 ms, so draw order between mods doesn't matter and nothing needs to know when anything else shows.
- A piece that fades away calls `HudZones.rest(...)` while it is gone: it takes no room, but `/hudmove` still lists it.
- Films call `HudZones.hideFor(ms)` every frame they hide vanilla's HUD.
- `client/hud/HudStyle`: the kit, one look for the three mods (Andy's UI overhaul picks, 2026-12-30), generated from
  `tools/ui_style/HudStyle.java.txt` by `tools/ui_style.py` (never hand-edit the copies). Two HUD styles, the player's pick
  (`HudStyle.VANILLA`; Settings page "HUD style", `/hudlook`, file `config/jaymospowers-hud-look`, else the texture look):
  ours = warm plates (`PLATE`, `PLATE_SOFT` behind text) framed by a 1 px bronze `LINE` with corner `TICK`s, and six
  colours (`TEXT` ink, `DIM`, `GOLD`, `WARN` red, `TEAL`, the line); vanilla = the game's tooltip box and text colours.
  Frame a card or panel with `HudStyle.plate(g, x, y, w, h)` (or pass `LINE`/`RIM_DIM` as the rim); a ready chip rims in
  its power's colour (a power's colour only on its own chips). 20 px chips 2 apart, flat 3 px bars over a faint track,
  shadowed vanilla text, `HudStyle.TITLE` (Jacquard 24) only for title cards, place names and screen titles, and
  `fade`/`slide` for the 0.15 s, 4 px way in and out. Never hard-code a plate, gold or red in a HUD piece.
- Screens share the kit's look per menu look (picks k1-k4; Settings "Menu look": Reason, Charcoal or Vanilla light). On
  Reason, `UiStyle`/`Ui`/`KitchenUi` (from `tools/ui_style/core.java.txt`) draw `panel`, `window` and `frame` as the kit's
  plate (warm `PANEL`/`WINDOW_BODY`, a 1 px bronze `FRAME` line, `TICK` corner brackets, no stripe), use the kit's ink,
  gold, red and teal (`GOOD` is teal there), and set titles in the title lettering at half size (`title`, `titleCentred`,
  and `header`). Charcoal and Vanilla light keep vanilla's windows and colours. Never hard-code a panel or gold on a screen.
- Other mods (pick m1): `packlook/DarkPanels` repaints their light grey panels in the window tones on the dark looks (JEI's
  panels and tabs, Trinkets' pop-ups, the inventory, voice chat and the others it lists), and on Reason Fancy Toasts' default
  toast. Item tooltips on Reason are the kit's plate (vanilla's tooltip sprites in `resourcepacks/vanilla_style`, written by
  `tools/gen_hover_box.py`). Jade's theme is `jaymospowers:kit` with our HUD style (`JadePreset`). TaCZ is left as it is.
- `client/hud/PowerDock`: the power's own block is the right dock's row 10; powers put their chip row on its bottom
  edge with `PowerDock.origin(CHIP)` and their lines over it. `PowerClient.hudHeight` (default 48) sizes the block.

## HUD-less play and Glance
Andy's UI overhaul picks (2026-12-30, d2, d3, l2, l3, e2, m2, n1, n2). While "Hide the HUD until it matters" is on (Settings,
`/autohud`; Powers' `client/hud/Glance#hudless`, shared as `jaymos:hudless`):
- The pieces in `HudZones.QUIET` (power badge, power block, power controls, nanite hints, stomach, party, kin sense) and
  HudBars' gauges (focus row 5) wait out of sight. A piece shows for 3 s after its number changes: pass the number to
  `HudZones.place(zone, id, row, w, h, value)`, or call `HudZones.poke(id)`. All show while Glance is held.
- Glance: hold Caps Lock (`Glance.fade()`, shared as `jaymos:glance`). It also peeks Auto HUD's bars up, lets the effect
  icons, Jade's panel and Ember's Atlas's coordinate lines show, and puts the place and coordinates under the eye (top row 40).
  Auto HUD doesn't watch effects (`Glance.quietEffects`): a running one would keep every bar up for good.
- `client/hud/BodyBlock` (our HUD style only): health, armour, food, thirst, wind and warmth, bottom-left corner. It takes over
  vanilla's rows and the rows mods hang on them; they read `jaymos:body_block` to step aside. Kitchen shares its readings
  (`jaymos:body_readout`), Kingdoms a vampire's blood (`jaymos:body_food`).
- `client/hud/LookWord`: one word under the crosshair (below row 1) after half a second, in place of Jade's panel.
- A new piece that only shows a number belongs in `QUIET`; one you act on (a charge, a struggle, a timing) doesn't.
- Downed (`DownedHud.down()`, shared as `jaymos:downed`): every zone hides, and so do vanilla's hotbar, bars, crosshair,
  effect icons and chat, plus Jade and the tip cards. Only the grey, the heartbeat, the action-bar line and Kingdoms'
  `DownedSubtitles` show.

## Zones and rows
| Zone | Anchor | Rows |
|---|---|---|
| `DOCK_RIGHT` | right of the hotbar from cx+121, stacks up, left-aligned | 10 power block · 20 Flame Avatar · 30 beam-clash panel · 40 riding · 41 dragon · 50 Rig panel |
| `DOCK_LEFT` | left of the hotbar ending at cx-122, stacks up, right-aligned | 5 Spell Engine's skill bar (RPG Series class skills and Weapon Forms, Kingdoms `SkillBarDock`) · 10 stomach · 15 valor · 20 symbiote arm · 30 body row: stance, wounds doll, body heat (only while hot, cold, heading there or holding a thermometer), wetness (Kitchen, while wet) |
| `FOCUS` | centred, bottom at H-76 (over the action-bar line), stacks up | 4 stamina bar and poise pips (`FeathersHud`; Kitchen's own wind bar takes row 5 without Powers) · 5 drawn gauges (`HudBars`: ink, heat, fuel...) · 10 struggles (seizure, symbiote) · 11 Grue line · 15 ape rage · 20 forms belt · 30 spirit line, Reaper line (shows when the Toll changes or bodies come near, then fades) · 40 clash timing |
| `ABOVE` | centred, bottom at cy-12, stacks up | 20 the power's charge bar · 21 a second power bar · 25 Chrono combo · 30 Ember heat · 31 Heritage charge |
| `BELOW` | centred, top at cy+10 (cy+20 while vanilla's attack indicator shows there), stacks down | 1 the look-at word (`LookWord`) · 10 guard · 11 the wind bar in a fight (`FeathersHud`) · 20 finisher bars · 21 drawn holds, marks and Will clash (`HudBars`) · 30 Chrono roll pips · 40 horse tag / wild stats · 50 smithing · gem cutting · mortar / stir bar (only one shows at a time) |
| `INSPECT` | left edge cx+48, top cy-4, stacks down | 10 forms chain · 20 alchemy lens · 30 Z Fighter scouter · 40 context keys |
| `TOP` | centred, top at y 6 or under whatever boss bars and the experience meter take (`reserveTop`, set by `SkillMeter`), stacks down | 5 locked foe's posture (Powers `PostureBar`), with their name and health over it if turned on in Settings (`FoeHealth`, off by default; never for one with a boss bar) · 8 the few words after a deed that weighs (Kingdoms `DeedWordsClient`, fades after four seconds) · 10 awareness eye with its noise and light · 40 Glance's place and coordinates |
| `RAIL` | top-left x 4, top 112 under Xaero's minimap (4 without it), stacks down | 10 power badge · 15 Flourish meter (Powers `FlourishHud`: tier word, bar and pips, only while it holds anything) · 15 goal box (Kingdoms `QuestClient`: one goal, fades when nothing has changed) · 16 a small lesson and its ticks (Powers `LessonBox`, fades after 45 seconds with nothing new; while a drill-yard lesson runs, that lesson's step and count instead) · 20 kin sense · 30 party · 40 move hints (Powers `MoveHints`: what Jump, Sneak and Sprint do in the move you're in, fades when it ends) |

On a narrow screen (less than 150 gui px right of the hotbar) both docks move over the hotbar (bottom at H-76) and the
focus band goes over them.

The experience meter (Kingdoms `SkillMeter`) is first at the top middle, over the `TOP` zone: it drops in at y 6 (under vanilla's boss
bars when any show) when a skill pillar or a job gains experience, and slides back out. It hides with films. Powers' mastery and Z Fighter training reach it through the object share
(`jaymos:skill_meter`, Powers `MeterFeed`).

Left where they were: vanilla-style icon rows (thirst), 
crosshair marks (Gravity lift, Web reticle, Resonance ring, lock-on brackets, aim crosshair), Web's spider-sense
bolts, full-screen washes, the film bars and what films draw inside them.

These also keep their own spot, because each belongs to something on screen that isn't the hotbar or the crosshair. They
take their plate, gold and red from `HudStyle`, so only the place differs:

| Piece | Where | Why not a zone |
|---|---|---|
| Tip card (Powers `TipCard`) | top right, 4 px in | where Minecraft's toasts go; first-time tips, one at a time |
| Quest tracker (Kingdoms `QuestClient`) | right edge, under the effect icons | a standing list, taller than any zone row |
| Own speech line (Kingdoms `OwnSpeechHud`) | centred over the hotbar | it is what you said, where chat would be |
| Spirit barrage beat (Kingdoms `BarrageClient`) | over the clash film's tug bar | part of a film: the beat square, your tap's timing and what came of it |
| Fishing cast and tension bar (Powers `FishingRealClient`) | centred, 40 px up from the bottom | only while a rod is in use; should move to `FOCUS` next |
| Boxing blur setting line (Powers `BoxingClient`) | bottom right corner | a one-line setting readout, not a status |
| Downed and limbo (Powers `DownedHud`, `LimboHud`) | screen centre | take the whole view while you are down or dead |
| Heart crystal run (Powers `HeartHud`) | under vanilla's health bar | an extra run of the health bar itself |
| Familiarity (Kitchen `FamiliarityHud`) | 12 px under the crosshair | the animal you are looking at; only while you look |

A new piece that isn't one of these kinds goes in a zone.

## Which notice to use
| What happened | Use |
|---|---|
| Experience gained, a level reached | the experience meter and its low toast (`SkillMeter.show`; from Powers, `MeterFeed`) |
| A milestone: an ability, rank, form or title earned | the fanfare (Powers `Milestones`, Kingdoms `Fanfare`) |
| Something to learn once (a first-time tip) | a tip card (Powers `TipCard.show`) |
| News from the world or from someone | Tidings; a speaker's own words go in a speech bubble |
| An action that failed, or a state while a key is held | the action-bar line |

Never Minecraft's own toast (`SystemToast`), and nothing new in plain chat.

## Adding a piece
Pick the zone by what it is (an ability or mount: right dock; your body: left dock; a struggle or stance strip: focus;
a charge: above; a timing or target readout: below; a look-at readout: inspect; standing status: rail), add its row
to the table above, and draw with `HudStyle`. Never pick a fixed screen position.

## Known
- Z Fighter's HUD editor still measures Spirit Bomb, Ki Wave, ape rage and scouter from their old fixed spots, so a
  custom scale pivots about the old spot (an offset still works).
- Xaero's minimap size isn't read; the rail starts at 112 gui px, which fits its default size.
