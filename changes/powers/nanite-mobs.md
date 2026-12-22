# Nanite mobs - Nanotech Body's 1.32 mobs, mob to mob spread, Naniteball, Nanite Arrow, Nanite Swarm
- **Nanite mobs** (from Nanotech Body 1.32, MIT): any mob but bosses and the warden can be part nanites. It looks the same,
  but some of its texels are loose cubes breathing out and in, a few drifting off and back, and here and there a glint that
  pulses from black up to amethyst (the corruption in wild nanites). Its name stays its own. The scan outlines it amethyst.
- **Mob to mob**: when one dies, a third of the time (an animal's, a fifth) its nanites fly in an arc into the nearest mob
  within 8 blocks that isn't a pet, which is a nanite mob from then on. None come into the world on their own yet: the
  falling swarm that starts them comes next.
- **Their tricks**: about forty, as in the mod. Zombies sink into the ground to heal and climb out near you, creepers
  throw up nanite goo that eats blocks, spiders shoot a strand and reel you in (hit it or raise a shield to break it),
  slimes swallow dropped items (you see them inside; it gives them back), skeletons shoot Nanite Arrows, drowned tridents
  coat what they hit, sheep grow wool the colour of the ground, snow golems' snowballs freeze, and more.
- **Nanite villagers and wandering traders** (MCA villagers too) sell Seed Nanites, Naniteballs, Nanite Arrows, Tracker
  Darts or Nanites.
- **Naniteball and Nanite Arrow**: thrown or shot, their nanites bite a creature for 2 seconds or eat a block away;
  dispensers fire both. Nanite spawn eggs for every mob, and the Nanite Swarm (a biting cloud that sinks into a mob to
  make it a nanite mob; water and fire break it) with its own egg.
- Fixed: the nanite sounds' subtitles showed raw keys.
- Classes: power/nanite/mob/*, gadget/Naniteball*, NaniteArrow*, NaniteGoo, NaniteEating, NanoDamage, Versions,
  NanoPayloads.Strand; client look/NaniteMobLayer, NaniteMobTells, SheepWool, StrandLook, SwallowedLook,
  NaniteSwarmRenderer, bloom/Outlines, gadget/NaniteArrowRenderer, NaniteCoatLook. Game tests NaniteMobTests.
- Left out: natural spawns and the mod's rate setting (wild nanites only fall from the sky), the "Nanite" name prefix,
  and mobs throwing snowballs at nanite bodies (part of the mod's Cold, not ported).
- Built and game-tested; not played.
