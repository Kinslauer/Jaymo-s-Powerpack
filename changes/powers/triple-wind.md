# Triple wind, "feathers" renamed wind
- **Three times the wind** (Andy, 2026-12-17: "it runs out too quickly"): the stamina bar holds 60 instead of 20; every cost is unchanged, so each dodge, swing, block and power takes a third as much of it. Endurance still adds up to 10 (his pick).
- It refills three times as fast per point, so empty to full still takes about 7 seconds; pauses and the stop while swinging or casting are unchanged.
- A full bar is now a minute of sprinting (cost per tick unchanged); the reserve kept for a dodge grows with it. Adrenaline burns three times as fast, so it still lasts about 30 seconds.
- What holds part of the bar back (hunger, heat/Nether, drowned lungs, wounds), the golden bonus from powers, relics and heritages, the red strain and the boxer's "tiring" warning are all three times as big, the same share as before.
- The HUD bar keeps its length; each point is a thinner slice. Synced numbers widened (Feathers.pack, 7-bit fields) so the bigger values fit.
- On screen "feathers" now says wind (String trade tips, master strike lesson). The code class keeps its name.
- Classes: stamina/Feathers (SCALE), Exertion, client/stamina/FeathersHud, boxing/Boxing, core/wounds/Scars, WoundFeathers.
- Built; not played.
