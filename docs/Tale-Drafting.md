# Drafting tales offline

Andy's picks a1 and a2 (2026-12-16). New tales and board notices can be written from a short brief. No AI runs in the game. A Hermes bot drafts each tale overnight on Andy's PC, in our own tale format, and it ships as ordinary data only after these steps:

1. tale_check and the draft checks pass.
2. Quill gives it a text pass.
3. A cloud thread reviews it.
4. Andy approves any new lore it brings.

The tool is `tools/tale_draft.py`. Drafts live in `docs/tale-drafts/<slug>/`, which is never packed into the jar.

## The loop

1. **Brief.** The cloud coordinator writes a brief from what Andy asked for, or from a gap it finds:

   ```
   python3 tools/tale_draft.py brief the_jammed_wheel --who "Corin" --where "his mill" \
       --trouble "the wheel is jammed with something nobody wants to pull out" \
       --start letter --character corin --after the_ox_at_the_fair
   python3 tools/tale_draft.py queue the_jammed_wheel for=hermes-a     # on the PC: a vault Inbox task
   ```

   - `--who`, `--where` and `--trouble` are required.
   - `--start` is one of letter, notice, giver, rumour, found or companion (default giver).
   - `--character` is one of the recurring cast (`data/jaymoskingdoms/characters/`).
   - `--after` is the tale, and optionally its ending, that this one follows.

2. **Draft (Hermes, overnight).** Hermes claims the task (`vault_sync.py --next`), then:
   - Runs `tale_draft.py pack <slug>`. This prints the brief, the rules, the character's file and earlier tales, the endings of the tale it follows, two or three shipped tales to copy the shape of, and the Glossary.
   - Writes `docs/tale-drafts/<slug>/<slug>.json`.
   - Runs `tale_draft.py check <slug>` until it reports 0 problems.
   - Opens a PR that holds only the draft folder, and sets the task to `in-review`.

3. **Text pass.** Quill rewrites the player-visible lines on the branch, as for every PR.

4. **Review.** A cloud thread checks the following:
   - It runs `check` again.
   - It reads the tale against the brief.
   - The choices have weight, and the endings follow from them.
   - The recurring cast act as their earlier tales left them.
   - Nothing states lore outright on screen.

   It sends failures back with `status=changes`, as for any PR.

5. **Lore.** `check` lists every new name the tale brings: a capitalised word that no shipped tale, lang line, character file or the Glossary has used yet, and every rolled cast name. Those names are new lore.
   - The cloud thread asks Andy, quoting the names and the lines they appear in.
   - Only on Andy's own word does it run `tale_draft.py approve <slug>`, and add the lore to Lore.md in his wording.
   - A draft with no new names needs no approval.
   - If a later edit adds new names, the approval resets.

6. **Ship.** `tale_draft.py ship <slug>` runs `check` once more. It refuses unless the lore is approved or none was needed. Then it:
   - copies the tale into `data/jaymoskingdoms/tales/`,
   - writes a change note `changes/kingdoms/tale-<slug>.md` (have Quill word it),
   - removes the draft folder.

   Commit that on the same branch, and the PR merges like any other.

`tale_draft.py list` shows every draft and where it stands.

## What a draft must be

- Our own tale format (docs/StoryQuests-Plan.md, sections 3 and 4). Every field it uses must be one a shipped tale already uses.
- At least two endings, one wait or deadline, and a choice the cast remember.
- No long dashes and no version numbers.
- A player's spoken line never repeats the button's words.
- No line longer than 420 letters.
- A tale about one of the recurring cast:
  - It has them in its cast (`"character": "<id>"`) and names them with `{char:<id>}`.
  - It gates its start with `alive:<id>`, plus `knows:<id>` or `done:<earlier tale>`.
  - A last tale may end with them joining: `"joins": {"?fits:<id>": "<role>", "?": ""}`.
