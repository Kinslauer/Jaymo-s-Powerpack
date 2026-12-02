# stylish combat 2 - the Flourish meter and the taunt
- **Flourish meter** (`combat.Flourish`, everyone): blows that land fill it, more for every different kind of move among
  your last six (weapon and blow of the string, a shot, a power's move), half again against a foe in the air. The same
  move three times running drains it. A hit taken of 1 or more drops it to the start of the tier below; landing nothing
  for 5 s, it ebbs 5 a second. Five tiers of 100: Keen, Bold, Fierce, Peerless, Legendary.
- **What it gives**: Darktide gains 0.6 Flow a second a tier; Arsenal's cooldowns (reach, barrage, cannons, chains, not
  the ultimate) run 2 ticks faster a second a tier.
- **HUD** (`client.hud.FlourishHud`): the tier's word, a bar and five pips in the top-left rail, row 15 (under the power
  badge); only while the meter holds anything. The bar flashes on a new tier.
- **Taunt** (] wheel, new slot, `combat.Taunt`): a beckon (`client.EmotePose`) and a quip said aloud over your head
  (Kingdoms' speech; without Kingdoms, on your action bar), never the same twice until all are used: 30 for anyone, 8
  more each for Darktide and Arsenal. Hostiles within 24 blocks turn on you: one with no foe always, one fighting someone
  else 3 times in 4. A mob walking to an execution, or standing over its victim before the blow, breaks off and comes
  for you just as often (`MobExecutions#taunted`). With a foe in earshot it adds 30 to the meter (not more than every
  8 s). Every 2 s at most; not while downed.
- Compiled; not played.
