# Sharks leave Tideborn packs alone; Greyfins see blood scent further off

- **Tideborn hunting packs (`BloodScent.inTidebornPack`):** three or more Tideborn (players or villagers/NPCs) swimming within 16 blocks of each other are left alone by wild sharks and ship wake packs (`SharkWake`). A lone Tideborn (or a pair) is still hunted when bleeding, and a shark already chasing one backs off if two more Tideborn swim in to join them.
- **Greyfin blood-scent sight (`BloodScent.GREYFIN_SENSE_RANGE`):** Greyfins see blood scent wisps out to 64 blocks instead of vanilla's 32-block particle cutoff, and receive personal red scent wisps drifting toward them in water when something bleeds or edible limbs/viscera are in water within 64 blocks, even when no shark is nearby.
- **GameTests:** added `aLoneTidebornIsHuntedButThreeAreLeftAlone` and `greyfinSeesScentFromFurtherOff` to `BloodScentTests`.
