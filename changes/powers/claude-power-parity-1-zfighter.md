# Power parity 1: Z Fighter (ki payout, knock & chase + flight grab, Flash Step, afterimages)

- **Flourish ki payout (`zf-payout`):** Each Flourish tier restores bonus ki every second through `ZFighterPower.flourish`, and at the top Flourish tier Limit Break burns no health.
- **Knock & chase + flight grab (`zf-chase`):** Combo finishers (`ZFighterCombo`, `ZFighterBattle`) open a chase window in `ZFighterChase`. Pressing `B` while the launched foe is airborne flashes ahead of its trajectory to intercept and strike it again up to 3 times, each chase faster and harder, ending in a downward spike. Players can also chase in flight and catch the launched foe with the air grab (`ZFighterGrab.airCatch`, `ZFighterAirSlam`) for an enhanced slam combo finisher.
- **Directional Flash Step (`zf-step`):** `B` at a lock-on or aimed target in `ZFighterKi.step` flashes behind it; `Back + B` flashes in front of it, out of melee swing range.
- **High-Flourish afterimage dodge (`zf-afterimage`):** At the top two Flourish tiers, the first incoming hit from a foe strikes a `ZFighterAfterimage` decoy instead and blinks the Z Fighter aside on a short internal cooldown.
- Built and verified with `gradlew build` and `tools/pr_checks.py`; not yet played in-game.
