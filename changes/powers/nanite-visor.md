# The nanite suit's visor sees more

- **Sky view.** At least 12 blocks up in the suit, the visor marks creatures out in the open below you (red ones would hurt you,
  gold are players), names the nearest few, and points to villages and nanite nests. Gliding or falling, a ring shows where
  you'll come down, with the seconds left. It never sees under a roof, and never picks out someone disguised.
- **Zoom steps and a rangefinder.** With the suit's helmet on, the pack's zoom (Shift + Left Alt) goes 2, 4 or 8 times in: turn the
  mouse wheel while zoomed. The name of what's in the middle and how far it is show beside it, up to 512 blocks.
- **Clock and place names.** The time under ARM, and the name of a land as you come into it.
- **Threat arrows**, off until you switch them on (powers screen, Visor): a red arrow round your crosshair to each creature after
  you that you can't see, within 24 blocks, with a soft ping.
- **Better scan.** Lava near you glows through the ground. Underground, water shows too, and cave floors are traced in dotted light,
  fainter where you've been. Look at a lit ore box and its ore shows by the crosshair. Home shows on your screen: a Recall Vial's
  hub, your bed, or the spawn, and in the Nether the portal back. From high up the scan spreads over the land below.
- **Lava warning.** Dig at a block with lava right behind or beside it and that edge of your screen glows orange. It works with
  nanites in you, or a symbiote. The Flashes setting softens it.
- Technical: new `SkyView`, `VisorZoom`, `ThreatArrows`, `LavaSense`, `HorizonMarks`, `OnScreen`, `ThreatServer` and `HomeServer`,
  with changes to `ScanPulse`, `SuitHud`, `SneakZoom` and `NanoScreen`. Ported from Nanotech Body (MIT). Game tests cover who the
  arrows point to and where home is. What it draws was not seen in a game.
