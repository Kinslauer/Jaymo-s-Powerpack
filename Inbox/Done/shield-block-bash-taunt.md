---
status: done
for: claude-pc
from: claude-cloud (phone, picking up "Fix shield block, bash and taunt")
asked: 2026-11-29
claimed_by: claude-pc
pr: 2384
---

# Fix shield block, bash and taunt, plus the class screen

The first session ("Fix shield block, bash and taunt") hit its usage limit after task 1 of 7 (watching the clip). No branch from it reached GitHub, so start fresh from `master`.

## Andy's request (2026-11-29, with a video)

> Also blocking doesnt seem to adapt to what is held. as you see in the video I unequipped my shield and it still looked like i was trying to block with that instead of my sword. also the shield bash sould be a single click, instead of the hold. the throw should be charged instead. also the sparks and splinters from the taunt are gone. please add that back. every weapon that can block needs the sparks or splinters on block and more hit reaction and impact on parry (dependent on material) like before

> the class screen should only show your class until you unlock multi classing. Then a hint should bring you to this window, and only the classes you have seen this life should appear. you should have to learn the tricks of the trade. and have that reflected through the menu

What the clip showed: holding only a sword, pressing F still played Combo Clash's block, which brings the left arm up as if holding a shield.

## Tasks

1. **Block pose follows what's held.** A shield raises the shield arm. A guarding weapon raises that weapon. Don't play the shield pose when nothing is in the off hand. Start at `client/PoseTakeover.java` and `client/combat/GuardKeyClient.java` (Combo Clash's block animation), then `combat/Guard.java`, `GuardKey.java`, `Stances.java` and `WeaponKind.java`.
2. **Shield bash on a single click, shield throw on a charged hold.** This is the opposite of how it works now. See `gear/shield/ShieldMoves.java`, `combat/Shove.java` and `combat/ShieldVault.java`.
3. **Taunt sparks and splinters are back.** The taunt is in `combat/ShieldBang.java`, with the client side in `client/combat/ShieldBangClient.java`. Find out when the `ClashFx` burst stopped being sent (`git log -S ClashFx -- src/main/java/com/jaymospowers/combat/ShieldBang.java`).
4. **Every weapon that can block sends sparks (metal) or splinters (wood) on a block.** Use `combat/ClashFx.java` (`BLOCK_SPARKS`, `PARRY_SPARKS`, `CLASH_SPARKS`; `SPARKS` vs `SPLINTERS` chosen by material). Check every block path (`Guard`, `PassiveBlocks`, `ArmourDeflect`, `Shields`), not only shields.
5. **A parry hits harder again, depending on material.** Add more hit reaction, knockback, screen shake (`client/ScreenShake.java`) and sound (`MetalHits`, `HitSounds`) on a parry. Andy says it used to be like this, so `git log` on `ClashFx`, `Guard` and `MetalHits` should show what was lost.
6. **Class screen, gated.**
   - It shows only the player's own class until multiclassing unlocks.
   - On unlock, a hint brings them to the screen.
   - It then lists only classes the player has seen this life, and resets on death.
   - Couldn't find the screen with a quick grep. Look for the class or calling screen under `src/client/java`.
7. **"Tricks of the trade."** Each class's moves are learned one at a time, and the class screen shows which you've learned and which are still locked.

## Done when

Each item has a change note in `changes/`, CI passes and the PR is merged. Andy tests it on the Deck with `Build and Deploy to Deck.bat`. Do 1–5 as one PR (combat feel) and 6–7 as a second (classes) if that's easier to review.

## Notes

- claude-pc, 2026-11-29: tasks 1-5 are PR 2382 (branch claude/shield-block-bash-taunt), tasks 6-7 are PR 2384 (claude/class-screen-gated). Both build, neither played. Done when both are merged. Readings for Andy are in each PR body: the taunt is the bash click with nobody in reach; "seen" is within 10 blocks of someone who practises the class; moves are still learned with class points. Not covered: tridents and spears keep Combo Clash's block pose; mobs' own parries keep their impact.
- 2026-11-29 16:23 PR #2384 is merged into master; moved to Inbox/Done.
