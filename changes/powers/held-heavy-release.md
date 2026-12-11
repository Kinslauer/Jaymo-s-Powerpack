# Held heavies wind up and go on the let-go, as in Vanilla+
- **Heard on the let-go**: a held heavy's whoosh (Combo Clash's swing sound and ours) now sounds as you let go of the attack key, not as you press it, so the blow no longer seems to go at once and land silently later. A plain click still whooshes as it swings, a tick in.
- **The view stays focused** while a heavy is held: it no longer widens back out (and your step no longer speeds up again) partway through a long hold.
- **Weapon swings keep time with the blow**: a held weapon swing (Better Combat's) is now played up to where the blow is, a tick at a time, sped up to catch up and slowed to wait. Before, it was only slowed, fell a few ticks behind while held, and came through after the blow had already landed on the let-go.
- **First person without First-person Model's body**: the weapon or fists draw back while a heavy is held, and the swing comes out on the let-go (as Vanilla+ does).
- Classes: compat/ComboClashCompat (swingArm, swingSound, wait), mixin/comboclash/CombatManagerMixin (startM1's swing sound), combat/Grounded (begin without the whoosh), client/combat/HeavyHoldClient (Better: paced by position), client/combat/FirstPersonCombatStance (wind, cock), combat/HeavyHold (at, SLOWEST public).
- Built; not played.
