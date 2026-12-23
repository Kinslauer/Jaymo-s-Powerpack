<!-- Written by tools/vault_sync.py on every sync (2026-12-23 11:07). Don't edit. -->
# Vault health

Problems in the live notes, found on every sync. Nothing here is fixed by itself: whoever reads it (the coordinator's hourly check, a bot, Andy) fixes the note, and the line goes away on the next sync. `python tools/vault_sync.py --health` prints the same list.

**10 problems.**

## Statuses the pipeline doesn't know

- [[Inbox/design-notes-from-youth-memory|design-notes-from-youth-memory]]: `status: (none)` (known: blocked, changes, claimed, done, in-review, open, ready, sent, writing)
- [[Agents/city-origins-draft|city-origins-draft]]: `status: (none)` (known: blocked, done, in-review, merged, ready, running, sent, stalled)
- [[Agents/codex-black-bear-guard|codex-black-bear-guard]]: `status: (none)` (known: blocked, done, in-review, merged, ready, running, sent, stalled)
- [[Agents/codex-combat-defense|codex-combat-defense]]: `status: (none)` (known: blocked, done, in-review, merged, ready, running, sent, stalled)
- [[Agents/codex-fiery-client|codex-fiery-client]]: `status: (none)` (known: blocked, done, in-review, merged, ready, running, sent, stalled)

## Stalled agent notes

- [[Agents/long-defence-one-take-in-game|long-defence-one-take-in-game]]: stalled, last change 2026-12-23. Restart it, or set it done and move it to Agents/Done/ if the work is finished or dropped.

## Questions waiting on Andy

- [[Inbox/ihg-hair-models-2|ihg-hair-models-2]]: blocked since 2026-12-19: 2026-12-20 03:43 ON HOLD until ihg-hair-models-1 merged. Not a question for Andy: the vault coordinator opens it when its turn comes.
- [[Inbox/lore-quill-rewrite|lore-quill-rewrite]]: blocked since 2026-12-19: 2026-12-17 4:01 AM Claude: Done: all pieces written. lore_story.py finished 010 to 096 on 2026-12-16 by 4:41 AM and stitched Lore-story.md (96 of 96, about 420…
- [[Inbox/narrator-missing-lines|narrator-missing-lines]]: blocked since 2026-12-02: 2026-12-02 09:20 Andy (2026-12-02 9:19 AM): narrator.wav is on his old PC; he'll transfer it later today and start recording the rest himself. Leave this block…

## Tasks for nobody

- [[Inbox/overnight-merge-rule|overnight-merge-rule]]: `for: all` matches no bot or agent, so no one will claim it.
