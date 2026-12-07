---
status: waiting-on-andy
task: Red symbiote suit fixes (model off, gear not hidden, black first-person arms, tendril formation) and red toying with your helmet/harness on first bond
branch: claude/red-symbiote-look
with: 
pr: 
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
- Dev runClient is broken on master (Stormie's Spiders wants fabricloader >=0.19.5 / fabric-api), unrelated to this branch.
- Test Prism instance "Red Test (Claude)" holds this branch's jars; its PreLaunchCommand (packwiz) is blanked so it doesn't overwrite them. Delete it after, with Andy's OK.
- Andy's own instance has two Powers jars (0.31.57 and 0.31.71).
- Lines use "We" (symbiote voice), not Andy's "I'm".
- Branch needs a rebase on master; change notes not written yet.

## Done
Not tested in a live game: needs Andy to allow Prism Launcher for computer use.
