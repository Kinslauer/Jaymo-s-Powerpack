# heartbeat spurts, bits of flesh and the jolt from Limb by Limb
- **Stumps spurt with each heartbeat** (Andy's pick from Limb by Limb): in place of the steady spurt every 6 ticks for
  10 s, a fresh stump beats every 14 ticks, each beat weaker than the last, for about 4 s, then drips slower and slower
  (drawn by Jaymo's Kitchen's `client/gore/blood/Heartbeat`), then on as our bleeding runs (`Bleeding`'s own drips). It
  follows our bleeding: a stump whose part bleeds heavily, or a body cut in half, keeps beating till it's stemmed (or
  dies); a scabbed, seared, bound or crusted stump stops at once. Seared and frosted stumps and prosthetics don't spurt, as
  before. A Verdant's stump beats weakly till the limb grows back (`Dismember#spurtStumps`). `Dismember#beat`, `#torn`.
- **The tear** (Kitchen draws it, `core/TearLink`): as a part comes off, the body jolts away from the wound with a cry
  (its own hurt sound) and a crack, bits of flesh burst out and lie about, and a player who loses a part sees a short red
  flash. Skeletons crack like bone; machines only jolt. Blasts' many parts don't.
- **Blood run** down the side under a torn arm while its stump bleeds (`client/blood/KitchenTear`, from
  `BloodCoatLayer#extract`; Kitchen draws it).
- Blood off or streamer safe: no spurts, drips, bits, run or red flash (Kitchen checks both); the jolt, cry and crack stay.
- With an older Kitchen (no tear), the beats spurt our own blood (`Dismember#spurt`, weaker each beat).
- Not built here (no access to Fabric's server) or played: compile checked by the PR's CI only.
