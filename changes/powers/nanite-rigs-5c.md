# nanite body, part 5c - the suit pours on as Rig plates, nano gear pours, Rig shapes for tools, grapple and thrusters

- **The nanite suit pours on as the Rig's layered plates (D1).** Suit up and plates of nanites flow out of your chest one after another. Each one grows from a speck as it travels to its place on the head, arms, chest or legs, then locks with the Rig's clunk. Suit down and they flow back into the chest. They're the Rig suit's own plates, not flat armour, so they show over every body the Rig's do: Fresh Animations, MCA shapes and slim arms. They're painted in the suit's colours: the plates in its plate colour (the Tinkerer's gunmetal unless you picked one), the lights in its light colour (amethyst). Pieces settle with a soft crystal tick, not the Rig's piston hiss. A slot where you wear real armour or a Rig piece keeps that piece, as before.
- **Nano suit modules pour on and off (D8).** The future anti-symbiote nano suit and its jetpack, dragonfly wings, eye module and blade grow out of the body over half a second (the same time the nanite body takes to fuse into skin), with violet motes streaming off you. Switched off, they shrink back in the same way. The back modules grow from the middle of the back. Gear worn as someone comes into view is already whole.
- **Tools take the Rig's arm-form shapes (D3).** A nano blade holds the Rig arm blade's guard. A nano pick, axe or shovel uses the Rig drill's spin and timing while it digs.
- **The grapple reaches like an Octo arm (D4).** The grapple's line is now segmented struts and knuckles with an elbow bend, like the Octo Core's arms. The claw at the end stays.
- **Thrusters use the Rig Thrusters' body pose (D6).** That's the arms forward and out when hovering, swept back when flying, with a little sway. The Rig's palm and sole jet flames burn under the nanite spray.
- **Every nanite pose works with Fresh Animations (D7).** Thrusters, the grapple arm, the snatching hand, nano tools, the knee landing and the wall climb now pause Fresh Animations for that player, as our other poses do, so the pose isn't moved out from under the nanites. First person already followed the head for the landing and the climb.
- **The Mad Tinkerer and his copies land the nanites' way (D9).**
  - A big fall (8 blocks or more) brings him down on one knee, on his own MCA body, with the pack's landing look (ring, cracks, dust, shake) in amethyst.
  - A smaller fall gives at the knees.
  - Neither hurts him.
  - Any body tagged `jaymosnanites_swarm` does the same.
- Classes: RigSuit (poured pieces, POURED), NaniteArmor (skips poured slots), NanoPour (new), SymbioteNanoLayer, RigPose.thrusterPose, RigActives.naniteJets, RigFormsClient.bladeGuard/drillSpin, ToolLook, VoxelStretch, NanoLook.posed + PoseTakeover, NanoNpcs (new), NpcLandingMixin + NpcLandingSinkMixin (new), LandingFx.land(LivingEntity), CloudRegistry.
- Cuts, named:
  - The suit's colour choice stays the suit's own 17 (the dyes and its own). It now paints the Rig plates and lights, but it isn't moved into the Forge's paint mixer screen.
  - With the cube look on, the poured plates draw solid, not as cubes.
  - NPCs only land the nanites' way. No NPC has thrusters, tools, grapple, climb, glide or ball AI. The Tinkerer's other nanite works (swarm, wall, bridge, pulse, decoy) are Tock's, from part 3c.
  - Swarm villagers don't exist, since the Swarm is never born (Q2), so only tagged bodies and the Tinkerer use this.

Built. Not played.
