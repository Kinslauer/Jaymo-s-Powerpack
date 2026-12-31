---
type: plan
status: handed over
picked: 2026-12-30
updated: 2026-12-31
page: https://claude.ai/artifact/8Eswu1rgZsFyiaZbT5MB5w
prs: 4519, 4524, 4525 (all drafts, none merged)
---

# Sky-watchers: build plan and hand-over

Andy stopped Claude's build on 2026-12-30, then asked on 2026-12-31: "put all this work on the vault". Anyone can pick it up from here. His answers are in [[Picklists/Sky-watchers pick-list]], and he picked everything.

**Nothing is in the game yet.** The first two parts are written and pushed, in three draft pull requests. The rest isn't started. Nobody has played any of it.

## Where it stands (checked 2026-12-31)

| Part | What | State | Card |
|---|---|---|---|
| 1 | What each of them knows and says | Written. PR #4519, all checks pass | [[Inbox/sky-watchers-1-finish-the-open-prs]] |
| 2 | The warning: letters, then the caller, fires and town | Written. PR #4524 and PR #4525 don't compile yet; one known cause | the same card |
| 3 | The telescope, sphere, observatory and journal | Not started | [[Inbox/sky-watchers-2-instruments]] |
| 4 | The last day by the great gun, and what changes afterwards | Not started | [[Inbox/sky-watchers-3-last-day-and-after]] |
| 5 | Rough charts of uncharted worlds | Not started | [[Inbox/sky-watchers-4-rough-charts]] |
| 6 | Four stories | Not started | [[Inbox/sky-watchers-5-star-that-isnt-there]], [[Inbox/sky-watchers-6-the-cup]], [[Inbox/sky-watchers-7-nobody-believes-them]], [[Inbox/sky-watchers-8-somebodys-looking-back]] |

The design is also in the repo as `docs/Sky-Watchers-Plan.md`, on the #4519 branch until that merges. That file numbers the stories 5 and the charts 6.

## The three pull requests

They are stacked. Merge them in this order, as **merge commits, not squash**, because a squash makes the next one conflict.

1. **#4519** `claude/sky-watchers-know`: "What have you seen up there?" under "Ask about the stars", for all four.
2. **#4524** `claude/sky-watchers-letters`, on top of #4519: hermits' letters, and the Farwatch's post in place of the red chat line.
3. **#4525** `claude/sky-watchers-callers`, on top of #4524: the hermit at your door, the violet fires, the stargazer telling the town.

**Why #4524 and #4525 fail:** in `kingdoms/.../SkyLetters.java`, line 58, the record `Kept` has a part called `wait`. Java doesn't allow that name on a record. Rename it (`till`, for example) there, in the codec and wherever `k.wait()` is called. Fix it on the letters branch, then merge that into the callers branch. The compiler stopped at these errors, so more could show up after them.

**Since they were written,** master has gained the Pangaea and falling-world work (from #4552 on). Two things to look at after merging master in:
- `Incursion.java`: a falling world now hangs back and rushes in at the end (#4557). `State.gap` is still its steady clock, so `SkyWatch.left` still counts the time right. But it looks small for much longer: with half its time gone it has come less than a fifth of its way. Some lines were written for the old steady approach, such as the stargazer's “It's bigger every night. You don't even need the glass.” (`gazer.up.home.far.0` in `lang/parts/sky-watchers.json`). Read the far and closing lines and the letters against what's now in the sky.
- `Incursion.java`, `JaymosKingdoms.java`, `IncursionTests.java` and the Kingdoms gametest `fabric.mod.json` changed on both sides. GitHub reported no conflict on 2026-12-31.

## How it's put together

- **Powers `power/zfighter/incursion/SkyWatch`** says what can be seen from home: which worlds are falling, how near and how long is left, whether two lights are drawing together, which world Perfection holds, and which way the three far galaxies lie. Public and plain types, because Kingdoms calls it by name.
- **Kingdoms `SkyWord`** is the only thing in Kingdoms that asks it. Without Powers it says nothing is up there.
- **`Comings.signs`** settles up to three days ahead whether the next world is one that nobody sees in time (one in eight), so a warning and what comes agree. The odds didn't change.
- **`SkyWatchers`** has the talk for hermits, stargazers and an observatory's cartographer. Star-readers are Powers' (`power/xenoform/StarReaders`).
- **`SkyLetters`** keeps on the Overworld what there is to write about, and on each player the last thing they were written. Nobody gets one twice, and someone who joins late still gets theirs. A hermit you've met writes by name (`FRIEND`).
- **`HermitCaller`** (once per player, ever), **`HermitFire`** (the block, puts itself out), **`SkyCriers`** (the stargazer in town and the drawings on the boards).
- An incursion lasts four days of play, about 80 minutes (`Incursion.TICKS`), and starts closing in at half.

**Operator tests:** `/skywatch letter worry|wrong|sorry|home|late|world|post`, `/skywatch caller`, `/incursion start home`, then `/incursion near 10|40|60|80|97`.

## Rules that Andy's page settled

- Nobody at home has ever seen one of the people on a falling world. Only the Patrol and time travellers have.
- Nobody gives away the Gatekeeper, the masked sisters, or what it's like up there. The hermits know somebody stops them now and then, and not who.
- About one world in eight still catches the hermits out too.
- Hermits on the islands, out at sea and in the hollow oaks all count.
- Star charts, stardust hints, Maw dust, tablets and band plans stay on sale as they are. What ordinary villagers say (`SkyTalk`) stays too.
- No player commands and no chat text. Operators get a way to test each part. Reason only, not Vanilla+.
- One pull request per part. New user-visible text follows the lore's voice; no real-world or Marvel names.

## Not yet known

- Whether the cottage villages' observatory building has a telescope or an armillary sphere standing in it. No code puts one there. The building is the `observatory` lot of the Hearthstead pieces; look inside one before part 3.
- Nobody has looked at any of this in the game.

## The lore paragraph

Andy approved it as it is on 2026-12-30, to go into [[Lore]] once these people are in the game, which is when parts 1 and 2 are merged:

> The hermits keep charts. Nobody asked them to. Each one gets a roll of them from whoever had the island before, and the first thing you do up there, before you’ve so much as swept the floor, is take the oldest sheet outside on a clear night and count. There are always fewer. Nobody living has seen one go. They only know that two lights draw close together first, and that it takes about as long as it takes to finish a loaf. Down in the towns people laugh at anyone who stays up to look. The star-readers don’t laugh. They’ve found hinges.
