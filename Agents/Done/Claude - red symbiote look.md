---
status: done
task: Red symbiote suit fixes (model off, gear not hidden, black first-person arms, tendril formation) and red toying with your helmet/harness on first bond
branch: claude/red-symbiote-look (+ claude/symbiote-npc-crash)
with: 
pr: 2892, 2893 (both merged)
mods: powers, kingdoms
versions: 
started: 2026-12-07
owns:
  - src/main/java/com/jaymospowers/power/web/WebRedToy.java
  - src/client/java/com/jaymospowers/client/power/web/WebSuitGrowth.java
---
# Claude - red symbiote look

**Task:** Andy's clips (Videos/Clips 2026-12-06 23-43-59 and 23-45-18): the red suit's model is off, gear isn't hidden, first-person arms are black, attack tendrils form wrong. And red should toy with you after its first look: take your helmet and/or harness, hold them up, "why do you need these?" / "you'll see, I'm MORE than enough."

## Plan
- Toying (WebRedToy + Harness.takeOuter via KingdomsCompat.takeHarnessPiece): done, committed 9b2c0604c1 in worktree C:\Users\toopo\wt\red-symbiote-look.
- Living Armor's ported body counts as cover (WebSuitGrowth.covered): done.
- Model: not fixed. Clip frames show flags=41 (SUIT+BULK+TENDRILS) but no WebSlender body drawn in third person, only the player's own body with red tendrils all around (some out the front). In first person (firstperson mod on) big flat red slabs near the camera and black clawed hands. Root cause not found; suspects: slender build gating (WebHulk.flow -> holders invisible), MCA's model path in WebSuitGrowth.applyModel, and #2780's ported renderers.

## Notes
- 2026-12-07 Andy: red "differentiates itself, it doesnt like you, it uses you, because the bind WORKS"; chance to throw your gear far with a taunt. Done (8e1c9e9088): red's unvoiced lines say I (13 voiced say.red lines still say we: re-voice needed), 1 in 3 flings the gear tens of blocks, red_toy.throw.N.
- claude/symbiote-npc-crash (f895983340, worktree C:/Users/toopo/wt/symbiote-npc-crash, from master 35f07350e9; cherry-picked onto the red branch): Living Armor crash (WebBloom.open null unboxed, WebSymbioteClient:692; Andy's crash 09:04 with a white host); inhabited mobs waste without a hit (WebInhabit.waste); a red hunting villager forgets HURT_BY/NEAREST_HOSTILE and walks by WALK_TARGET; Kingdoms Frights.standsFirm true for Oddities.monstrous; tendrils on a mutation form take its average colour (SymbioteFormTint; Andy's clip: red villager in teal CYANIDE form, red tendrils).
- Dev runClient is broken on master (Stormie's Spiders wants fabricloader >=0.19.5 / fabric-api), unrelated to this branch.
- Test Prism instance "Red Test (Claude)" holds this branch's jars; its PreLaunchCommand (packwiz) is blanked so it doesn't overwrite them. Delete it after, with Andy's OK.
- Andy's own instance has two Powers jars (0.31.57 and 0.31.71).
- Lines use "We" (symbiote voice), not Andy's "I'm".
- Branch needs a rebase on master; change notes not written yet.

## Done
- #2892 merged 2026-12-07 (crash, hosts hunting, tendril colour). #2893 (red toy, I-voice, throw) merged 2026-12-07 at Andy's word.
- Red big body still not drawn: needs in-game look (game window can only be approved from the desktop app, not Remote Control).
Not tested in a live game: needs Andy to allow Prism Launcher for computer use.
- 2026-12-07 11:31 PR #2892 is merged into master; moved to Agents/Done.
- 2026-12-07 1:20 PM #2894 merged at Andy's word: red body drew black because 26.3's eyes pipeline blends translucent and the glow sheets were opaque black (fixed six sheets); first-person crown kept to back/shoulders on the strain's body; off hand emptied while the big body is on, inhabited mobs drop theirs. Played in "Red Test (Claude)"; not tried: black/white big heads, mutation glows, mob off hand, first-person strikes.
