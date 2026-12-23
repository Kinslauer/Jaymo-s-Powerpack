# Nanotech Body (Adam)

"Nanotech Body" 1.5.0 by Adam (adamamamam on CurseForge, project 1857416; source github.com/ahadad2025/nanotech-body,
commit cf9af68, 8 Dec 2026), for Fabric on Minecraft 26.3, released under the MIT License. The full text, with his
copyright notice, is in `LICENSE` here and ships in the Powers jar at `licenses/nanotech-body/LICENSE`.

Jaymo's Powers ports its code, textures, sounds and shader under that licence, changed to fit the pack:
- Code: `com.jaymospowers.power.nanite` and `com.jaymospowers.client.power.nanite` (its packages `nanotechbody` and
  `nanotechbody.client`, moved), with the mixin configs `jaymospowers.nanite.mixins.json` and
  `jaymospowers.nanite.client.mixins.json`. Its entry classes are renamed NaniteBody and NaniteBodyClient.
- Resources: its `nanotechbody` namespace is `jaymosnanites`; its English lines are `lang/parts/nanite.json`.
- Changed so far: the nanites' cyan is amethyst (code colours and textures), the kinetic charge burns gold, nobody gets
  free nanites on joining, its default keys are unbound, and the gestures that clash with the pack's moves start off.
- Not ported: its other languages, its icon and its Mod Menu hook.

Later additions, from "Nanotech Body" 1.32.0+mc26.3 (branch `mc26.3`, commit 90c3927, 22 Dec 2026), same licence:
- Nanite mobs (`power.nanite.mob`: NaniteMobs, NaniteAbilities, NaniteMobTricks, NaniteLoot, NaniteEggs, WoolMix,
  NaniteSwarm, Swarms) with their mixins, looks (NaniteMobLayer, NaniteMobTells, SheepWool, StrandLook, SwallowedLook,
  NaniteSwarmRenderer, bloom/Outlines), the Naniteball, Nanite Arrow and nanite goo (`gadget`), NanoDamage, Versions,
  the swarm's sounds and the naniteball, nanite arrow and swarm egg textures.
- Its Footsteps of light (`look/FootstepLook`), with wild nanite mobs and hosts leaving them too.
- From its Bloom (`power.nanite.nest`): the Shardling, Sentry and Lurker with their models, looks, sounds and drops, and the
  Bloom Moss, Lattice, Cube Bloom and Bloom Core blocks (the core is our nest's heart). Its biome, the biome's world
  generation, saplings and pots are not ported: the nest that grows them (NaniteNest) is our own. Nor are the creatures'
  own drops (Shardling Crystal, Sentry Lens, Lurker Jaw) and what they craft. Cyan is amethyst here too.
- Its Cold: `power.nanite.wild.NaniteCold` for nanite mobs, swarms and nest creatures, and ChillRules, ChillServer and ChillLook for
  a player's own nanites, with nanite mobs throwing snowballs at them. Its icy bar and seconds by the hotbar are left out.
- Arrows slipping through (ArrowRules, ArrowServer, NaniteArrowThroughMixin, the hole in CubeCloud), out of the suit only here, and the
  lava shell (LavaShellServer, LavaShellLook), drawn as the cubes themselves glowing instead of its box.
- The Unbound (`power.nanite.unbound`): the look, sounds, stream, dive, spear, split and unbinding of its Hive's swarm, as the
  scout swarm's ultimate for a player. The boss itself and its Hive are not ported (the Swarm Heart comes from a frozen nest instead).
- Changed: no nanite mob or swarm comes into the world on its own (they spread from wild nanites that fall from the sky),
  their names stay their own, and their glints pulse from black to amethyst.
- Its Swarm Shot (SwarmShotRules, SwarmShotServer, ShotHits, Friendly, SwarmShotLook), thrown from the wheel only, and its Nanite Cocoon
  (CocoonServer, NaniteCocoonBlock, NaniteCocoonBlockEntity, CocoonLook, the block's model and texture, recoloured amethyst), which takes
  what Kitchen's body would have held and can be cut open by strangers and looters here.
- What nanites grow by being fed (Upgrades, UpgradeServer, UpgradeLook, ItemPicture from its TakeLook), the Swarm Heart (item and texture, recoloured amethyst), Mending on energy and the bow's enchantments on thrown blocks.
- Taking things in (Inside, InsideKind, InsideLook, InsideServer, PocketServer, TakeLook, InsideOnBody, BannerPicture, the CarryingNanites and
  TakeHands mixins, the lent enchantments in SuitEnchants, and its two sounds). Forming a thing in the hand (InsideHand) is our own, in place
  of its hidden jabs and right-clicks, which our boxing and Better Combat would fight with; its other ways of showing them and its slow upgrades are left out.
- What a mace, an elytra and a lightning rod do from inside you (MaceSmash, ElytraServer, ElytraShape, FireworkLook, LightningRodServer,
  OverchargeLook, BreakCheck and their three mixins). Our firework bursts into an amethyst star or your shield's banner, with no picture to pick.
- The grapple arm that holds on (GrappleRules, GrappleHold, YankRules, YankServer, SwingCamera, and the filled-in strand and leaning body in GrappleStrand
  and GrappleLook), at 64 blocks of reach and with our own arm's look.
- Going straight from form to form (FormSwitch), the building platform (PlatformShape and its part of NanoServer; whoever stands on it riding along is
  ours), riding Lattice (LatticeRideRules, LatticeRide, the lattice_crackle sounds) and slipping through any gap (SlipRules, SlipGaps).
- The visor (SkyView, VisorZoom, ThreatArrows, HorizonMarks, the clock and place names in SuitHud), the lava warning (LavaSense), and the scan's lava, water,
  cave sketch and home (ScanPulse, HomeServer). The zoom itself is our own; its threat arrows start off, and markers and listening are left out.
- Gathering (PullServer, JunkServer, ReachPower, PickupFilter, PickupScreen, PickupGroups, PullLook, ReachLook). Whose a thing on the ground is
  (Belongings) is our own; taking whole veins and hurrying crops along are left out.
- Suit looks (Looks, ColorPickerScreen, NaniteCape, NaniteCompanion, SuitFit, the plate styles, chest lights, eyes and patterns in SuitRenderer and
  TileTextures, the glider's wings in FormShapes, the 216 colours in SuitColors) and forms made of the suit (CubeCloud, SwarmShape, BridgeShape). The
  layered plates' own chest lights, eyes and patterns (RigNanoSheets) are ours; team colours, earned lights, trails and nanite shapes are left out.
- Things from a nest (nest/ShardArrow, ShardArrowItem, MossTrapBlock, SentryEyeBlock, GlimleafBlock, LatticeTreeFeature, LatticeStorms and the
  charged LatticeBlock, with their textures, models, sounds, crafts and loot), recoloured to amethyst. Not brought: anything that spreads its biome.
- The gentle creatures round an old nest (nest/Glimmer, GlimmerJarBlock, Tumbler, CubeCacheBlock, CubeCacheBlockEntity, CubeCacheItem, with
  their models, textures, sounds, loot and craft), the glimmer recoloured to amethyst. When they come out, and what a Tumbler leaves alone
  (what others dropped or own), are our own.
- The abandoned camps (camp/NaniteCampStructure, NaniteCampPiece, FieldNotes, OpenBookMixin, their chests' loot) and the advancements
  (server/NaniteDeeds, NaniteTradeMixin, data advancement/nanotech). The notes' words, the nest and Unbound advancements and how rare the
  camps are, are our own.
- With friends (ShareRules, ShareServer, ShareStream, BoatRide, BoatSeatPositionMixin, BoatRiderLeaveMixin). Pets and companions climbing into
  the boat are our own.

Thank you, Adam.
