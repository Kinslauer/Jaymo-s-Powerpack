# lag picks: Field Guide remembers page ids, Valor senses check boxes nothing
- **Field Guide** works out a page id from strings for whatever is under the crosshair every tick a player can scan, and
  for a Ranger (naked-eye scanning) that's every tick: 2.8 s of Andy's Dec 19 profile. A block, item or mob kind's id is
  now worked out once and remembered (mixin/fieldguide/FieldGuideEntryIdCacheMixin). Nothing changes in play.
- **Valor senses**: the sensed, shot and vampire sets are plain int sets, so the glow check run for every entity every
  tick no longer boxes a number (client/ValorClient).
- Built; not played.
