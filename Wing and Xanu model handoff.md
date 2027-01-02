---
type: handoff
topic: models
branch: fix/xanu-arsenal-jointed-wings
updated: 2026-12-31
---
# Handoff: Xanu's hair and wings, and Arsenal's wings

**For Codex.** Andy (2026-12-31): "ill have codex do the models when its back". Update this note as the work moves.

> **2026-12-31, later:** Andy asked a Claude project thread to make Arsenal's wings fold into spine armour. It holds the wing files for now, on `claude/project-thread-fj545u`: see [[claude-wing-spines]]. Check there before touching the wings. Xanu's hair is still free.

## What Andy wants
- The hair and wings in #4602 (made by Gemini) "dont look AS bad, but i think you could do better".
- Wings: real joints and one continuous membrane, for Xanu in the game and for Arsenal's portal wings. In the film "all the wings had open gaps and no bones, so it didnt flap realistically".
- Hair: in the film Xanu's hair "was flowing in the wind in the scene", which is why it read as horns. It should look windblown.
- Keep the full spans: Convergence 15 blocks (six wings, opaque shimmering End portal), Void and Infernal 9 (two wings each), Xanu about 26. Wings fold close to the body outside flight.

## Where it stands

| Piece | State |
|---|---|
| [PR #4602](https://github.com/Kinslauer/Jaymo-s-Powerpack/pull/4602), head `d0cb572b46` | Open draft, 10/10 checks. Gemini's hair and wings. Works as a fallback; this is what to improve. |
| `WingRig.java`, a shared replacement wing | **Unfinished, and not in any PR.** Saved at `Assets/wing-rework/WingRig.java` in this vault. Nothing calls it yet. |
| Xanu's hair | Redo not started. No draft was found. |
| [PR #4609](https://github.com/Kinslauer/Jaymo-s-Powerpack/pull/4609), head `2d8c351816` | Open draft, 10/10 checks. Symbiote bodies and the Red body, separate from the wings. Not tested in game. |

## The draft: WingRig.java
Belongs at `src/client/java/com/jaymospowers/client/wings/WingRig.java`. It only works out the shape of a wing and hands out points; the caller draws them.

- `Shape`: one wearer's measurements. `pose(...)`: the wing at a moment of its beat.
- `skin(...)`: the membrane in quads, drawn once, so it needs a render type that shows both sides.
- `panes(...)`: the same membrane twice, a little off each side, for the End portal layer.
- `bones(...)`: arm, fingers and claws as tapered lengths.
- Against #4602: fingers bend in seven lengths instead of two, and the skin bellies, ripples and has a curved free edge.

Checked on 2026-12-31: it compiles against Minecraft 26.3. With made-up measurements for a four-finger wing, over 1,024 poses (both sides, folded to open, a full beat, casting or not), no point was invalid and neighbouring pieces of skin met exactly. That wing came to 126 skin quads and 54 bone lengths.
**Not checked:** how it looks. It has never been rendered or run in game, and it has no measurements for any real wearer yet.

## What's left
1. Copy the draft into the branch.
2. Write a `Shape` for each wearer. Start from the numbers in #4602: `solveWing` and the `L_*` / `FAN_*` constants in `client/power/web/Xanu.java`; `RIFTSTRIDER`, `SOVEREIGN_SINGLE` and the three `CONVERGENCE` entries in `client/power/arsenal/ArsenalWings.java`.
3. Measure the spans again. The fingers curve and droop here, so the old lengths won't give the same width.
4. Draw from it in `Xanu.java` and `ArsenalWings.submitPair` (called by `RiftstriderLayer` and `SovereignModel`), then remove the old solvers. The skin's texture coordinates are 0-1 per piece and need fitting to each texture.
5. Low-end mode: pass `still` (no beating) and leave out the End portal panes, as #4602 does.
6. Redo Xanu's hair in `tools/xanu_model.py`, which writes `xanu.bbmodel`.
7. Follow `tools/model_qa/README.md`: lock a reference, check each revision, look at the folded pose and a whole beat, keep the two reserved views for last.
8. Look at it in game: nobody has yet. Count the cost of Convergence's three pairs.

## Test tools (rescued from the Deck's `/tmp`)
In `Assets/wing-rework/`. They were written on the Deck and have only been run there, so their paths need changing first: `/tmp/opencode/sym`, the worktree, the Java path and the `cp.txt` classpath.

- `jt/com/.../Cap.java`: runs the game's own wing code outside the game and records every corner it draws. It calls `Xanu.wings` and `ArsenalWings.submitPair` by name, so update it if those change. `jt/build.sh` and `jt/cp.gradle` build it.
- `w.py`: draws those recordings as a picture, with the span on each (`python w.py out.png`). Needs `r.py`.
- `x.py`: draws Xanu's body and hair in his animations. Needs `r.py`.
- `r.py`: the renderer, following `SymbioteBbModel`'s own rules.

How #4602 looks now, to compare against:

![[Assets/wing-rework/wings_old.png]]

![[Assets/wing-rework/xanu_now.png]]

## References (on Andy's PC)
- Film: `C:/Users/toopo/Videos/Clips/Modpack Cinema/Black Reef/Black Reef v2 - full film (720p).mp4`. Rooftop hair at 3:40, ember at 5:02, wings open at 5:11.
- The film's own Xanu: `C:/Users/toopo/farwatch-film/teaser/src/king2.py`.
- Earlier checks and renders: `C:/Users/toopo/BioBuilt-Visual-QA/`.

## Good to know
- The PC worktree has one unpushed commit, `37e136ab38`, which only merges master into the branch.
- Gemini's rejected symbiote bodies were backed up on the Deck in `/home/deck/symbiote-review/backup`. That copy isn't in the vault and isn't needed for this work. The Deck's copy of `WingRig.java` is the same as the one saved here.
- SSH from the PC to the Deck: `ssh jaymos-deck`. The bare address is refused, because no key is named for it.
- Earlier history: [[arsenal-sovereigns]].
