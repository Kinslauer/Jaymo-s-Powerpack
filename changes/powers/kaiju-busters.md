# Kaiju Busters: three giant rigs called down from orbit in the future
- Andy: "rim mod updated ... i only want 3 of the new larger mech models", the ones with "Thundercloud, Sting Blades and
  Drill Fists", as "kaiju buster forms called in from the previous model in the future strictly", and "it drops into the
  world from orbit, visible like a meteor with letterboxes for everyone" (a picture of a blue hologram giant).
- **Three forms** (`BusterKind`, `KaijuBuster`), about 24 blocks tall, on three of the Rim mod's 1.4.5 Jaeger rigs (CC0;
  `tools/rim_port.py --busters`, `licenses/rim`). Each is renamed and repainted in our own colours, with no film names
  and no film paint.
  - **Tempest Buster** (steel blue, three arms): **Thundercloud**, three waves of lightning all round its foe.
  - **Stinger Buster** (copper, the quickest): **Sting Blades**, a lunge that runs its foe through twice.
  - **Drill Buster** (sea teal, the heaviest): **Drill Fists**, a harpoon that drags its foe in, then drills.
- **Called in, in the future only** (`KaijuBusters`):
  - A Frostborn Siege Rig or Tinkerer's Colossus that sees a kaiju within 64 blocks calls one down beside it.
  - Or, 4 times in 10, the rig itself goes up in flame and comes back down as a buster.
  - A player piloting their heavy frame calls one from the Rig menu (**Call a Kaiju Buster**, with a kaiju within 160
    blocks, every 5 minutes). It lands beside them and they are put aboard once it has formed: jump fires its move at
    the foe they look at.
- **The arrival**:
  - It falls from 180 blocks up as a burning streak, seen 512 blocks off.
  - Everyone within 160 blocks gets the black bars, and the player who called it gets the meteor's tracking shot.
  - It lands with a shockwave, then stands as a flickering blue hologram with a ring of light climbing it, filling in
    solid over 2.5 s.
- **It fights** kaiju first (the new entity tag `jaymospowers:kaiju`: Kingdoms' deep beasts), then the dead and the
  monstrous, never players. With no kaiju near for 30 s and nobody aboard, it goes back up the way it came.
- Busters and the new deep beasts are tagged giants for per-part hits.
- Built; not played. No sounds of their own (vanilla ones, pitched down), no custom hologram shader (a tinted
  see-through pass), and their walk is the rig's own parts swung, not a keyframed animation.
