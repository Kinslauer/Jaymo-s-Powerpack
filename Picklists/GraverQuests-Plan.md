---
type: plan
status: handed over
picked: 2026-12-30
updated: 2026-12-31
page: https://claude.ai/artifact/X2D5yYcC6UGtuEEyvUgCUu
prs: 4523 (merged), 4535, 4538, 4540, 4541 (drafts, every check passes, none merged)
---

# Graver quests: build plan and hand-over

Andy stopped Claude's build early on 2026-12-31 (UTC), then asked: "put all this work in the vault". Anyone can pick it up from here. His answers are in [[Picklists/Graver-quests pick-list]].

**One night is in the game** (the first night of The Lantern That Went Out, #4523). Four more pull requests are written and pass their checks. **Nobody has played any of it.** All of it is Kingdoms, so Reason only.

## Where it stands (checked 2026-12-31)

| Part | What | State | Card |
|---|---|---|---|
| 1 | The Lantern That Went Out, all three nights | Night one merged (#4523). Nights two and three are PR #4535. Filmed, with faults to fix first | [[Inbox/graver-quests-1-finish-the-open-prs]] |
| 2 | What the Well Was Promised | Written, PR #4538 | the same card |
| 3 | The Wolf in the Wood | Written, PR #4540 | the same card |
| 4 | The Last Lantern | Written, PR #4541 | the same card |
| 5 | The Night Bell, and the bell that calls everyone in | Not in any branch. A first version of the bell was written and never pushed, so it's lost | [[Inbox/graver-quests-2-the-night-bell]] |
| 6 | Knocks at your own door, places that keep the mark, days between | Partly there, see below | [[Inbox/graver-quests-3-knocks-marks-and-days]] |
| 7 | The other 21 tales with a night watch | Not started | [[Inbox/graver-quests-4-the-other-watches]] |
| 8 | Light and rooms | Not started | [[Inbox/graver-quests-5-light-and-rooms]] |
| 9 | Half of the 22 small errands | Not started | [[Inbox/graver-quests-6-small-errands]] |

Voices come last: he picked words first, then he makes the voices himself with his own tool.

## The parts he picked, one by one

| Part | State |
|---|---|
| Nights that happen around you | In the game (#4523), `NightPlay` |
| One plain aim | In the game (#4523), the tale's `aim` line |
| Silence before it comes | In the game (#4523), `silence` |
| A soft light on whoever's talking | In the game (#4523) |
| One new rule at a time | Done in the writing. The Lantern, the Well and the Wolf each have one in their tale notes |
| Your lamp runs down | PR #4535, `lamp`. **Has a fault**, below |
| Somebody you like can be lost | PR #4535 (the keeper's girl), and the Well and the Wolf |
| Days between | The Lantern only (#4535). 77 tales make you wait |
| Knocks at your own door | Only the move `knock` (#4541), three knocks at the door nearest a place. A friend's own knock isn't built |
| The place keeps the mark | Only inside those tales. No general version |
| The bell calls everyone in | Not in any branch |

## The four pull requests

They are stacked, each holding the ones before it. Merge them in this order, as **merge commits, not squash**, because a squash makes the next one conflict. GitHub showed no conflict with master on 2026-12-31.

1. **#4535** `claude/lantern-nights`
2. **#4538** `claude/marlow-well`: `Steading.java` puts up the Marlow house and a real well shaft
3. **#4540** `claude/wolf-nights`: `TaleGrounds.java` puts up the steading, fold and hollow
4. **#4541** `claude/last-lantern`

After each merge the Release job deletes the change notes it used. Merge master into the next branch, and `git rm` those notes if they come back as a conflict.

## What the films showed

Four nights were filmed in the real game in the cloud, one picture every second and a half. A sheet of twelve from each is in `Assets/graver-quests/`. Every picture is on the branches `claude/night-shots-out-first_night-fed`, `-second_night-late`, `-third_night-fed` and `-third_night-lost`, with the game's log. The films covered #4535 only.

What works: the dead come up on cue, walk in and stand by the light, the lord comes on the third night, the night runs on to morning, and they go down again.

![[Assets/graver-quests/lantern-night-1.jpg]]
![[Assets/graver-quests/lantern-night-3-fed.jpg]]
![[Assets/graver-quests/lantern-night-3-falls-over.jpg]]

### Faults, none fixed

Faults 2 and 4 show on the first night too, which is already in the game.

1. **The lamp gets filled by somebody else, so the third night can't be lost near a town.** In the film where nobody fed it, it burned low for a few seconds, then stood up full, and the night ended as kept. Second night, the same: it never went out though it was left until late. The likely cause, from reading the code and not proven: `Lamplight.pass` has any grown villager within 4 blocks fill a lantern that is under a day's fuel (`Lanterns.topUp`), and `NightPlay.burn` takes any new fuel as the player's (`lamp.fed`). The keeper's girl or a passing townsman would do it. Try making `Lamplight` leave a watch's lamp alone while it burns down, and add a game test with a villager beside it. The present test (`theLampRunsOutAndTheWatchIsLost`) has nobody there, which is why it passes.
2. **The girl stands right in front of you.** `bring` puts her 5 blocks out on your side of the light, which is where you'd stand 6 blocks out. On nights one and two she hides the lantern and the dead for the whole night. Bring her in to one side, or have `NightPlay` pick a spot clear of the player's view.
3. **On the third night you fall over.** In both films, as the girl arrives, the screen goes black like closing eyes and the player ends up lying on the ground. No key was pressed and health was nearly full. The view stays on the grass from then on. The cause wasn't traced. `lantern-night-3-falls-over.jpg` shows it.
4. **People fight at the watch.** Townsfolk near the light shouted, hit and were hit, and the player lost health in all four films (on the second night from 8 to 1 in one go). It wasn't traced. It may be the three guarding the light, who strike whoever stands in it, or a villager who starts a fight. The films ran in a flat test world with a village around the mound, so check a real mound too.

Smaller ones:
- The aim line is cut short on screen: "Keep a light for them, three".
- "(after dark)" stays at the end of every line, though it's already dark.
- Beginner tips and a villager's "Shutters are goin' up" sit over the scene. A watch should hold those back.

### Filming again

`kingdoms/src/film/java/com/jaymoskingdoms/NightShots.java` and `.github/workflows/night-shots.yml` on the branch `claude/night-shots-probe`. A push there films it, and the pictures land on the `night-shots-out-*` branches. **Never merge that branch.** Its run always reads as failed, because it stops the game by throwing "all taken, stopping here".

## How it's put together

- **`NightPlay.java`** plays a watch out. Each line of a `"do": "vigil"` step may have `play`, a list of moves done as that line comes. The moves are listed at the top of the file and in `docs/StoryQuests-Plan.md`.
- **A move is timed by the clock**, so nobody is late for their line. Whoever is brought on does nothing of their own.
- **A watch is kept in memory only.** If the game stops, it starts again from its first line.
- **`tools/tale_check.py`** checks every field. Run it on every tale you change.
- **`docs/tale-notes/`** has the true account of each tale: what really happened, what each person never says, the rule of the night, who can be lost, and what's planted where. The Lantern's is on #4535's branch, the others on theirs.
- Fabric's downloads were blocked in the cloud, so GitHub's checks were the only compiler there.

## How he wants them made (all picked)

1. Write what really happened first. Every line and object comes from it.
2. A page on each person, with one thing they never say until it matters.
3. A list of what's planted and where it pays off.
4. A cold read by somebody who doesn't know the story.
5. Film it, look, fix, film again.
6. Play it as a newcomer, then do it wrong on purpose.
7. One agent carries a tale all the way, so it keeps one voice.

Steps 1 to 3 are done for the four tales. Step 5 is done once for the Lantern. Steps 4 and 6 aren't done for any.

## Rules his answers settle

- Grave tales, with lighter ones between. Dread and loss, and nothing that jumps out at you.
- Show what a thing does before it can hurt anyone. Now and then somebody tells you a rule that's wrong.
- You get a fair chance to save whoever can be lost.
- Every old ending of a tale still works.
- New lore paragraphs need Andy's OK. None are waiting from this work.

## What Lampblack does

Vis made it with one Claude working alone for about eight hours, not a chain of agents. What repeated was the checking. The brief is at https://visbuilds.com/v/minecraft-horror/.

- Its nights run on one timed script, with people, sound and light on cue.
- One aim a day, and one new rule.
- Its look comes from its own terrain shader, which would fight Sodium and our shader pack. So our lighting is placed lamps, hearths and windows.
- No code, sound or picture of it is in these branches. Its jar isn't in the vault, because this repo is public.
