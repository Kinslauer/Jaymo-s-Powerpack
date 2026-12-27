# Porbeagle, oceanic whitetip, tiger shark, shark bites and pups in buckets

- **Three new sharks** in deep oceans: the porbeagle where it's frozen or cold, the oceanic whitetip where it's cold or temperate, the tiger shark where it's temperate or lukewarm. They can be fished, weighed and mounted (`Species`, drawn by `tools/gen_fishing_species.py`).
- **Big sharks bite**: strike one, or bleed near one, and it bites, peels off and comes round again (`WildFish.SharkBite`). Other fish still flee.
- **Pups**: feed two sharks of a kind a bucket of fish each and they bear a pup. Scoop it up in a water bucket and it keeps its kind and weight; in a tank or the sea it grows by the day (`SharkPupBucketItem`). They breed by the pack's breeding rules (`breeding/sharks.json`), which can now ask for two of the same kind (`same_kind`).
- Game tests: `SharkSpeciesTests`, `BreedingTests`. Not played.
