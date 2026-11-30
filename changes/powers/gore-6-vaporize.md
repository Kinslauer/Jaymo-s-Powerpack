# Gore 6: vaporized to ash
- **Vaporization**: some kills unmake the body into ash where it stands. Over its death, about a second, it doesn't
  topple. The arms and legs shrink away from the hands and feet to the shoulders and hips, then the trunk goes from the
  waist up, and the head goes last, each part giving off grey ash that drifts down, with a few wisps of smoke. A hiss
  and a soul's cry mark it. No corpse is left (with Jaymo's Kitchen), but its items still drop.
- **What vaporizes, always**: the Z Fighter ki beams (the Ki Wave and every lineage's charged beam, the beam and its
  burst), the Void Arsenal in corrupted hands (its summoned weapons, Rift Blades, cannonballs, the Storm, the Wing's
  guns and ring, and the Sword of Damocles), Nadir's blows struck by hand, Smoke's Pyroclasm cloud and the Ash
  Storm's lightning.
- **And any energy attack that overkills**: ki, fire and sun magic (Kingdoms' Fire Blast, Fire Lance and Sun Decay),
  Darktide's Dawn and lightning, when the killing blow goes past the health left by half the body's whole health
  (at least 4). The list is the `jaymospowers:energy` damage type tag.
- **The rules**: it's a gib, so the body is dead and never downed. People and things built like them only. Stoneborn
  never. Bosses only with `gore_bosses=true`. A realm's ruler isn't vaporized yet: they die as before and their
  body is brought home. Andy wants their ash recovered in an urn, which comes in a later patch. A body saved at the
  last moment (a totem) is left whole.
- Classes: new `Vaporize` (server), client `Vaporized`, `Downed`, `Dismember`, `Dismembered`, `ArsenalVoid`
  (`voidWeaponHit` public), `ZFighterWaveBeam`, `ArsenalDamocles`, `ArsenalStorm`, `ArsenalWingKit`,
  `ArsenalWingMoves`, `RiftBlade`, `RiftCannonball`, `SmokePyroclasm`, `SmokeAshStorm`, `KitchenCompat#noCorpseWhere`.
- GeckoLib mobs aren't drawn crumbling (their bones can't be shrunk this way): they die as before, but leave no corpse.
- Built; not played.
