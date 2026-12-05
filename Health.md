<!-- Written by tools/vault_sync.py on every sync (2026-12-05 09:27). Don't edit. -->
# Vault health

Problems in the live notes, found on every sync. Nothing here is fixed by itself: whoever reads it (the coordinator's hourly check, a bot, Andy) fixes the note, and the line goes away on the next sync. `python tools/vault_sync.py --health` prints the same list.

**11 problems.**

## Statuses the pipeline doesn't know

- [[Inbox/design-notes-from-youth-memory|design-notes-from-youth-memory]]: `status: (none)` (known: blocked, changes, claimed, done, in-review, open, ready, sent, writing)
- [[Agents/city-origins-draft|city-origins-draft]]: `status: (none)` (known: blocked, done, in-review, merged, ready, running, sent, stalled)
- [[Agents/codex-black-bear-guard|codex-black-bear-guard]]: `status: (none)` (known: blocked, done, in-review, merged, ready, running, sent, stalled)
- [[Agents/codex-combat-defense|codex-combat-defense]]: `status: (none)` (known: blocked, done, in-review, merged, ready, running, sent, stalled)

## Stalled agent notes

- [[Agents/claude-deck-crash-watchdog|claude-deck-crash-watchdog]]: stalled, last change 2026-11-29. Restart it, or set it done and move it to Agents/Done/ if the work is finished or dropped.
- [[Agents/codex-opportunity-crash|codex-opportunity-crash]]: stalled, last change 2026-12-04. Restart it, or set it done and move it to Agents/Done/ if the work is finished or dropped.
- [[Agents/stylish-combat|stylish-combat]]: stalled, last change 2026-12-02. Restart it, or set it done and move it to Agents/Done/ if the work is finished or dropped.

## Agent notes whose task is done

- [[Agents/mythos-k1|mythos-k1]]: still `in-review`, but its task `mythos-k1` is in Inbox/Done/.
- [[Agents/mythos-k7|mythos-k7]]: still `in-review`, but its task `mythos-k7` is in Inbox/Done/.

## Questions waiting on Andy

- [[Inbox/narrator-missing-lines|narrator-missing-lines]]: blocked since 2026-12-02: 2026-12-02 09:20 Andy (2026-12-02 9:19 AM): narrator.wav is on his old PC; he'll transfer it later today and start recording the rest himself. Leave this block…

## Tasks for nobody

- [[Inbox/overnight-merge-rule|overnight-merge-rule]]: `for: all` matches no bot or agent, so no one will claim it.
