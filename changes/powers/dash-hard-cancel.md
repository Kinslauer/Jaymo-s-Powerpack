# dash cancels are hard cuts
- **Dash out of a swing**: the swing stops on the spot and the dash plays clean from its first frame. Your own client cuts
  Combo Clash's clip the moment you press Alt (`ComboClashClient.cutForDodge`) instead of waiting for the server's cut, its
  motion isn't drawn at all while a dodge has the body (`PlayerPoserMixin`, third person), Z Fighter blows drop out at
  once (`ZFighterComboPose`, was a 2-tick fade), the game's own arm swing isn't drawn under the dash, and the dash's limbs
  and turn are there from frame one (`EvadePose`, was a 2-tick ease in).
- **Punch out of a dash**: the dash lets go of the body the same frame the punch starts (was a 3-tick fade), Combo Clash
  starts the punch clip with no fade in from the last pose (`CombatAnimMixin`, `EvadePose.cutIn`), and its own air dash
  drops in one frame too (the 3-tick ease out is gone). Z Fighter blows thrown out of a dash come in at full.
- Built; not played.
