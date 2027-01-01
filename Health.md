<!-- Written by tools/vault_sync.py on every sync (2027-01-01 00:48). Don't edit. -->
# Vault health

Problems in the live notes, found on every sync. Nothing here is fixed by itself: whoever reads it (the coordinator's hourly check, a bot, Andy) fixes the note, and the line goes away on the next sync. `python tools/vault_sync.py --health` prints the same list.

**21 problems.**

## Statuses the pipeline doesn't know

- [[Inbox/design-notes-from-youth-memory|design-notes-from-youth-memory]]: `status: (none)` (known: blocked, changes, claimed, done, in-review, open, ready, sent, writing)
- [[Agents/arsenal-sovereigns|arsenal-sovereigns]]: `status: (none)` (known: blocked, done, in-review, merged, ready, running, sent, stalled)
- [[Agents/city-origins-draft|city-origins-draft]]: `status: (none)` (known: blocked, done, in-review, merged, ready, running, sent, stalled)
- [[Agents/codex-black-bear-guard|codex-black-bear-guard]]: `status: (none)` (known: blocked, done, in-review, merged, ready, running, sent, stalled)
- [[Agents/codex-combat-defense|codex-combat-defense]]: `status: (none)` (known: blocked, done, in-review, merged, ready, running, sent, stalled)
- [[Agents/codex-fiery-client|codex-fiery-client]]: `status: (none)` (known: blocked, done, in-review, merged, ready, running, sent, stalled)
- [[Agents/naturalist-beach|naturalist-beach]]: `status: built` (known: blocked, done, in-review, merged, ready, running, sent, stalled)
- [[Agents/talk-hails-quieter-draft|talk-hails-quieter-draft]]: `status: waiting-on-andy` (known: blocked, done, in-review, merged, ready, running, sent, stalled)

## Missing PR numbers

- [[Agents/arsenal-rift-form|arsenal-rift-form]]: in review with no `pr:`.
- [[Agents/biobuilt-vault-upgrade|biobuilt-vault-upgrade]]: in review with no `pr:`.
- [[Agents/chrono-tunnel-windows|chrono-tunnel-windows]]: in review with no `pr:`.
- [[Agents/dragonblood-models|dragonblood-models]]: in review with no `pr:`.
- [[Agents/model-visual-qa|model-visual-qa]]: in review with no `pr:`.

## Stalled agent notes

- [[Agents/claude-dragon-wings|claude-dragon-wings]]: stalled, last change 2027-01-01. Restart it, or set it done and move it to Agents/Done/ if the work is finished or dropped.

## Agent notes whose task is done

- [[Agents/codex-cr6-strings|codex-cr6-strings]]: still `stalled`, but its task `cr-6-strings-within` is in Inbox/Done/.
- [[Agents/combat-rebuild-cleave-air|combat-rebuild-cleave-air]]: still `in-review`, but its task `cleave-port` is in Inbox/Done/.
- [[Agents/gemini-ck-4|gemini-ck-4]]: still `in-review`, but its task `ck-4-land-blocks-animals` is in Inbox/Done/.
- [[Agents/gemini-ck-5|gemini-ck-5]]: still `in-review`, but its task `ck-5-places` is in Inbox/Done/.

## Questions waiting on Andy

- [[Inbox/lore-quill-rewrite|lore-quill-rewrite]]: blocked since 2026-12-19: 2026-12-17 4:01 AM Claude: Done: all pieces written. lore_story.py finished 010 to 096 on 2026-12-16 by 4:41 AM and stitched Lore-story.md (96 of 96, about 420…
- [[Inbox/narrator-missing-lines|narrator-missing-lines]]: blocked since 2026-12-02: 2026-12-02 09:20 Andy (2026-12-02 9:19 AM): narrator.wav is on his old PC; he'll transfer it later today and start recording the rest himself. Leave this block…

## Tasks for nobody

- [[Inbox/overnight-merge-rule|overnight-merge-rule]]: `for: all` matches no bot or agent, so no one will claim it.
