<!-- Written by tools/vault_sync.py on every sync (2026-12-02 21:48). Don't edit. -->
# Vault health

Problems in the live notes, found on every sync. Nothing here is fixed by itself: whoever reads it (the coordinator's hourly check, a bot, Andy) fixes the note, and the line goes away on the next sync. `python tools/vault_sync.py --health` prints the same list.

**6 problems.**

## Statuses the pipeline doesn't know

- [[Inbox/design-notes-from-youth-memory|design-notes-from-youth-memory]]: `status: (none)` (known: blocked, changes, claimed, done, in-review, open, ready, sent, writing)

## Stalled agent notes

- [[Agents/claude-deck-crash-watchdog|claude-deck-crash-watchdog]]: stalled, last change 2026-11-29. Restart it, or set it done and move it to Agents/Done/ if the work is finished or dropped.
- [[Agents/stylish-combat|stylish-combat]]: stalled, last change 2026-12-02. Restart it, or set it done and move it to Agents/Done/ if the work is finished or dropped.

## Tasks for nobody

- [[Inbox/overnight-merge-rule|overnight-merge-rule]]: `for: all` matches no bot or agent, so no one will claim it.

## Project memory

- The memory index is 66 KB; only the first 16 KB load in a new thread. Shorten entries to one line and move detail into topic files.
- 5 index lines are over 300 characters (lines 2, 55, 161, 213, 222): move their detail into topic files.
