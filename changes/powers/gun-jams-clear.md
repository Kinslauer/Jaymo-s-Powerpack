# Gun jams: the Tarkov-style clear move, its sounds, and the future's gunners clearing where you can see
Andy's gun jam picks, 2026-12-18, after the Tarkov clip he sent.
- **Clearing a jam now shows.** One move is shared by every modern gun:
  - The gun cants over towards you and turns its side to you.
  - Your off hand comes up to the charging handle, the slide or the bolt, and racks it back. The gun's bolt rides back with it, and then the gun rights itself.
  - A pistol's slide is pulled back from over the top. A pump shotgun's pump is pulled back where your hand already holds it.
  - A feed jam drops the magazine first, racks twice, and pushes the magazine back in.
  - Both arms keep reaching back to your shoulders while the gun turns.
- **Others see it.** In third person your off arm comes across, racks, and drops to the magazine well on a feed jam.
- **Sounds:**
  - Pulling the trigger on a jammed gun gives the gun's own dry click.
  - Others hear the click of the shot that jammed.
  - The rack plays the gun's own charging-handle, slide or bolt sound, taken from its sound folder. A gun with none gets a crossbow click.
  - A feed jam plays the gun's magazine out and in sounds.
  - A failure to eject flips the stuck case out onto the ground.
- Aiming drops while you clear.
- **The future's gunners clear where you can see them.** Their arms rack, you hear it, and they call out as they do it.
- TaCZ Overhaul port: `limb/JamPose` and `rev173/mixin/JamPoseMixin` and `JamArmsMixin` are new. `Jams` (`ClearShown`, `beginNpcClear`, `ON_CLEAR`), `JamsClient`, `GunJamRev173` and `GroundCasings.eject` changed, and the port's version is 2.1-26.3-jaymo.4.
- Powers: `OverhaulJams.beginClear` (was `clearTicks`) and `FutureGuns` changed. `tools/tacz_preview.py` draws the clear (`jam_misfire`, `jam_eject` and `jam_feed` at a share of the clear).
- Built; not played.
