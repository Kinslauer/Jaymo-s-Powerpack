---
type: picklist
source: Shockfront transcript supplied by Andy
licence: unknown, ideas only
status: waiting-for-picks
created: 2026-12-30
tags: [inbox, picklist, incursion, pangaea]
---

# Two worlds, one Pangaea pick-list

Two things stay fixed. You can still shatter a planet before contact. If worlds collide, their crusts break open, fold together and glow through a cloud of rock vapour. The fragments rain back into one cooling Pangaea, leaving no new moon or rings. These are design choices for our pack. The transcript supplies ideas only.

## Questions

### How can someone without flight reach the other world? ^crossing
This decides what happens to the upward pull. You can still choose ground disasters separately.
- (*) **Keep a crossing high above the ground in the final minutes** ^high
  Build up from a peak and jump across the divide. Gravity turns you toward the other world only after you pass the line. Nobody gets pulled off a street.
- ( ) **Stay grounded all the way to impact** ^ground
  Retire the upward surges, floating turf and rising rain. Bring a pod, arrange a ride or use flight to cross.
- ( ) **Keep the full upward pull** ^rise
  Rain rises, chunks of land tear free and the last surges can carry you across. Keep this even if you add quakes.

### How heavy should Pangaea feel after it cools? ^gravity
Each region keeps its own sky, heat and difference in weight. The multiplier lasts while the worlds are joined.
- (*) **Add 20% to each region's gravity** ^medium
  Give jumps a little less reach and make heavy regions harder to cross.
- ( ) **Add 40% to each region's gravity** ^strong
  Take the transcript's full increase even on already heavy ground. Everyday climbs may need steps.
- ( ) **Keep each region's original gravity** ^local
  Crossing a border still changes your weight. Home terrain feels familiar.

## 1. The approach

- [ ] **Let the world crawl closer, then fill the sky in a rush** `M` ^ip-rush
  Halfway through the four-day fall, less than a fifth of the gap has closed. In the last minutes you can watch the horizon disappear.
  For us: Give Incursion and FallingWorldClient the same curve. Keep delays, rewinds and each incoming world's own clock.
  Notes:

## 2. Under the falling world

- [ ] **Feel lighter only near the end** `M` ^ip-light
  A familiar jump carries you a little farther, then much farther in the last moments. Your feet still come down unless you chose an upward pull above.
  For us: Ease Footing toward half weight and briefly a quarter. Leave the direction of pull to Upfall and Crossing.
  Notes:

- [ ] **Turn scattered tremors into continuous shaking** `M` ^ip-quake
  The first rumble gives you time to move. By the end the ground barely settles between shocks.
  For us: Scale Earthquakes with proximity and use Shakes for the camera.
  Notes:

- [ ] **Shake loose hillsides and snowfields** `M` ^ip-slides
  A mountain pass can bury the road just when everyone is heading inland.
  For us: Trigger Avalanches on vulnerable slopes near players, even if the quake row is off.
  Notes:

- [ ] **Send waves through coastal towns** `M` ^ip-waves
  Water draws back from the harbour before a surge crosses the docks. High ground buys time.
  For us: Use Tsunamis for individual waves, separate from the changing tide below.
  Notes:

- [ ] **Drive gales across exposed ridges** `M` ^ip-gales
  You can hear the wind building. A sheltered valley becomes a better route than a bare hilltop.
  For us: Use the wind from Hurricanes, aimed toward the approaching world along the ground.
  Notes:

## 3. If you break it first

- [ ] **Make a late shatter rain dangerous fragments** `L` ^ip-debris
  Break it early for scattered strikes and Star Metal. Wait until it fills the sky and falling rock can crater a town even though you stopped the merger.
  For us: Let Endings pass the remaining gap to a capped series of Bolides. Keep the salvage.
  Notes:

- [ ] **Make deflection cheaper than destruction** `M` ^ip-cost
  A team with dwindling strength can still push the world away when it can no longer afford to break it.
  For us: Tune the two thresholds separately in the incursion response, keeping shattering possible.
  Notes:

## 4. The last ten seconds

- [ ] **Spread white fire across the sky before contact** `M` ^ip-white
  A bright seam races across the sky as the atmospheres meet. Leave the ground and escape routes visible.
  For us: Time a single sweep to Impact, with a simpler sky tint in low-end mode.
  Notes:

- [ ] **Scorch anyone caught outdoors** `M` ^ip-heat
  Exposed ground and trees can catch fire. A roof protects you from the heat while the sky burns.
  For us: Check overhead cover during the last seconds and limit new fires per tick.
  Notes:

- [ ] **Let the impact wave reach bunkers and the far side** `L` ^ip-wave
  The ground hits first beneath the collision. A distant mine buys seconds, but the shock still reaches you through stone.
  For us: Change Impact's sky check for the wave alone. Delay the hit by distance on both worlds.
  Notes:

## 5. Watching Pangaea form

- [ ] **Make the cooled planet look about 20% wider from space** `M` ^ip-size
  From a pod, watch the molten globe swell, then cool into a world visibly larger than home. The molten merger happens either way.
  For us: Match the final WorldsBurst silhouette to the globe in PodSpace. Keep the existing playable land scale.
  Notes:

## 6. Living on Pangaea

- [ ] **Make falls and throws feel the extra weight** `M` ^ip-throw
  A drop you used to shrug off hurts more. A thrown object lands short of the same mark.
  For us: Read the regional weight from PangaeaRules and apply the chosen increase once.
  Notes:

- [ ] **Count the heavier pull toward Z-Fighter training** `M` ^ip-training
  Train harder on the joined world. With original gravity selected, only naturally heavy regions give the extra benefit.
  For us: Feed local gravity into the existing training calculation without stacking a second bonus.
  Notes:

## 7. Moons and tides

- [ ] **Send the moons off their usual paths** `M` ^ip-moons
  Watch the moons drift from their expected positions over the two threatened worlds. The sun and distant star map stay steady.
  For us: Scope the change to the worlds in the incursion and preserve lunar events in Moons.
  Notes:

- [ ] **Make high tide climb farther inland each day** `L` ^ip-tides
  A road dry yesterday is underwater today. Check the tide tables to choose when to move supplies.
  For us: Have TideTables report the same changing water level the coast uses. This rise works independently of sudden waves.
  Notes:
