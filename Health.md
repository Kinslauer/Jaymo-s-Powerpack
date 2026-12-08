<!-- Written by tools/vault_sync.py on every sync (2026-12-08 08:57). Don't edit. -->
# Vault health

Problems in the live notes, found on every sync. Nothing here is fixed by itself: whoever reads it (the coordinator's hourly check, a bot, Andy) fixes the note, and the line goes away on the next sync. `python tools/vault_sync.py --health` prints the same list.

**32 problems.**

## Statuses the pipeline doesn't know

- [[Inbox/design-notes-from-youth-memory|design-notes-from-youth-memory]]: `status: (none)` (known: blocked, changes, claimed, done, in-review, open, ready, sent, writing)
- [[Inbox/integrated-villages-port|integrated-villages-port]]: `status: queued` (known: blocked, changes, claimed, done, in-review, open, ready, sent, writing)
- [[Agents/city-origins-draft|city-origins-draft]]: `status: (none)` (known: blocked, done, in-review, merged, ready, running, sent, stalled)
- [[Agents/claude-scythe-plan|claude-scythe-plan]]: `status: waiting-for-andy` (known: blocked, done, in-review, merged, ready, running, sent, stalled)
- [[Agents/codex-black-bear-guard|codex-black-bear-guard]]: `status: (none)` (known: blocked, done, in-review, merged, ready, running, sent, stalled)
- [[Agents/codex-combat-defense|codex-combat-defense]]: `status: (none)` (known: blocked, done, in-review, merged, ready, running, sent, stalled)
- [[Agents/codex-fiery-client|codex-fiery-client]]: `status: (none)` (known: blocked, done, in-review, merged, ready, running, sent, stalled)

## Stalled agent notes

- [[Agents/avatar-addon-2|avatar-addon-2]]: stalled, last change 2026-12-07. Restart it, or set it done and move it to Agents/Done/ if the work is finished or dropped.
- [[Agents/claude-deck-crash-watchdog|claude-deck-crash-watchdog]]: stalled, last change 2026-11-29. Restart it, or set it done and move it to Agents/Done/ if the work is finished or dropped.
- [[Agents/codex-opportunity-crash|codex-opportunity-crash]]: stalled, last change 2026-12-04. Restart it, or set it done and move it to Agents/Done/ if the work is finished or dropped.
- [[Agents/octo-reactor-draft|octo-reactor-draft]]: stalled, last change 2026-12-07. Restart it, or set it done and move it to Agents/Done/ if the work is finished or dropped.
- [[Agents/power-parity-3-cryo|power-parity-3-cryo]]: stalled, last change 2026-12-07. Restart it, or set it done and move it to Agents/Done/ if the work is finished or dropped.
- [[Agents/stylish-combat|stylish-combat]]: stalled, last change 2026-12-02. Restart it, or set it done and move it to Agents/Done/ if the work is finished or dropped.

## Agent notes whose task is done

- [[Agents/claude-fiery-combat-server|claude-fiery-combat-server]]: still `blocked`, but its task `fiery-combat-port` is in Inbox/Done/.
- [[Agents/codex-fiery-combat-port|codex-fiery-combat-port]]: still `stalled`, but its task `fiery-combat-port` is in Inbox/Done/.
- [[Agents/mythos-k1|mythos-k1]]: still `in-review`, but its task `mythos-k1` is in Inbox/Done/.
- [[Agents/mythos-k7|mythos-k7]]: still `in-review`, but its task `mythos-k7` is in Inbox/Done/.

## Missing PR numbers

- [[Agents/server-crash-2026-12-08-0825|server-crash-2026-12-08-0825]]: in review with no `pr:`.
- [[Agents/start-deck-crash-watchdog-2026-12-08|start-deck-crash-watchdog-2026-12-08]]: in review with no `pr:`.
- [[Inbox/server-crash-2026-12-08-0825|server-crash-2026-12-08-0825]]: `in-review` with no `pr:`.
- [[Inbox/start-deck-crash-watchdog-2026-12-08|start-deck-crash-watchdog-2026-12-08]]: `in-review` with no `pr:`.

## Questions waiting on Andy

- [[Inbox/mythos-c2|mythos-c2]]: blocked since 2026-12-02: 2026-12-02 ON HOLD until mythos-p4 and mythos-c1 merged. Not a question for Andy: the vault coordinator opens it when its turn comes.
- [[Inbox/mythos-k3|mythos-k3]]: blocked since 2026-12-02: 2026-12-02 ON HOLD until mythos-k2 merged. Not a question for Andy: the vault coordinator opens it when its turn comes.
- [[Inbox/mythos-k4|mythos-k4]]: blocked since 2026-12-02: 2026-12-02 ON HOLD until mythos-k3 merged. Not a question for Andy: the vault coordinator opens it when its turn comes.
- [[Inbox/mythos-k5|mythos-k5]]: blocked since 2026-12-02: 2026-12-02 01:10 Andy picked Both (2026-12-02 01:09Z): our eanncrod minotaur stays in the big labyrinths; Mythos' bare-chested minotaur with the double-headed …
- [[Inbox/mythos-k6|mythos-k6]]: blocked since 2026-12-02: 2026-12-02 ON HOLD until mythos-k7 (marble) merged. Not a question for Andy: the vault coordinator opens it when its turn comes.
- [[Inbox/mythos-k8|mythos-k8]]: blocked since 2026-12-02: 2026-12-02 ON HOLD until mythos-k5 merged. Not a question for Andy: the vault coordinator opens it when its turn comes.
- [[Inbox/mythos-k9|mythos-k9]]: blocked since 2026-12-02: 2026-12-02 ON HOLD until mythos-k8 merged. Not a question for Andy: the vault coordinator opens it when its turn comes.
- [[Inbox/mythos-p3|mythos-p3]]: blocked since 2026-12-02: 2026-12-02 ON HOLD until mythos-p1 merged. Not a question for Andy: the vault coordinator opens it when its turn comes.
- [[Inbox/mythos-p4|mythos-p4]]: blocked since 2026-12-02: 2026-12-02 ON HOLD until mythos-p3 merged. Not a question for Andy: the vault coordinator opens it when its turn comes.
- [[Inbox/narrator-missing-lines|narrator-missing-lines]]: blocked since 2026-12-02: 2026-12-02 09:20 Andy (2026-12-02 9:19 AM): narrator.wav is on his old PC; he'll transfer it later today and start recording the rest himself. Leave this block…

## Tasks for nobody

- [[Inbox/overnight-merge-rule|overnight-merge-rule]]: `for: all` matches no bot or agent, so no one will claim it.
