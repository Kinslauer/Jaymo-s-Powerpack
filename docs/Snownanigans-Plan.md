# Snownanigans port: snow play for everyone, big snow for Cryo

Source: Snownanigans 1.0.0 (Anteryo Mods, MIT, CurseForge `snownanigans`; no public source, so its jar was decompiled).
Andy's asks (2026-12-24): the mod's link, then "I want to focus it on buffing cryo if possible". Picks page:
https://claude.ai/artifact/58qtyzLR8xf2dU7FfvGLyK (db `picks/andy`, `picks/andy-cryo`).

## The split (Andy picked "Middle")
- **Everyone** (Kitchen, so Vanilla+ too): scoop, throw, pack, a snow coat that slows and chills, balls rolled by hand up
  to 2 blocks, snowmen built and woken with a pumpkin, snow angels.
- **Cryo's** (Powers): freezing someone solid, giant balls (and being swallowed by one), riding snowmen, balls clashing
  in the air, avalanches. Kitchen carries the whole engine; `SnowHooks` keeps these off until Powers turns them on.

## Rules
- Snow never kills: `SnowBlow` leaves half a heart. Hand-sized balls do 1 (packed 2); from 1.2 blocks they floor people
  through Kitchen's ragdolls.
- Cold and wet go through Body Heat (`SnowCold`), not a second system. Bare hands chill when they scoop; gloves and
  gauntlets spare them. Snow melts in a warm pack and in the Nether.
- Blizzards stay Kingdoms' (his storm, storm fog and /snowwars settings aren't ported). New chunks keep his deeper snow
  (`DeepSnow`).
- No status text on screen. Shakes go through the pack's one shake system. His two barrage keys are gone: use with a ball
  in each hand. Everything works without Player Animation Library, minus the clips.
- Townsfolk take a hand-sized ball as a splat (`Splatted.soft`), never a blow. No lore.

## PRs, in order
1. **Kitchen base** (#4059): all of the above, Kingdoms' struggle bar and splat hooks, `SnowPlayTests`.
2. **Cryo looks and Snow mode** (#4064): Frostbite shows as the snow coat on the body; Snow mode builds up to frozen solid
   (never lethal); the face splat replaces Blindness; thicker shells up to double; hold V for a barrage.
3. **Snow reserve and giant ball** (#4066; `docs/cryo.md` has the numbers): cooldowns 25% faster standing in snow, hunger away from it; Sneak+R rolls a giant ball,
   1 block up to 5 at Paragon, 8 in the Blizzard (ice mode hard, snow mode soft, Ice Slide rolls it), swallowing with
   capture on the light road; allies help lift.
4. **Snowmen** (#4067): Sneak+Z wakes 1 up to 3, raises them from snow, riding, Blizzard snowmen.
5. **Clashes and the Blizzard** (#4068): ball clashes on W/A/S/D, Frost Breath in the beam clash, deeper Blizzard drifts, Sprint+X
   avalanche (every ability learned, shares Ice Wall's cooldown), slide tracks, angels count for the calling.
6. **The rest** (built; Kingdoms `SnowFights`, `SnowYards`, `SnowHands`, `MidwinterGames`, `SnowBridge`): snowmen melt as snow does, Kitchen's lie-down starts an angel, townsfolk snowball fights, children's
   snowmen, the Midwinter snowball fight and snowman contest, townsfolk help lift, gifted Cryo villagers, Snow mode hits
   count as play.

Rime gets the moves too.
