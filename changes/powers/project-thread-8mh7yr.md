# Hand of God folded into Nadir
- **Hand of God is no longer a power** (Andy: "hand of god isnt a power, it should be part of nadir's move set"). Its
  two moves are Nadir's now, on sneak + C with the Star (Andy's pick), pressed looking at the sun or the moon outdoors:
  - **A tap: Celestial Hold.** The sun and moon stand still for 5 s, once a minute, one hold at a time in the world.
  - **Press, drag your view across the sky and let go: Celestial Turn.** The sky turns so the sun stands the way you
    face as you let go, every 30 s.
  - **Hold on the light (1.5 s): the Star pull, as before.** With a sun or moon of yours out, sneak + C throws it as
    before.
  A hold, or a press under way, ends if its maker stops being Nadir. Waits and "already held" show over the hotbar in
  Nadir's voice instead of in chat. Nadir's C description and a new C hint list all of it.
- Xenoforms whose C is a single move now hear C let go too (`XenoForm.onUltimateRelease`; only Nadir uses it).
- Gone with the power: `power/handofgod` (HandOfGodPower; CelestialCommand is now `xenoform/nadir/NadirSky`), its lang
  parts, its launcher and sprint clips (and their generators in tools/launcher_clips.py, tools/sprint_clips.py) and its
  launcher element.
- Built; not played.
