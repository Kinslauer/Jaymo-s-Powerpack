# The other eight sigil wreaths and their powers
- All nine wreaths can fall in a star now, still one of each in the world. Each has its own icon, its powers on the skill bar, something it does by
  itself, and its suit.
- **Verdant Resolve**: every power costs a quarter less. Steadfast, Force Blast, **Aegis** (a dome you can see, and foes' shots break on it), Ground Slam.
- **Crimson Wrath**: you hit harder the more you're hurt. Cinder Plasma, Eruption, Raging Charge, Plasma Burst. All of them burn foes and never your side
  or the ground. Bonded, it won't come off (the clinging curse, which a priest can lift), but it lets go near somebody wearing Azure Hope.
- **Amber Dread**: Terror (they run), Cage (bars of lightning), Dread Spikes, Searing Fear.
- **Ochre Avarice**: Covet (never what another player threw down or died with), Plunder (never from a player), Hoard (two golden echoes fight for you), Grasp.
- **Indigo Mercy**: fills quickly near a lit beacon. Blink (only where you'd fit), Exchange, Rescue, Solace.
- **Violet Devotion**: your side mends and hits harder near you. **Crystal** (shut in till it breaks), Enthrall, Devotion, Embrace.
- **Ashen Eclipse**: you never drown or wither. Drain, Rise (three of the dead obey you), Reap, Harvest, **The Long Dark** (the sky goes dark).
- **Starlight Dawn**: turns a death away while it has the charge. Life, Purge, Bloom, Radiance, **The First Dawn**. It only works for one who has worn
  each of the seven colours, or one of the Solmeri, and only falls while somebody like that is on.
- With any wreath on you can breathe under water, for a little of its charge.
- **Five ranks**: Faltering, Steady, Steadfast, Unbroken, Indomitable, at 0, 1, 3, 8 and 20 hours worn. Each makes that wreath 6% stronger and its
  powers 5% cheaper, for you alone. The tooltip shows it.
- **Wreaths near each other** (16 blocks): Mercy and Devotion on one side lift each other by a fifth, Dawn and Eclipse halve each other, Hope takes a
  quarter off Wrath and slowly fills a friend's Resolve.
- The great ones are never held, swapped, enthralled, scared off or reaped outright. Players are never enthralled or reaped outright, and are
  held for less time.
- Code: `wreaths/WreathKit` and one class for each wreath, `WreathWork` (sides, aim, blows), `WreathHolds` (caged, crystal, running, calm),
  `WreathAllies` (who fights for a wearer; `mixin/WreathTargetMixin`), `WreathRanks`, `WreathShapes` and `client/wreaths/WreathShapesClient`.
- Cost: on the server a look at each player a second, and only what's standing is looked at each tick (domes, holds, allies). On the client a dome
  is 384 quads (128 in low-end mode), a cage at most 200, spikes 72, a crystal 60, and nothing with none up.
- Game tests: `EightWreathTests`, `HopeWreathTests`. Not played, and not tried with low-end mode or shaders on.
