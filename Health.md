<!-- Written by tools/vault_sync.py on every sync (2026-12-10 08:50). Don't edit. -->
# Vault health

Problems in the live notes, found on every sync. Nothing here is fixed by itself: whoever reads it (the coordinator's hourly check, a bot, Andy) fixes the note, and the line goes away on the next sync. `python tools/vault_sync.py --health` prints the same list.

**13 problems.**

## Statuses the pipeline doesn't know

- [[Inbox/design-notes-from-youth-memory|design-notes-from-youth-memory]]: `status: (none)` (known: blocked, changes, claimed, done, in-review, open, ready, sent, writing)
- [[Agents/city-origins-draft|city-origins-draft]]: `status: (none)` (known: blocked, done, in-review, merged, ready, running, sent, stalled)
- [[Agents/codex-black-bear-guard|codex-black-bear-guard]]: `status: (none)` (known: blocked, done, in-review, merged, ready, running, sent, stalled)
- [[Agents/codex-combat-defense|codex-combat-defense]]: `status: (none)` (known: blocked, done, in-review, merged, ready, running, sent, stalled)
- [[Agents/codex-fiery-client|codex-fiery-client]]: `status: (none)` (known: blocked, done, in-review, merged, ready, running, sent, stalled)

## Missing PR numbers

- [[Agents/server-crash-2026-12-08-0825|server-crash-2026-12-08-0825]]: in review with no `pr:`.
- [[Agents/start-deck-crash-watchdog-2026-12-08|start-deck-crash-watchdog-2026-12-08]]: in review with no `pr:`.
- [[Inbox/server-crash-2026-12-08-0825|server-crash-2026-12-08-0825]]: `in-review` with no `pr:`.
- [[Inbox/start-deck-crash-watchdog-2026-12-08|start-deck-crash-watchdog-2026-12-08]]: `in-review` with no `pr:`.

## Questions waiting on Andy

- [[Inbox/narrator-missing-lines|narrator-missing-lines]]: blocked since 2026-12-02: 2026-12-02 09:20 Andy (2026-12-02 9:19 AM): narrator.wav is on his old PC; he'll transfer it later today and start recording the rest himself. Leave this block…

## Tasks for nobody

- [[Inbox/overnight-merge-rule|overnight-merge-rule]]: `for: all` matches no bot or agent, so no one will claim it.

## Reviews sitting too long

- [[Inbox/server-crash-2026-12-08-0825|server-crash-2026-12-08-0825]]: in review since 2026-12-08.
- [[Inbox/start-deck-crash-watchdog-2026-12-08|start-deck-crash-watchdog-2026-12-08]]: in review since 2026-12-08.
