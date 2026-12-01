# rolled animals turn over along their length; ragdoll limbs for other models
- **Rolling an animal over** (body menu "Roll over"): a dead sheep, cow, horse, raptor or bird now turns over its back
  along its length and lands on its other side. It used to turn its physics body, which under the drawn side-lying pose
  often sat up on its rump or lay on its back, so a sheep flipped end over end and stood on its head for a few seconds
  before dropping back on the same side. Now the roll is drawn from how the body lies (ClientRagdolls.Track.spin,
  RagdollPose.of's spin), and at the end the physics is laid down on the new side, still (CorpseEntity.rollSide,
  RagdollBody.lying with a chosen side). A synced roll count (CorpseEntity ROLLS, saved as "Rolls") tells everyone.
- Which side an animal is drawn lying on, when its physics lies on its back or belly, is now fixed per body and flips
  with each roll (RagdollRig.sideUp/tie), not a coin toss on every jostle; the server picks the same side.
- RagdollPose.limbDirection and lying() hand a body's leg and head directions to models that aren't the game's (Jaymo's
  Powers' dinosaurs). All ten dinosaurs are tagged ragdoll_quadruped.
- Corpse paint (rot, bare bone, char, frost, roast, skinned hide) can now be put on a skin drawn without the game's
  model parts (Dressed.texture(state, texture)); a belly cut and gutted ribs still need a model's trunk and aren't.
- Gib chunks can come from a body's own renderer when it has no model parts to cut (GibRenderer.Chunk and
  CHUNK_SOURCES); Jaymo's Powers' dinosaurs use it.
- Built; not played.
