# Limb by Limb handicaps - mobs hop on one leg, crawl on none, drop bows on one arm
- **Mobs hop and crawl too** (Andy's pick, both packs). A mob with one leg left goes at half its speed with a weaker
  jump, drawn hopping on the leg it has (a hop a stride, bobbing only while it moves). With no legs it crawls, drawn lying
  as a leg-shot one is (CrawlPose), at a crawl's share of its speed (about a quarter), half that on one arm, nothing on
  none, and never jumps. A mob that lost only one leg no longer crawls forever (the old "a mob that loses a leg crawls
  on"); a legless crawl no longer stacks Slowness IV on top.
- **A bow or crossbow needs both arms.** A skeleton, pillager or any other mob down to one arm drops its bow or crossbow
  (once; a kit that hands it another has it cleared) and fights with its fist: a skeleton's own melee, and vanilla's
  melee goal for one with none of its own (a pillager).
- Arms still bite or kick as before. In Reason, Jaymo's Powers says which parts a mob has lost (a fitted smith's limb
  counts as there) and reworks its mobs on its own checks; in Vanilla+, Kitchen's severing does.
- Ported from sh4de0's Limb by Limb (LGPL-3.0-only): `handicap/Handicaps`, `HandicapTuning`, `MobHandicaps` (licence in
  `LICENSE_limb_by_limb`). Our own: `client/handicap/HopPose` and its mixins (`HopRendererMixin`, `HopModelMixin`),
  the calls from `archery/LegShots` and `pw/core/Severing`.
- Built by CI only; not played.
