# Limb by Limb handicaps - hop on one leg, crawl with none, nothing with no limbs
- **One leg: you hop** (Andy's pick). A player with one leg left (nothing fitted in place of the other) hops on it at half
  the usual ground pace: every landing launches the next hop while a movement key is held, and a jump is weaker (about
  0.8 of a block), needs a fresh press and gets no sprint boost. This replaces the flat 45% slow, and the old rule that one
  bare leg held you to a crawl: a Walking Cane or Crutch in hand now walks you instead of hopping (cane at 55% pace,
  crutch at 70%, as before). The cane's tooltip says so; the "can't stand on one leg" line is gone.
- **No legs: you crawl on your arms.** Laid down in our own crawl (as before), now at half the pace on one arm, never
  jumping. This replaces the 85% slow.
- **No arms and no legs: you can't move yourself.** The movement keys and the crawl's roll do nothing; only the body
  turns with the camera. Someone can still carry you.
- **Bodies that reform only crawl until their next ability** (Andy: "smoke, darktide, and other limb regenerators only
  crawl until they next use their ability"): a Smoke, a Darktide, a Verdant (lineage or heritage), a Bio-built, a
  Rubber-folk, or anyone whose symbiote is awake in them, held to a crawl for want of legs, gets the legs back (the usual
  regrowth) on the next press of one of their power's keys, its Power Mode key or its ascended key, or of Kingdoms'
  heritage key or wheel, and stands up. Nanites and the Xenoform's mending forms already reform on their own abilities.
- **Mobs hop and crawl too** (both packs, Kitchen's code): Powers tells Kitchen which parts a mob has lost with nothing
  fitted (a smith's limb on a villager counts) and asks it to rework the mob on each change and every half second; the
  old flat leg slowness on mobs is taken off (old saves too).
- Exceptions kept: flying (any power's flight, creative, an elytra), gliding, swimming, riding, a ridden blade, Vapour
  Form, ladders, levitation, being carried, being downed (as before), freerun moves and an alien body keep today's
  movement; a fitted prosthetic or nanite legs count as the leg.
- Ported from sh4de0's Limb by Limb (LGPL-3.0-only): `core/handicap/Handicaps`, `HandicapTuning`,
  `client/handicap/HandicapMovement`, `client/handicap/mixin/HandicapTravelMixin` (licence in
  `licenses/LICENSE_limb_by_limb`). Our own: `core/handicap/PlayerHandicaps`, `Regenerators`, `MobHandicaps`;
  changes in `Crutches`, `Dismember#legs`, `ArmlessMobs#sync`, `Powers#key/mode/ultimate`, `Crawl`, `CrawlTaps`.
- Built by CI only; not played. The hop's feel (height, pace) is Limb by Limb's tuning, unmeasured here.
