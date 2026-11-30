<!-- Written by tools/vault_sync.py on every sync (2026-11-30 20:53). Don't edit. -->
# Vault health

Problems in the live notes, found on every sync. Nothing here is fixed by itself: whoever reads it (the coordinator's hourly check, a bot, Andy) fixes the note, and the line goes away on the next sync. `python tools/vault_sync.py --health` prints the same list.

**9 problems.**

## Statuses the pipeline doesn't know

- [[Agents/clip-bugs-talk-path-captive|clip-bugs-talk-path-captive]]: `status: review` (known: blocked, done, in-review, merged, ready, running, sent, stalled)

## Stalled agent notes

- [[Agents/claude-deck-crash-watchdog|claude-deck-crash-watchdog]]: stalled, last change 2026-11-29. Restart it, or set it done and move it to Agents/Done/ if the work is finished or dropped.

## Missing PR numbers

- [[Agents/evenfall-picks|evenfall-picks]]: in review with no `pr:`.

## Questions waiting on Andy

- [[Inbox/hunters-road-10|hunters-road-10]]: blocked since 2026-11-27: 2026-11-27 11:01 Andy 2026-11-27: build in the Hunter's Road thread (cmsg_017LSt6rWz6CzxSGvzDd41XWGpfuaQdriP8NJiY6HrB9HX), not by bots. Wave holds unchanged.
- [[Inbox/hunters-road-11|hunters-road-11]]: blocked since 2026-11-27: 2026-11-27 11:01 Andy 2026-11-27: build in the Hunter's Road thread (cmsg_017LSt6rWz6CzxSGvzDd41XWGpfuaQdriP8NJiY6HrB9HX), not by bots. Wave holds unchanged.
- [[Inbox/hunters-road-5|hunters-road-5]]: blocked since 2026-11-27: 2026-11-27 12:22 Kitchen now has a `monster_organs` data table (from #2289, hunters-road-6): add one entry per monster this patch adds (mire hag, grave hag, gn…
- [[Inbox/hunters-road-8|hunters-road-8]]: blocked since 2026-11-27: 2026-11-27 11:01 Andy 2026-11-27: build in the Hunter's Road thread (cmsg_017LSt6rWz6CzxSGvzDd41XWGpfuaQdriP8NJiY6HrB9HX), not by bots. Wave holds unchanged.
- [[Inbox/hunters-road-9|hunters-road-9]]: blocked since 2026-11-27: 2026-11-27 11:01 Andy 2026-11-27: build in the Hunter's Road thread (cmsg_017LSt6rWz6CzxSGvzDd41XWGpfuaQdriP8NJiY6HrB9HX), not by bots. Wave holds unchanged.
- [[Inbox/lore-quill-rewrite|lore-quill-rewrite]]: blocked since 2026-11-26: 2026-11-25 11:01 PM: Approved cleanup: excluded from automatic bot pickup, reserved for cloud Claude. Existing Lore-rewritten.md and backup do not establish co…
