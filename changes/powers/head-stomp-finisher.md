# head stomp replaces the sword's fallen-foe finisher
- **Head stomp for every weapon** (Andy: "this finisher looks awful, replace it with a head stomp"): Stamped Out (two stamps on the head, then one lifted high and driven through) is now a fallen-foe finisher with anything in hand, no Executioner needed. With nothing picked on the Within's Executions page a sword always stomps; any other weapon plays its own finisher or the stomp, 50/50 (`Finishers.STOMP_SHARE`, `usualDowned`). Bare hands keep theirs. Run Through and Stabbed Through can still be picked for swords on the Executions page, which now lists the stomp for every weapon (`ExecutionPicks.downed`, `usual`).
- **Armed stomp pose**: with a weapon in hand the weapon hangs low at your side and the off arm goes out wide for balance (`FinisherPose.STOMP_ARMED`); bare-handed stomps look as before.
- **Skull crushed**: the last stamp caves the skull in (bone, brain matter, helmet off) with `Dismember.crushSkull`, the bare-handed zombie stomp included.
- **Mobs with swords stomp too**: a sword-holding mob or NPC executing a downed player now walks up and stamps the head twice, then through it, crushing the skull (`MobExecutions.Move.HEAD_STOMP`). Mobs have no leg pose for it, so they still show their arm swing on each stamp.
- A stronger foe can still heave you off before the last stamp, as before.
- Compiled; not played.
