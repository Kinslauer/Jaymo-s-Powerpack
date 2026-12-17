# The Within: Reason's strings on our own engine (plan)

This is the plan for step 1's engine work in the Within build plan. The move data and the on-hit effects are in
already. This PR does not build the engine; it describes it, with the real files it touches.

## Where things stand

- **The string.** Reason's 4-hit string is Combo Clash's (shipped as its unmodified jar). Our side of it is
  `src/main/java/com/jaymospowers/compat/ComboClashCompat.java`, about 2,000 lines that reach Combo Clash by
  reflection and its M1 hook (`ComboAPI.registerM1Hook`: `allowed`, `damage`, `landed`). Around 65 other source files
  call into it (dodges, tempo, bash, heavies, the air combo, powers' strikes).
- **Mixins on Combo Clash.** Server: `mixin/comboclash/CombatEventsMixin`, `CombatManagerMixin`
  (`jaymospowers.comboclash.mixins.json`). Client: `client/mixin/comboclash/AnimStateMixin`, `ClientCombatMixin`,
  `CombatHudMixin`, `CombatAnimMixin`, `HitFeelMixin`, `HitFxMixin`, `PlayerPoserMixin`
  (`jaymospowers.comboclash.client.mixins.json`). Our client side is `client/compat/ComboClashClient.java`.
- **Move sets.** `compat/ClashMoveSet` is the interface each set fills (`swing`, `held`, `cancelled`, `reach`,
  `damage`, `landed`). `ComboClashCompat.ownSwing` asks them in order: `TailClash`, `ApeClash`, `BloodClash`,
  `ChronoClash`, `WebClash`, `SpringBlades`, `BoxingClash`, `ZFighterCombo.CLASH_SET`, `KatanaForms.CLASH_SET`,
  `ZFighterSwordTechnique.CLASH_SET`, `BayonetClash` (with TaCZ), `BetterCombatClash` (with Better Combat).
- **Picks and stances.** `combat/StringPicks` holds the blow picked for each place of a string; `combat/StringStances`
  saves whole sets of picks as stances, swapped on the ] wheel; `client/combat/StringsStylesScreen` is the menu.
- **Kitchen's engine.** Vanilla+ already runs its own string with no Combo Clash:
  `kitchen/src/main/java/com/jaymoskitchen/pw/combat/CombatMode.java` (string, held heavies, launcher, cancels, being
  hit; packets `Blow` and `Held`), `CombatStance`, `ClashPoise`, `HeavyBlows`, `StringMoves`, and its client
  `kitchen/src/client/java/com/jaymoskitchen/pw/client/combat/CombatModeClient.java`. It was built to Powers' rules so
  tells, tempo, bash and the heavy hold work on it the same way.
- **Move data (this PR).** `data/jaymospowers/within_moves/*.json` (98 groups, from `tools/within_moves.py`), loaded by
  `combat/moves/MoveData`. Each move has `speed` (quick, medium, heavy), `footing` (same, switch, turn, both),
  `props` and `hits`. `combat/moves/MoveEffects` lands the hits through `ComboClashCompat.landed`.

## The engine

1. **Port Kitchen's `CombatMode` into Powers** as `combat/strings/StringEngine` (server) and
   `client/combat/StringEngineClient` (client), keeping the shape Kitchen proved: a click sends a `Blow` packet, the
   server keeps the string's place, wind-up and impact tick, the held key (`Held`) turns the blow into a heavy, Jump
   held makes it the launcher. Kitchen keeps its own copy; nothing in `kitchen/` changes.
2. **Keep `ClashMoveSet` as the move-set interface**, renamed to `StringMoveSet` once nothing else uses the old name,
   and call the 12 sets from the new engine in the same order. The engine fills `Blow(fourth, jump, rate, outOfDash,
   impact)` itself. `ComboClashCompat`'s public helpers that other files call (`held`, `blowNumber`, `windingUp`,
   `blocking`, `swinging`, `daze`, `stun`, `knock`, `steady`, `giveWay`, `ownedBy`) move to the engine with the same
   names, and `ComboClashCompat` forwards to them, so callers move over one at a time.
3. **Timing from the data.** Each blow's wind-up and recovery come from its move's `speed` (quick, medium, heavy)
   instead of Combo Clash's single pace; a weapon's Better Combat `upswing` still sets where the peak sits inside it.
   The hit-time call into `MoveEffects.landed` stays as it is, now from the engine.
4. **Replace the 9 mixins** with the engine's own code: the attack-click backstop (`CombatEventsMixin`), the air game
   giving way (`CombatManagerMixin`), the held heavy's pose (`AnimStateMixin`), the client stepping round our moves
   (`ClientCombatMixin`), no guard gauge (`CombatHudMixin`), the dash blow's fade (`CombatAnimMixin`), tamed hit feel
   and no own-hit stars (`HitFeelMixin`, `HitFxMixin`), and dodges owning the body (`PlayerPoserMixin`). Each becomes a
   plain rule in `StringEngine`/`StringEngineClient`, since the engine is ours.
5. **Input order.** About 16 client files (`client/combat/GuardKeyClient`, `client/combat/BashClient`,
   `GrappleClient`, `BoxingClient`, `WeaponThrowClient` and others) register their tick and attack handling in the
   phase `ComboClashClient.BEFORE_CLASH`, before Combo Clash's client. The phase moves to the engine's client
   unchanged, and the engine takes the attack key after it, so the guard, F+M1 and the rest keep first say.
6. **Combo Clash comes out last**, once every caller goes through the engine: the M1 hook, the reflection, both mixin
   files and the jar.

## The Footings stance

**Taken out (Andy, 2026-12-17: "I also dont think the footings screen is necessary").** It made no difference you could
see: nothing drew the footing, nobody else used it, and off (the default) it did nothing. The stance, its saved moves
and its editor page are gone; the editor's page becomes where executions are set. Moves still keep their `footing`
change, which the String page uses to mark each link between blows clean or not. What follows is the plan as it was.

A second kind of string, chosen as a stance beside the normal one. Normal strings stay as they are: one looping string
per weapon (and per boxing style, the Z Fighter's hands, each power's set).

- **Four footings.** A fighter always stands in one of four footings: which foot leads (left or right) and whether the
  body is square or turned. This is our proposal for what the four are; the move page only names how a blow changes
  footing, so Andy should confirm the four.
- **Each blow ends in a footing.** A move's `footing` says how it leaves you: `same` (as it started), `switch` (the
  other foot leads), `turn` (square to turned, or back), `both` (switch and turn). The next blow is picked from the
  footing you are in, so a string in this stance is a path through the four footings, not a fixed loop.
- **The string in this stance.** For each footing the player sets a short list of moves (in the editor, step 4 of the
  build plan). The engine throws the next move set for the footing you stand in and moves you to the footing it ends
  in. Since steering (step 7) a footing's four moves are its W, A, D and S, and the string's fourth blow is the finisher
  as in the normal string (the held heavy, the launcher and the lunge work as there).
- **Where it lives.** A stance is already a saved set of picks (`StringStances`). A Footings stance is the same record
  with a flag and four lists, one per footing, saved in `StringPicks`'s attachment. Swapping it on the ] wheel works as
  today. The engine keeps the current footing per player and resets it to square, right lead when the string resets.
- **Shown.** The footing is synced to clients so the body clip starts from the right foot. Left and right versions of
  a move (build-plan step 4) mirror the clip for a left lead.
- **Properties that move the body.** `ducking` (under a high blow), `hopping` (over a low one) and `sidestep` (off the
  line) need the engine to own the body for those ticks: a small step or dip clip from `tools/combat_animations.py`,
  and a check in the engine's being-hit code that lets a high or low blow pass. They are stored in the data now but do
  nothing until this step. `armoured`, `stopping` and `double` already work in this PR.

## Order of work

1. The engine beside Combo Clash, off by default, with Kitchen's string ported and the 12 sets called from it.
2. Move callers of `ComboClashCompat` over, group by group (tempo, dodges, bash, heavies, air combo, powers).
3. Speed-driven timing from the move data; ducking, hopping and sidestep.
4. The Footings stance and its sync.
5. Turn the engine on, take Combo Clash and its mixins out.
6. Abilities in strings (Andy 2026-12-16 picks): `combat/strings/AbilityLinks` gates every ability input against the
   blow (wind-up takes the blow back, recovery links for a quarter less, Andy's "none" abilities wait for the blow to
   end); `AbilityStarts` is the table of how each ability is pressed; `AbilityPlaces` throws one set at a string's place
   or footing (the weapon's own blow when it can't go; a quarter harder on the finisher). The Within shadow uses the
   caller's power through its gifted folk's kit (`core/gifted/GiftKit`).
7. Steering with the movement keys (Andy 2026-12-17 picks, `combat/strings/Steer`): the key held at the click picks the
   blow's place (W, A, D, S; none = W, A, D in order), the finisher is a fifth place always thrown as the fourth hit
   and knocks back, or throws limp anyone well under the striker's power level. Places left on default throw by shape
   (W an overhead or thrust, A and D the side cuts, mirrored or stock where missing, S a thrust); W, A and D step their
   way, S walks on at full pace and switches the lead foot. Picks saved before had the finisher fourth: that pick is S's.
   Called opponents throw keys at random with the finisher every fourth. Sprint attacks come in a later PR.

## Not checked

The move data's fingerprints of each weapon's Better Combat attacks match today's weapon files; a weapon whose attacks
change later gets no move data until the survey is run again (`tools/within_moves.py`). Nothing here has been played.
