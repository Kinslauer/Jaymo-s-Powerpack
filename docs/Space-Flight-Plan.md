# Space flight: fly off the top of the sky to the far worlds

Andy (2026-11-29): "study these mod's space travel ... so that we can access new planets with sufficient experience,
flight, and being on the upper atmosphere layer."

Source studied: the Black Panther Mod 1.0.0 jar (author Riley, CC0-1.0 by its `fabric.mod.json`), decompiled from
`blackpanther/cosmic/CosmicTravel`, `CosmicDimensions` and `item/cosmic/CosmicRebreatherItem`. The CurseForge link given
(buders-lanterns) wasn't opened. The jar in Temp DL is the Black Panther Mod, and that is where the space travel is.

## How the Black Panther Mod does it

| Step | What happens | Numbers |
|---|---|---|
| Leave | In the Overworld at `y >= 320` you go to `deep_space` at `y = 140`, same x/z. The crossing waits 6 ticks so the client plays its transit effect, and your momentum carries over. | `ascend`, 6-tick delay, then a 40-tick cooldown |
| Prewarm | From `y >= 260` it puts a chunk ticket in deep space under you, so the jump lands in loaded chunks without a hitch. The same is done before every other crossing. | radius 2, every 20 ticks |
| In space | Every living thing gets -78% gravity and -78% fall damage (attribute modifiers). Every 2 s you take 2 damage unless you have life support: a sealed suit, the Enigma Force, or a Cosmic Rebreather in your inventory. | `lowGravity`, `vacuum` |
| Fall home | Below `y = -20` in space you drop into the Overworld at `y = 305` heading down. You then have 600 ticks of landing protection: no fall damage, plus a landing shock effect. | `reenter`, `LANDING_TICKS = 600` |
| Planet | In deep space there's a fixed orbit point. Fly within 45 blocks of it and a 24-tick entry sequence (effects, rising sound) puts you at the planet's arrival point, with slow falling and landing protection. | `startEntry`, `KLYNTAR_ORBIT`, `ENTRY_TICKS = 24` |
| Leave the planet | On the planet at `y >= 300` you go back to deep space, 80 blocks out from the orbit point and pushed away from it. | `launch` |

It has no experience gate. Flight is implied only because you have to get up to `y = 320` somehow.

## What we already have

- `high_sky`, the top band of the stacked Overworld (`ZFighterHighSky`). It has thin air (ki to breathe, otherwise you
  choke) and raider ambushes.
- Six far worlds as dimensions: `moon`, `rustfall`, `glacia`, `cinder`, `maw`, `verdant_world` (`FarWorld`, `FarWorlds`).
  They're reached today only by the space pod (`ZFighterPodTrip`) through the star map, once a world's chart is read (`Sky`, `Charts`).
- Client art: `HighSkyClient` (the planet's curve, worlds hanging close), `SkyPlanets`, `ZFighterSpaceArt`,
  `ZFighterFlightScreen`.

## Proposed: the Black Panther Mod's crossing, on our high sky

1. **The gate.** Near the top of `high_sky` (`Stacked.maxY(server, HIGH_SKY)` less a margin) a player who meets all three
   conditions crosses to a far world:
   - **airborne:** anything that gets you up there, power flight, an elytra or a mount;
   - **in the upper atmosphere:** in `high_sky` itself (so only stacked One Dimension worlds have it, as the pod's ambush does);
   - **enough experience:** the destination world's XP level threshold (see Andy's answers).

   Anyone who fails a condition is held under the ceiling and told why on the action bar, in the same style as BP's warnings.
2. **Where to.** Whichever far world you're facing, any of the six (arriving marks its chart read, `Charts`). Each world gets
   a fixed place on the sky (`SkyPlanets` already gives them one). Fly at it for about 24 ticks of entry, as BP's `startEntry`
   does, then arrive high over that world's landing with slow falling and 600 ticks of landing protection.
3. **Seamless.** Put a chunk ticket at the destination from the moment you're within about 60 blocks of the gate, as BP's
   `prewarm` does. Carry momentum across. Add a cooldown after each crossing so you don't bounce straight back.
4. **Coming back.** Flying up past a far world's own sky ceiling (or the build height) brings you down into `high_sky`
   over home, with landing protection. Falling out of `high_sky` already drops you down the stack.
5. **Air.** Keep the high sky's thin air for the crossing. On the far worlds, their current rules stand.

## Andy's answers (2026-11-29)

- **Experience:** vanilla XP levels, a threshold per world: nearer worlds need less, farther ones more. Suggested, not yet
  confirmed: the Pale Moon 15, Rustfall and Glacia 25, the Verdant world 30, Cinder 35, the Maw 40.
  Taken out again (Andy, 2026-12-29: "remove the level required to touch down on planets"): any level lands anywhere.
- **Flight:** anything airborne counts, mounts and elytras included.
- **Charts:** a chart isn't needed first. Every far world can be flown to, and arriving counts as reading its chart.
- **Pod:** keep both. The pod trip stays alongside flying out.

Status: plan only, to build later (Andy, 2026-11-29).
