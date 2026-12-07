# no more crash in Living Armor; symbiote-ridden villagers keep hunting; tendrils match a mutation's colour
- **Crash fixed**: a host in Living Armor (the thin armour before the big body) crashed the game whenever the white
  strain's bloom was shut (`WebSymbioteClient.extract` unboxed a null `WebBloom.open`).
- **Hosts keep hunting**: a mob the symbiote rides still wastes away, but quietly (`WebInhabit.waste`): no flinch, no hurt
  sound, nobody to blame, so a villager's brain (MCA's too) no longer panics and stands still. Only the wasting that kills
  it lands as a hit. A red host on the hunt forgets whatever hurts it and walks after its prey by its brain's walk target
  (`WebRedHunt`).
- **Tendril colour**: a host in one of the ported mutations (Cyanide's teal, say) lashes with tendrils in that form's
  colour (`SymbioteFormTint`); the strains' own forms (Predator, Guardian, Ravok) keep theirs.
- Built; not played.
