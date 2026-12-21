# heartbeat spurts, bits of flesh and the jolt from Limb by Limb
- **The tear** (ported from sh4de0's Limb by Limb, LGPL-3.0-only, `client/gore/blood/`): the moment a part comes off a
  body, the body jolts away from the wound (away from a torn arm, towards a lost leg, back from a lost head) and sways
  back about the hips (`Jolt`, posed in `LivingEntityRendererMixin`), cries out with its own hurt sound and the joint
  cracks and tears (`TearEffects`; vanilla sounds, the tearing left out where the server already played it). The one who
  lost it sees a short red flash (`RedFlash`; never in Vanilla+, where players keep their parts).
- **Bits of flesh** (`FleshBits`): four small lumps (two on the lighter setting) burst out of the tear, bounce, lie about
  for 40 s and fade, and fall on when the block under them is broken. Each leaves a small stain of Kitchen's own where it
  comes to rest. At most 48 about (16 on the lighter setting or Powers' low-end mode), the oldest going first. Gibs stay as
  they were.
- **Heartbeat** (`Heartbeat`): a fresh stump spurts with each heartbeat, weaker each time, then drips, slower and slower,
  as Kitchen's own drops that stain where they land. The server keeps the beat (`blood/Tear`, one small packet a beat):
  in Vanilla+ a stump beats about 4 s; with Jaymo's Powers, Powers beats it from its own bleeding. A stump whose bleeding
  closes stops at once.
- **Blood run** (`BloodRun`): while an arm's stump bleeds, a few rivulets of the body's own blood run down the side of the
  trunk under it, lengthening over 3 s, fading once it stops. Any body drawn with a humanoid model.
- **Settings**: with blood off (`/kitchenblood off`, amount 0, Powers' blood off), streamer safe or the ] wheel's gore
  switched off: no spurts, drips, bits, run or red flash; the jolt, the cry and the crack stay. The lighter setting halves
  the drops and bits.
- Vanilla+: `Severing` sends the tear and starts its stumps' beat.
- New: `blood/Tear` (packet, Vanilla+'s beat clock), `mixin/LivingEntityCryAccessor`, `StainApi#drop`, `#sheet`,
  `#painting` and friends, `StainSheet#ready`. Licence: `LICENSE_limb_by_limb` (the LGPL and the GPL it builds on, and
  what was taken); each ported file names its source and what changed. Limb by Limb's name, mod id and icon aren't used.
- Not built here (no access to Fabric's server) or played: compile checked by the PR's CI only. Not looked at in game:
  the jolt on each mob (GeckoLib mobs don't jolt), where spurts start on lying bodies, how the run sits on MCA villagers,
  Sodium/Iris.
